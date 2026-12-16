package dev.trrrst.watch.listen

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.location.LocationManagerCompat
import dev.trrrst.watch.MainActivity
import dev.trrrst.watch.SyncStep
import dev.trrrst.watch.SyncTrigger
import dev.trrrst.watch.TrrrstApp
import dev.trrrst.watch.ble.BleManager.ConnState
import dev.trrrst.watch.ble.Protocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** Automatic sync (PLAN Phase 3). Started by [ListenAlarmReceiver] just before
 *  the watch's auto-sync time. Runs as a foreground service (quiet notification) so
 *  Android keeps it alive, listens until the window ends, then plans the next day. */
class ListenService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var log: ListenLog
    private var started = false
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        log = ListenLog(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android requires the notification at once after startForegroundService.
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (started) {
            log.add("asked to listen (alarm or Listen now) while already listening; ignored")
            return START_NOT_STICKY
        }
        started = true
        val now = System.currentTimeMillis()
        val plannedStart = intent?.getLongExtra(ListenScheduler.EXTRA_START, now) ?: now
        val syncAt = intent?.getLongExtra(ListenScheduler.EXTRA_SYNC_AT, now + 120_000) ?: (now + 120_000)
        val end = intent?.getLongExtra(ListenScheduler.EXTRA_END, syncAt + 1_200_000) ?: (syncAt + 1_200_000)
        // Daily windows carry no label: name the call in the phone's clock as it is now.
        val label = intent?.getStringExtra(ListenScheduler.EXTRA_LABEL)?.takeIf { it.isNotBlank() }
            ?: "the watch's sync at ${ListenScheduler.fmtTime(syncAt)}"
        val scheduled = intent?.getBooleanExtra(ListenScheduler.EXTRA_SCHEDULED, false) ?: false
        // Keep the CPU awake for the window only, or timers stall while the screen is off.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "trrrst:listen")
            .apply { setReferenceCounted(false); acquire((end - now).coerceAtLeast(0) + 120_000) }
        scope.launch {
            val run = ListenRun(this@ListenService, log)
            var stopped = false
            try {
                val limit = (end - System.currentTimeMillis()).coerceAtLeast(0) + 60_000
                val done = withTimeoutOrNull(limit) { run.run(label, plannedStart, syncAt, end) }
                if (done == null) log.add("hard time limit reached; stopped")
            } catch (e: CancellationException) {
                stopped = true
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TrrrstListen", "automatic sync failed", e)
                log.add("automatic sync failed: $e")
            } finally {
                finished = true
                if (scheduled && !stopped && !run.synced) SyncAlerts.missed(this@ListenService, run.miss)
                // Plan the next window *after* this one, even if this run ended early
                // (e.g. Bluetooth off). Otherwise it restarts the same window every 5 s.
                val zone = ZoneId.systemDefault()
                val doneUntil = ListenSchedule.doneUntil(
                    Instant.now().atZone(zone), Instant.ofEpochMilli(end).atZone(zone),
                    run.clockCorrected, ListenSchedule.MANUAL_TIMES)
                ListenScheduler.schedule(this@ListenService, notBefore = doneUntil.toInstant().toEpochMilli())
                ServiceCompat.stopForeground(this@ListenService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (started && !finished) log.add("listening service was stopped before the test finished")
        scope.cancel()
        runCatching { wakeLock?.release() }
        super.onDestroy()
    }

    private fun goForeground(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Waiting for the watch", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown quietly while the phone waits for the watch to call at its sync times."
                setShowBadge(false)
            }
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Waiting for your watch to call")
            .setContentText("It syncs by itself. Nothing to do.")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
        return try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, n,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
            )
            true
        } catch (e: Exception) {
            log.add("couldn't show the listening notification, so Android won't let the test run: $e")
            false
        }
    }

    private companion object {
        const val CHANNEL = "listen_test"
        const val NOTIFICATION_ID = 31
    }
}

/** One listening window: a standing connection request to the saved watch, which
 *  Android's Bluetooth chip completes by itself the moment the watch advertises (PLAN
 *  Phase 3, Part 2b). One connection per window, which sets the time (Phase 3 proper).
 *  The scan was removed: with the screen off it never passed a single advert to the app
 *  on the Mi 8. */
private class ListenRun(private val ctx: Context, private val log: ListenLog) {
    private val repo = (ctx.applicationContext as TrrrstApp).repository
    private val ble = repo.ble
    private val clockFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private fun clock(ms: Long): String = clockFmt.format(Date(ms))
    private var probeResult = "the watch didn't call"
    /** How the window went, for [SyncAlerts]: a sync worked, or why not ([miss] null =
     *  the window says nothing, e.g. it only began after the call). */
    var synced = false
        private set
    var miss: MissReason? = null
        private set
    /** This run moved the watch to the phone's new time zone or summer time. */
    var clockCorrected = false
        private set
    /** Set once the one connection of this window has been made. */
    @Volatile private var claimed = false
    /** The standing connection request is waiting for the watch right now. */
    @Volatile private var standingWaiting = false

    suspend fun run(label: String, plannedStart: Long, syncAt: Long, end: Long) = coroutineScope {
        val now = System.currentTimeMillis()
        val saved = repo.savedWatch.value
        var bluetoothOffAtCall = false
        miss = SyncAlert.missWithoutCall(plannedStart, now, syncAt, bluetoothWasOff = false)
        log.add("=== listening: $label, until ${ListenScheduler.fmt(end)}")
        log.add("alarm planned for ${clock(plannedStart)}, came %.1f s late".format((now - plannedStart) / 1000.0))
        log.add(phoneState())
        log.add("saved watch: ${saved?.address ?: "none"}; " +
            "paired: ${saved?.let { PairTest.bondName(ble.bondState(it.address)) } ?: "-"}; " +
            "connection now: ${ble.state.value.name.lowercase()}")
        if (now >= end) {
            log.add("too late: the listening window is already over")
            return@coroutineScope
        }
        val dev = saved?.let { ble.remoteDevice(it.address) }
        if (dev == null) {
            miss = MissReason.NO_WATCH
            log.add("no saved watch, nothing to wait for (connect once in the app first)")
            return@coroutineScope
        }
        val stateLog = launch {
            var prev = ble.state.value
            ble.state.collect {
                if (it != prev) {
                    val status = ble.lastDisconnectStatus
                    log.add("connection: ${it.name.lowercase()}" +
                        if (it == ConnState.DISCONNECTED) {
                            if (status != null) " (Android status $status${if (status == 19) " = the watch hung up" else ""})" else ""
                        } else "")
                    prev = it
                }
            }
        }
        val standing = launch { standingLoop(dev, end) }
        try {
            var lastBeat = System.currentTimeMillis()
            while (System.currentTimeMillis() < end && standing.isActive) {
                delay(1_000)
                val t = System.currentTimeMillis()
                if (!bluetoothOffAtCall && !claimed && t in syncAt..syncAt + SyncAlert.CALL_GRACE_MS && !bluetoothOn()) {
                    bluetoothOffAtCall = true
                    miss = SyncAlert.missWithoutCall(plannedStart, now, syncAt, bluetoothWasOff = true)
                }
                if (t - lastBeat >= 60_000) {
                    lastBeat = t
                    log.add("still waiting: screen ${if (screenOn()) "on" else "off"}, " +
                        "Bluetooth ${onOff(bluetoothOn())}" + if (standingWaiting) ", standing request set" else "")
                }
            }
            standing.join()
        } finally {
            standing.cancel()
            stateLog.cancel()
            log.add("--- summary: $probeResult")
            log.add("=== listening over")
        }
    }

    private fun bluetoothOn(): Boolean =
        runCatching { ctx.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true }.getOrDefault(false)

    private fun appIdle() = !repo.busy.value && ble.state.value in setOf(ConnState.DISCONNECTED, ConnState.ERROR)

    /** Keep a standing connection request open while Bluetooth is on and the app isn't
     *  using the watch. If the app connects, the request steps aside; it's never left
     *  open after the window (the GATT client is closed: hard rule). */
    private suspend fun standingLoop(dev: BluetoothDevice, end: Long) {
        var noted: StandingRequest.Step? = null
        while (true) {
            val step = StandingRequest.next(System.currentTimeMillis(), end, claimed, bluetoothOn(), appIdle())
            when (step) {
                StandingRequest.Step.STOP -> return
                StandingRequest.Step.WAIT_FOR_BLUETOOTH, StandingRequest.Step.WAIT_FOR_APP -> {
                    if (noted != step) {
                        log.add(if (step == StandingRequest.Step.WAIT_FOR_BLUETOOTH)
                            "Bluetooth is off: the watch can't reach the phone. Waiting for Bluetooth to come back on"
                        else "waiting until the app has finished with the watch")
                        noted = step
                    }
                    delay(StandingRequest.RECHECK_MS)
                    continue
                }
                StandingRequest.Step.SET -> noted = null
            }
            var generation = -1
            repo.testOwnsConnection = true
            standingWaiting = true
            log.add("standing connection request set for ${dev.address}")
            val ok = try {
                withTimeoutOrNull((end - System.currentTimeMillis()).coerceAtLeast(1)) {
                    ble.connect(dev, autoConnect = true) { generation = it }
                }
            } finally {
                standingWaiting = false
                // Cancelled (window over): close our client unless a newer connect owns it.
                if (!currentCoroutineContext().isActive) {
                    ble.disconnectIfStill(generation)
                    repo.testOwnsConnection = false
                }
            }
            when {
                ok == true -> {
                    claimed = true
                    miss = MissReason.SYNC_FAILED   // unless the sync below works
                    log.add("connected by the standing request")
                    afterConnect(t0 = System.currentTimeMillis(), generation = generation)
                    return
                }
                ok == null -> {
                    ble.disconnectIfStill(generation)
                    repo.testOwnsConnection = false
                    log.add("standing request closed (listening window over)")
                    return
                }
                ble.connectGeneration != generation -> {
                    repo.testOwnsConnection = false
                    log.add("standing request stepped aside: the app connected to the watch")
                }
                else -> {
                    repo.testOwnsConnection = false
                    log.add("standing request ended without connecting (Android status ${ble.lastDisconnectStatus}); trying again")
                    ble.disconnectIfStill(generation)
                    delay(5_000)
                }
            }
        }
    }

    /** Connected (PLAN Phase 3 proper): read the connection reason, then run the normal
     *  sync for the saved watch (home city + time, then the steps, read without clearing
     *  them). The watch gives up about 7 s after connecting, so this starts at once.
     *  Then wait briefly for the watch to hang up, and hang up ourselves if it doesn't.
     *  testOwnsConnection stays set throughout, so the screen adds no reads. */
    private suspend fun afterConnect(t0: Long, generation: Int) {
        fun since(t: Long = System.currentTimeMillis()) = t - t0
        var wrote = false
        try {
            if (ble.state.value != ConnState.READY) {
                probeResult = "connected, but the watch had already hung up"
                log.add(probeResult)
                return
            }
            val features = repo.exclusive {
                try {
                    ble.read(Protocol.OP_BLE_FEATURES)
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    log.add("read 10 failed: ${e.message}")
                    null
                }
            }
            val reason = features?.let { Protocol.connectReason(it) } ?: Protocol.ConnectReason.UNKNOWN
            features?.let { log.add("read 10 after ${BackgroundSync.secs(since())} -> ${it.hex()} (reason: ${reason.label})") }
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val clocksDiffer = ListenScheduler.clocksDiffer(ctx)
            val decision = BackgroundSync.decide(
                repo.savedWatch.value, ble.connectedAddress, reason, hour, clocksDiffer)
            log.add(decision.why)
            val job = decision.job
            if (job == null) {
                probeResult = "connected (reason: ${reason.label}); ${decision.why}"
                return
            }
            var timeAt: Long? = null
            wrote = true
            val result = repo.sync(SyncTrigger.BACKGROUND, job) { step ->
                val t = since()
                if (step == SyncStep.TIME) timeAt = t
                log.add(when (step) {
                    SyncStep.APP_INFO -> "app info checked after ${BackgroundSync.secs(t)}"
                    SyncStep.TIME -> BackgroundSync.timeLine(t)
                    SyncStep.STEPS -> "steps read (kept on the watch) after ${BackgroundSync.secs(t)}"
                })
            }
            synced = result.ok
            clockCorrected = clocksDiffer && timeAt != null
            miss = SyncAlert.missFromSync(result)
            probeResult = "connected (reason: ${reason.label}); " +
                (if (job.time) BackgroundSync.timeLine(timeAt) else "steps only") +
                (if (job.steps) "; today's steps: ${result.steps ?: "none read"}" else "") +
                (result.error?.let { "; $it" } ?: "")
            log.add("background sync ${if (result.ok) "done" else "not complete"}: $probeResult")
            if (ble.state.value == ConnState.READY) {
                val hungUp = withTimeoutOrNull(BackgroundSync.HANG_UP_WAIT_MS) {
                    ble.state.first { it != ConnState.READY }
                }
                log.add(if (hungUp != null) "the watch hung up after ${BackgroundSync.secs(since())}"
                        else "the watch stayed connected ${BackgroundSync.secs(BackgroundSync.HANG_UP_WAIT_MS)} after the sync; hanging up")
            } else {
                log.add("the watch had hung up by ${BackgroundSync.secs(since())}")
            }
        } catch (e: CancellationException) {
            probeResult += " (interrupted when listening ended)"
            throw e
        } catch (e: Exception) {
            probeResult = "background connection failed: $e"
            log.add(probeResult)
        } finally {
            // Always close the GATT client (hard rule), unless the app has since taken over.
            ble.disconnectIfStill(generation)
            log.add(if (wrote) "disconnected" else "disconnected (nothing written)")
            repo.testOwnsConnection = false
        }
    }

    private fun screenOn() = ctx.getSystemService(PowerManager::class.java).isInteractive

    private fun phoneState(): String {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val bt = runCatching { ctx.getSystemService(BluetoothManager::class.java).adapter?.isEnabled }.getOrNull()
        val loc = runCatching {
            LocationManagerCompat.isLocationEnabled(ctx.getSystemService(LocationManager::class.java))
        }.getOrNull()
        val age = (SystemClock.elapsedRealtime() - TrrrstApp.startedAt) / 1000
        return "phone: screen ${if (pm.isInteractive) "on" else "off"}, doze ${pm.isDeviceIdleMode}, " +
            "battery saver ${pm.isPowerSaveMode}, " +
            "battery optimisation ${if (pm.isIgnoringBatteryOptimizations(ctx.packageName)) "off" else "on"} for the app, " +
            "Bluetooth ${onOff(bt)}, Location ${onOff(loc)}, app process started $age s ago, Android ${Build.VERSION.SDK_INT}"
    }

    private fun onOff(b: Boolean?) = when (b) { true -> "on"; false -> "off"; null -> "unknown" }
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
