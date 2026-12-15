package dev.trrrst.watch.listen

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dev.trrrst.watch.MainActivity
import dev.trrrst.watch.TrrrstApp

/** Shows the "needs attention" notification and keeps what it depends on in prefs
 *  `watch`. All decisions are in [SyncAlert]. It can only run when the app does: if the
 *  phone never wakes the app, Settings shows the same text when the app is opened. */
object SyncAlerts {
    private const val CHANNEL = "sync_attention"
    private const val NOTIFICATION_ID = 32
    private const val KEY_ON_SINCE = "autoSyncSince"
    private const val KEY_ALERTED = "syncAlertedAt"
    private const val KEY_MISSES = "syncMisses"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private fun notifications(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
    private fun misses(ctx: Context) = SyncAlert.decodeMisses(prefs(ctx).getString(KEY_MISSES, null))

    private fun since(ctx: Context): Long = maxOf(
        SyncAlert.lastOk((ctx.applicationContext as TrrrstApp).syncLog.records.value),
        prefs(ctx).getLong(KEY_ON_SINCE, 0L),
    )

    /** Automatic sync was switched on or off: start fresh. */
    fun switched(ctx: Context, on: Boolean) {
        prefs(ctx).edit().apply {
            if (on) putLong(KEY_ON_SINCE, System.currentTimeMillis()) else remove(KEY_ON_SINCE)
        }.apply()
        syncWorked(ctx)
    }

    /** Any sync that worked (also one from the app) ends the gap. */
    fun syncWorked(ctx: Context) {
        prefs(ctx).edit().remove(KEY_MISSES).apply()
        notifications(ctx).cancel(NOTIFICATION_ID)
    }

    /** A planned window ended without a sync. [reason] null = it says nothing. */
    fun missed(ctx: Context, reason: MissReason?) {
        if (!ListenScheduler.status(ctx).enabled) return
        if (reason != null) {
            prefs(ctx).edit().putString(KEY_MISSES, SyncAlert.encodeMisses(misses(ctx) + reason)).apply()
        }
        val now = System.currentTimeMillis()
        if (!SyncAlert.shouldNotify(now, since(ctx), prefs(ctx).getLong(KEY_ALERTED, 0L))) return
        val why = likelyReason(ctx)
        show(ctx, SyncAlert.text(why))
        prefs(ctx).edit().putLong(KEY_ALERTED, now).apply()
        ListenLog(ctx).add("notified: no sync for a day (likely reason: ${why.name.lowercase()})")
    }

    /** The same advice for Settings, or null while all is well. */
    fun current(ctx: Context): String? =
        if (ListenScheduler.status(ctx).enabled && SyncAlert.overdue(System.currentTimeMillis(), since(ctx)))
            "${SyncAlert.TITLE}. ${SyncAlert.text(likelyReason(ctx))}"
        else null

    private fun likelyReason(ctx: Context) =
        SyncAlert.likelyReason(misses(ctx), ListenScheduler.status(ctx).autoSyncOn)

    private fun show(ctx: Context, text: String) {
        val nm = notifications(ctx)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Sync needs attention", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Shown when the watch hasn't synced for a day."
            }
        )
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        nm.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle(SyncAlert.TITLE)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
