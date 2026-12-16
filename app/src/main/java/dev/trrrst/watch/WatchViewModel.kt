package dev.trrrst.watch

import android.app.Application
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.trrrst.watch.ble.BleManager
import dev.trrrst.watch.ble.Protocol
import dev.trrrst.watch.data.StepBackup
import dev.trrrst.watch.data.StepCsv
import dev.trrrst.watch.data.StepStore
import dev.trrrst.watch.listen.ListenScheduler
import dev.trrrst.watch.listen.SyncAlerts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class WatchViewModel(app: Application) : AndroidViewModel(app) {
    private val preferences = app.getSharedPreferences("ui", Context.MODE_PRIVATE)
    // App-scoped (TrrrstApp): they outlive this ViewModel, so the connection and
    // step history survive the screen closing.
    private val repo = (app as TrrrstApp).repository
    val ble: BleManager = repo.ble
    val steps: StepStore = repo.steps
    var accentIndex by mutableStateOf(preferences.getInt("accentIndex", 0))
        private set
    var stepsSnapshot by mutableStateOf(steps.last)
        private set
    var stepHistory by mutableStateOf(steps.history())
        private set

    /** The watch's step goal, kept on the phone so it's known while disconnected. */
    var stepGoal by mutableStateOf(repo.stepGoal.value)
        private set

    // ---- step history backup (PLAN Phase 4). The user picks the file in Android's own
    // file picker, so no storage permission is needed.
    private val backupPrefs = app.getSharedPreferences("watch", Context.MODE_PRIVATE)
    /** When the history was last exported (ms), 0 = never. */
    var exportedAt by mutableStateOf(backupPrefs.getLong("stepsExportedAt", 0L))
        private set
    /** The history file was found damaged and no import has happened since. */
    var historyDamaged by mutableStateOf((steps.damagedAt() ?: 0L) > backupPrefs.getLong("stepsImportedAt", 0L))
        private set
    /** Result of the last export or import (empty before the first). */
    var backupMessage by mutableStateOf("")
        private set

    fun exportSteps(to: Uri) {
        val days = steps.history()
        viewModelScope.launch {
            backupMessage = try {
                withContext(Dispatchers.IO) {
                    // "wt": replace the old content if the user picked an existing file.
                    val stream = getApplication<Application>().contentResolver.openOutputStream(to, "wt")
                    checkNotNull(stream) { "no stream" }.use { it.write(StepCsv.encode(days).toByteArray()) }
                }
                exportedAt = System.currentTimeMillis()
                backupPrefs.edit().putLong("stepsExportedAt", exportedAt).apply()
                StepBackup.exported(days.size)
            } catch (e: Exception) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                android.util.Log.e("Trrrst", "step export failed", e)
                StepBackup.EXPORT_FAILED
            }
        }
    }

    fun importSteps(from: Uri) {
        viewModelScope.launch {
            backupMessage = try {
                val parsed = withContext(Dispatchers.IO) {
                    val stream = getApplication<Application>().contentResolver.openInputStream(from)
                    val text = checkNotNull(stream) { "no stream" }.bufferedReader().use { r ->
                        val buf = CharArray(8192)
                        val sb = StringBuilder()
                        while (sb.length <= StepCsv.MAX_CHARS) {
                            val n = r.read(buf)
                            if (n < 0) break
                            sb.append(buf, 0, n)
                        }
                        sb.toString()
                    }
                    if (text.length > StepCsv.MAX_CHARS) StepCsv.Parsed(emptyList(), 0)
                    else StepCsv.parse(text, LocalDate.now())
                }
                val merged = steps.importDays(parsed.days)   // screen reloads via steps.changes
                if (parsed.days.isNotEmpty()) {
                    backupPrefs.edit().putLong("stepsImportedAt", System.currentTimeMillis()).apply()
                    historyDamaged = false
                }
                StepBackup.imported(merged, parsed.skipped)
            } catch (e: Exception) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                android.util.Log.e("Trrrst", "step import failed", e)
                StepBackup.IMPORT_FAILED
            }
        }
    }

    var connState by mutableStateOf(BleManager.ConnState.DISCONNECTED)
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var logLine by mutableStateOf("")

    // watch state
    var mac by mutableStateOf("")
    var version by mutableStateOf("")
    var battery by mutableStateOf(-1)
    var temperature by mutableStateOf(0)
    var findPhoneRinging by mutableStateOf(false)

    /** The remembered watch (Settings), and a different watch waiting for the user's answer. */
    var savedWatch by mutableStateOf(repo.savedWatch.value)
        private set
    var pendingWatch by mutableStateOf(repo.pendingWatch.value)
        private set

    var alarms by mutableStateOf<List<Protocol.Alarm>?>(null)
    var hourlyChime by mutableStateOf(false)
    var basic by mutableStateOf<Protocol.Basic?>(null)
    var bleSettings by mutableStateOf<Protocol.BleSettings?>(null)
    var profile by mutableStateOf<Protocol.Profile?>(null)
    var timerRaw by mutableStateOf<ByteArray?>(null)
    var dstState by mutableStateOf<Protocol.DstState?>(null)
    var dstSettings by mutableStateOf<Map<Int, Protocol.DstSetting>>(emptyMap())

    /** Automatic sync (PLAN Phase 3): the switch, the watch's own setting, the next window. */
    var listenStatus by mutableStateOf(ListenScheduler.status(app))
        private set

    /** Recent syncs (newest first) and, if none worked for a day, what to do about it. */
    var syncRecords by mutableStateOf(repo.syncLog.records.value)
        private set
    var syncAttention by mutableStateOf(SyncAlerts.current(app))
        private set

    fun setAutomaticSync(on: Boolean) {
        ListenScheduler.setEnabled(getApplication(), on)
        refreshPhoneSetup()
    }

    /** Result of the last pairing test, for the screen (empty before the first). */
    var pairMessage by mutableStateOf("")
        private set

    /** Is this phone paired with the saved watch? "yes", "no", "pairing" or "unknown". */
    fun pairedText(): String = savedWatch?.let {
        dev.trrrst.watch.listen.PairTest.bondName(ble.bondState(it.address))
    } ?: "no watch saved"

    /** Pairing test (PLAN Phase 3, step 1b): pair the phone with the connected watch. */
    fun pairTest() {
        pairMessage = "Pairing… if Android asks, tap Pair."
        viewModelScope.launch {
            pairMessage = dev.trrrst.watch.listen.PairTest.run(getApplication())
        }
    }

    /** Listen for 5 minutes right away, while the user presses D on the watch. */
    fun listenNow() {
        ListenScheduler.listenNow(getApplication())
    }

    /** Phone setup box (PLAN Phase 3, Part 2). Re-read when the screen resumes, since
     *  the user changes these in Android's settings. */
    var phoneSetup by mutableStateOf(dev.trrrst.watch.listen.PhoneSettings.state(app))
        private set

    fun refreshPhoneSetup() {
        phoneSetup = dev.trrrst.watch.listen.PhoneSettings.state(getApplication())
        listenStatus = ListenScheduler.status(getApplication())
        syncAttention = SyncAlerts.current(getApplication())
    }

    /** What the "Test the wake-up" button last did (empty before the first). */
    var wakeTestMessage by mutableStateOf("")
        private set

    fun testWakeUp() {
        val w = ListenScheduler.scheduleWakeTest(getApplication())
        val hm = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
        val hms = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")
        wakeTestMessage = "Wake-up test starts at ${w.start.format(hms)}. Now swipe the app away from " +
            "Recents and lock the phone. Press D on the watch after ${w.start.format(hms)} and before " +
            "${w.end.format(hm)}."
    }

    /** The app is closed at the watch's auto-sync time, so keep that time on the phone. */
    private fun learnAutoSync(bs: Protocol.BleSettings) {
        ListenScheduler.rememberAutoSync(getApplication(), bs)
        listenStatus = ListenScheduler.status(getApplication())
    }

    private fun learnStepGoal() {
        profile?.let { repo.rememberStepGoal(it.stepGoal) }
    }

    val homeCities: List<City> get() = repo.homeCities
    val worldCities: List<City> get() = repo.worldCities

    /** Home city and summer-time mode the app sends with the time. The watch can forget
     *  its own, so the World tab shows these instead. */
    fun homeToSend(): HomeCity.Choice? = repo.homeToSend()
    /** The user's own, saved in the World tab. Differs from [homeToSend] when travelling
     *  with automatic time zone on. */
    fun savedHomeCity(): City? = repo.savedHomeCity()
    fun savedDstMode(): Int = repo.homeDstMode()

    /** Automatic time zone (PLAN Phase 8): the home city follows the phone. */
    var followPhoneZone by mutableStateOf(repo.followPhoneZone)
        private set

    fun setAutomaticTimeZone(on: Boolean) {
        repo.followPhoneZone = on
        followPhoneZone = on
    }

    init {
        // Re-arm the automatic sync alarm (e.g. after the phone restarted).
        ListenScheduler.schedule(app)
        viewModelScope.launch {
            // Load the watch state whenever this screen sees the connection become
            // ready. A new ViewModel on an already-open connection sees READY first,
            // so it reloads instead of showing "connected" with empty data.
            var wasReady = false
            ble.state.collect {
                connState = it
                val ready = it == BleManager.ConnState.READY
                if (ready && !wasReady && !repo.testOwnsConnection) refreshAll()
                wasReady = ready
            }
        }
        viewModelScope.launch {
            repo.busy.collect { busy = it }
        }
        viewModelScope.launch {
            repo.savedWatch.collect {
                savedWatch = it
                learnStepGoal()   // the profile may have been read before the watch was saved
            }
        }
        viewModelScope.launch {
            repo.stepGoal.collect { stepGoal = it }
        }
        viewModelScope.launch {
            repo.pendingWatch.collect { pendingWatch = it }
        }
        viewModelScope.launch {
            repo.syncLog.records.collect {
                syncRecords = it
                syncAttention = SyncAlerts.current(getApplication())
                listenStatus = ListenScheduler.status(getApplication())   // a time sync can move the next call
            }
        }
        viewModelScope.launch {
            // Step data can change from outside this screen (sync on connect, later
            // background sync), so always reload it from the store.
            steps.changes.collect {
                stepsSnapshot = steps.last
                stepHistory = steps.history()
            }
        }
        viewModelScope.launch {
            repo.lastSync.collect { r ->
                when {
                    r == null -> Unit
                    !r.ok -> log(r.error ?: SyncMessages.DIDNT_FINISH)
                    else -> log(SyncMessages.done(r))
                }
            }
        }
        viewModelScope.launch {
            ble.statusLine.collectLatest { status = it }
        }
        viewModelScope.launch {
            ble.findPhoneEvents.collectLatest { ringing ->
                findPhoneRinging = ringing
                if (ringing) log("The watch is looking for this phone.")
                updateRingtone(ringing)
            }
        }
        // Connecting to a found watch is handled by WatchRepository (app-scoped).
    }

    private fun log(msg: String) {
        logLine = msg
    }

    /** Results of what the user just did. The Watch tab shows [logLine]; the other tabs
     *  show these at the bottom of the screen, or a failed save would go unseen there. */
    private val _results = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val results: SharedFlow<String> = _results

    private fun report(msg: String) {
        log(msg)
        _results.tryEmit(msg)
    }

    private fun record(r: SyncResult) = repo.record(SyncTrigger.MANUAL, r)

    // ---- find-phone sound (phone side)
    private var ringtone: android.media.Ringtone? = null
    var finderSoundEnabled by mutableStateOf(true)
    var finderSoundType by mutableStateOf(android.media.RingtoneManager.TYPE_ALARM)

    private fun updateRingtone(ringing: Boolean) {
        if (ringing && finderSoundEnabled) {
            if (ringtone == null) {
                val uri = RingtoneManager.getDefaultUri(finderSoundType)
                ringtone = RingtoneManager.getRingtone(getApplication(), uri)
            }
            ringtone?.play()
        } else {
            ringtone?.stop()
        }
    }

    fun setFinderSound(type: Int) {
        finderSoundType = type
        ringtone = null
    }

    fun selectAccent(index: Int) {
        accentIndex = index
        preferences.edit().putInt("accentIndex", index).apply()
        dev.trrrst.watch.widget.StepWidget.update(getApplication())
    }

    /** Search for the saved watch (or any F-B100W if none is saved). */
    fun scanConnect() = ble.scan(repo.savedWatch.value?.address)

    fun useThisWatch() = repo.useThisWatch()
    fun rejectWatch() = repo.rejectWatch()
    fun forgetWatch() = repo.forgetWatch()

    fun disconnect() = ble.disconnect()

    /** Queue complete operations in order (shared app-wide via the repository).
     *  Every multi-command change runs as one unit, and user actions are never
     *  silently discarded. */
    private suspend fun <T> op(action: WatchAction, block: suspend () -> T): T? =
        repo.exclusive {
            try {
                block()
            } catch (e: Exception) {
                // Rethrow real cancellation; a watch timeout is a failure to report.
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                // The technical text is for logcat only; the user gets what to do next.
                android.util.Log.e("Trrrst", "${action.name} failed", e)
                val cause = WatchErrors.cause(
                    e, stillConnected = ble.state.value == BleManager.ConnState.READY,
                    bluetoothOn = dev.trrrst.watch.listen.PhoneSettings.state(getApplication()).bluetoothOn)
                val message = WatchErrors.message(action, cause)
                when (action) {
                    WatchAction.TIME -> record(SyncResult(false, error = message, job = SyncJob.TIME))
                    WatchAction.STEPS -> record(SyncResult(false, error = message, job = SyncJob.STEPS))
                    else -> Unit
                }
                report(message)
                null
            }
        }

    fun refreshAll() {
        viewModelScope.launch {
            op(WatchAction.LOAD) {
                val f = ble.read(Protocol.OP_BLE_FEATURES)
                mac = Protocol.decodeBleFeatures(f).first
                version = Protocol.decodeVersion(ble.read(Protocol.OP_VERSION))
                val cond = Protocol.decodeCondition(ble.read(Protocol.OP_CONDITION))
                battery = cond.first; temperature = cond.second
                alarms = Protocol.decodeAlarms(
                    ble.read(Protocol.OP_ALARM1), ble.read(Protocol.OP_ALARM2_5)
                )
                hourlyChime = (alarms!![0].rawFlags and 0x80) != 0
                basic = Protocol.Basic.decode(ble.read(Protocol.OP_BASIC))
                bleSettings = Protocol.BleSettings(ble.read(Protocol.OP_BLE_SETTINGS))
                    .also { learnAutoSync(it) }
                profile = Protocol.Profile.decode(ble.read(Protocol.OP_EXERCISE))
                learnStepGoal()
                timerRaw = ble.read(Protocol.OP_TIMER)
                dstState = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE))
                val s0 = Protocol.DstSetting.decode(ble.read(Protocol.OP_DST_SETTING))
                val s1 = Protocol.DstSetting.decode(ble.read(Protocol.OP_DST_SETTING))
                dstSettings = mapOf(s0.slot to s0, s1.slot to s1)
                log(WatchAction.LOAD.done)
            }
            // Steps are downloaded by WatchRepository.sync() on each fresh connection.
        }
    }

    fun syncTime() {
        viewModelScope.launch {
            op(WatchAction.TIME) {
                // The watch only takes the time together with a home city.
                if (repo.setTime()) {
                    dstState = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE))
                    record(SyncResult(true, job = SyncJob.TIME))
                    report(WatchAction.TIME.done)
                } else {
                    record(SyncResult(false, error = SyncMessages.NO_HOME_CITY, job = SyncJob.TIME))
                    report(SyncMessages.NO_HOME_CITY)
                }
            }
        }
    }

    fun fetchSteps(peek: Boolean = false) {
        viewModelScope.launch {
            op(WatchAction.STEPS) {
                val rec = ble.receive(Protocol.CAT_EXERCISE, commit = !peek) { raw ->
                    // The screen reloads via steps.changes.
                    Protocol.decodeStepRecord(raw).also { steps.ingest(it) }
                }
                val result = SyncResult(true, steps = rec?.todaySteps, job = SyncJob.STEPS)
                record(result)
                report(if (rec != null && !peek) WatchAction.STEPS.done else SyncMessages.done(result))
            }
        }
    }

    fun saveAlarms(list: List<Protocol.Alarm>, chime: Boolean) {
        viewModelScope.launch {
            op(WatchAction.ALARMS) {
                val current = Protocol.decodeAlarms(
                    ble.read(Protocol.OP_ALARM1), ble.read(Protocol.OP_ALARM2_5)
                )
                // Preserve hardware/reserved flags from the live watch state.
                val merged = list.mapIndexed { i, alarm ->
                    alarm.copy(rawFlags = current[i].rawFlags)
                }
                val (a15, a16) = Protocol.encodeAlarms(merged, chime)
                ble.write(a15); ble.write(a16)
                alarms = Protocol.decodeAlarms(ble.read(Protocol.OP_ALARM1), ble.read(Protocol.OP_ALARM2_5))
                hourlyChime = (alarms!![0].rawFlags and 0x80) != 0
                report(WatchAction.ALARMS.done)
            }
        }
    }

    /** Read-modify-write at write time: every change starts from the *current*
     *  watch state, so rapid/concurrent toggles can't clobber each other. */
    fun saveBasic(change: (Protocol.Basic) -> Protocol.Basic) {
        viewModelScope.launch {
            op(WatchAction.SETTINGS) {
                val cur = Protocol.Basic.decode(ble.read(Protocol.OP_BASIC))
                ble.write(change(cur).encode())
                // official app ends settings sessions with a time write: forces the
                // display to re-render with the new settings (24h etc.)
                // Without a home city the watch ignores that write, so its clock stays as it was.
                val city = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE)).homeCity
                if (homeCities.any { it.no == city }) repo.writeTime() else ble.write(Protocol.encodeTime())
                basic = Protocol.Basic.decode(ble.read(Protocol.OP_BASIC))
                report(WatchAction.SETTINGS.done)
            }
        }
    }

    fun saveAutoSync(enabled: Boolean) {
        viewModelScope.launch {
            op(WatchAction.AUTO_SYNC) {
                val current = Protocol.BleSettings(ble.read(Protocol.OP_BLE_SETTINGS))
                ble.write(current.withAutoSync(enabled))
                bleSettings = Protocol.BleSettings(ble.read(Protocol.OP_BLE_SETTINGS))
                    .also { learnAutoSync(it) }
                report(WatchAction.AUTO_SYNC.done)
            }
        }
    }

    fun saveConnPeriod(minutes: Int) {
        viewModelScope.launch {
            op(WatchAction.CONNECTION_TIME) {
                val current = Protocol.BleSettings(ble.read(Protocol.OP_BLE_SETTINGS))
                ble.write(current.withPeriod(minutes))
                bleSettings = Protocol.BleSettings(ble.read(Protocol.OP_BLE_SETTINGS))
                    .also { learnAutoSync(it) }
                report(WatchAction.CONNECTION_TIME.done)
            }
        }
    }

    fun saveProfile(goal: Int, height: Int, weight: Int) {
        viewModelScope.launch {
            op(WatchAction.PROFILE) {
                val cur = Protocol.Profile.decode(ble.read(Protocol.OP_EXERCISE))
                ble.write(cur.copy(stepGoal = goal, height = height, weight = weight).encode())
                profile = Protocol.Profile.decode(ble.read(Protocol.OP_EXERCISE))
                learnStepGoal()
                report(WatchAction.PROFILE.done)
            }
        }
    }

    fun saveTimer(h: Int, m: Int, s: Int) {
        viewModelScope.launch {
            op(WatchAction.TIMER) {
                val current = ble.read(Protocol.OP_TIMER)
                ble.write(Protocol.encodeTimer(h, m, s, current))
                timerRaw = ble.read(Protocol.OP_TIMER)
                report(WatchAction.TIMER.done)
            }
        }
    }

    /** home city + DST mode (initial-sync style: 1D + both 1E, then time) */
    fun saveHomeCity(city: City, dstMode: Int) {   // 0=auto,1=on,2=off
        viewModelScope.launch {
            op(WatchAction.HOME_CITY) {
                // With automatic time zone on, the watch gets the city for the phone's zone;
                // the picked one is kept for when it applies.
                val send = repo.homeToSend(city.no, dstMode) ?: HomeCity.Choice(city, dstMode, false)
                val w = repo.writeHomeCityAndTime(send.city, send.dstMode)
                // Remember it: every sync re-sends it, since the watch forgets it.
                repo.rememberHomeCity(city, dstMode)
                dstState = w.state
                dstSettings = mapOf(0 to w.home, 1 to w.world)
                report(WatchAction.HOME_CITY.done)
            }
        }
    }

    /** world city change: official transaction type 1 */
    fun saveWorldCity(city: City, dstOn: Boolean) {
        viewModelScope.launch {
            op(WatchAction.WORLD_CITY) {
                ble.write(byteArrayOf(Protocol.OP_DST_TRANSACTION, 0, 1))
                val st = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE))
                st.worldCity = city.no; st.worldAuto = true; st.worldDstOn = dstOn
                ble.write(st.encode())
                val s0 = Protocol.DstSetting.decode(ble.read(Protocol.OP_DST_SETTING))
                ble.read(Protocol.OP_DST_SETTING) // slot 1 read, discarded
                ble.write(s0.encode())
                val world = Protocol.DstSetting(1, city.no, city.tzMin, city.dstMin, city.rule)
                ble.write(world.encode())
                ble.write(byteArrayOf(Protocol.OP_DST_TRANSACTION, 1, 1))
                dstState = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE))
                dstSettings = mapOf(0 to s0, 1 to world)
                report(WatchAction.WORLD_CITY.done)
            }
        }
    }

    /** summer time mode: official transaction type 3 (0=auto,1=on,2=off) */
    fun saveDstMode(mode: Int) {
        viewModelScope.launch {
            op(WatchAction.SUMMER_TIME) {
                ble.write(byteArrayOf(Protocol.OP_DST_TRANSACTION, 0, 3))
                val st = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE))
                st.homeAuto = mode == 0
                if (mode != 0) st.homeDstOn = mode == 1
                ble.write(st.encode())
                repeat(2) {
                    val s = Protocol.DstSetting.decode(ble.read(Protocol.OP_DST_SETTING))
                    ble.write(s.encode())
                }
                ble.write(byteArrayOf(Protocol.OP_DST_TRANSACTION, 1, 3))
                dstState = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE))
                report(WatchAction.SUMMER_TIME.done)
            }
        }
    }

    /** home <-> world swap: official transaction type 2 */
    fun swapCities() {
        viewModelScope.launch {
            op(WatchAction.SWAP) {
                ble.write(byteArrayOf(Protocol.OP_DST_TRANSACTION, 0, 2))
                val st = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE))
                val tmp = st.homeCity; st.homeCity = st.worldCity; st.worldCity = tmp
                ble.write(st.encode())
                val s0 = Protocol.DstSetting.decode(ble.read(Protocol.OP_DST_SETTING))
                val s1 = Protocol.DstSetting.decode(ble.read(Protocol.OP_DST_SETTING))
                val home = Protocol.DstSetting(0, s1.city, s1.utcMin, s1.dstMin, s1.rule)
                val world = Protocol.DstSetting(1, s0.city, s0.utcMin, s0.dstMin, s0.rule)
                ble.write(home.encode())
                ble.write(world.encode())
                ble.write(byteArrayOf(Protocol.OP_DST_TRANSACTION, 1, 2))
                dstState = Protocol.DstState.decode(ble.read(Protocol.OP_DST_STATE))
                dstSettings = mapOf(0 to home, 1 to world)
                report(WatchAction.SWAP.done)
            }
        }
    }
}
