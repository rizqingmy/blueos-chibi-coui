package com.rizqing.blueoschibi.overlay

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.rizqing.blueoschibi.data.AppLogger
import com.rizqing.blueoschibi.data.ChibiPrefs

/**
 * Lightweight optional listener for System Live Activities / Live Alerts
 * (Stopwatch, Timer, Alarm, Voice Recorder, Screen Recorder).
 */
class LiveActivityListenerService : NotificationListenerService() {

    private val activeKeys = HashSet<String>()
    private val lastCategoryAt = HashMap<String, Long>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        AppLogger.i("REACTION", "LiveActivityListenerService connected")
    }

    override fun onListenerDisconnected() {
        isConnected = false
        activeKeys.clear()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val item = sbn ?: return
        val pkg = item.packageName ?: return
        if (pkg == packageName) return

        val cfg = ChibiPrefs.load(this)
        if (!cfg.overlayEnabled || !cfg.reactionsMaster || !cfg.reactLiveActivities) return

        val notif = item.notification ?: return
        val isOngoing = (notif.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val extras = notif.extras
        val usesChrono = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val combined = "$title $text ${notif.category.orEmpty()} $pkg".lowercase()

        val kind = when {
            notif.category == Notification.CATEGORY_ALARM ||
                (combined.contains("alarm") && (combined.contains("ring") || combined.contains("snooze") || combined.contains("dismiss"))) ||
                (combined.contains("timer") && (combined.contains("time's up") || combined.contains("done") || combined.contains("finished"))) ->
                "alarm_ring"
            notif.category == Notification.CATEGORY_STOPWATCH ||
                (isOngoing && usesChrono && (combined.contains("stopwatch") || combined.contains("jam randik") || combined.contains("timer") || pkg.contains("clock") || pkg.contains("alarmclock"))) ->
                "stopwatch_run"
            isOngoing && (combined.contains("screen record") || combined.contains("screenrecorder") || pkg.contains("screenrecord")) ->
                "rec_screen"
            isOngoing && (combined.contains("recording") || pkg.contains("soundrecorder") || pkg.contains("recorder")) ->
                "rec_audio"
            else -> null
        } ?: return

        val key = item.key
        val isNewKey = activeKeys.add(key)
        if (!isNewKey && kind != "alarm_ring") return

        val now = SystemClock.uptimeMillis()
        val prev = lastCategoryAt[kind] ?: 0L
        if (now - prev < COOLDOWN_MS) return
        lastCategoryAt[kind] = now

        AppLogger.i("REACTION", "LiveActivity detected: kind=$kind pkg=$pkg")
        try {
            startService(
                Intent(this, ChibiOverlayService::class.java).apply {
                    action = ChibiOverlayService.ACTION_LIVE_ACTIVITY
                    putExtra("kind", kind)
                },
            )
        } catch (_: Exception) {
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        activeKeys.remove(key)
    }

    companion object {
        private const val COOLDOWN_MS = 18_000L

        @Volatile
        var isConnected: Boolean = false
            private set

        fun isEnabled(ctx: Context): Boolean {
            if (isConnected) return true
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val expected = "${ctx.packageName}/${LiveActivityListenerService::class.java.name}"
            return flat.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
