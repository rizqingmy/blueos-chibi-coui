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

        // Inspect ColorOS Fluid Cloud & Samsung One UI 7/8 Now Bar Live Activity keys
        val liveKeys = buildList {
            if (extras != null) {
                for (k in listOf("oplus_live_alert", "capsule", "android.ongoingActivity", "live_notification")) {
                    if (extras.containsKey(k)) add(k)
                }
                for (k in extras.keySet()) {
                    val kl = k.lowercase()
                    if ((kl.contains("oplus_live") || kl.contains("capsule") || kl.contains("ongoingactivity") || kl.contains("live_notification")) && k !in this) {
                        add(k)
                    }
                }
            }
        }
        val hasLiveBadge = liveKeys.isNotEmpty()
        val isClockPkg = pkg in CLOCK_PACKAGES
        val isAudioRecPkg = pkg in AUDIO_RECORDER_PACKAGES
        val isScreenRecPkg = pkg in SCREEN_RECORDER_PACKAGES

        val kind = when {
            notif.category == Notification.CATEGORY_ALARM ||
                (isClockPkg && (combined.contains("alarm") || combined.contains("time's up") || combined.contains("finished") || combined.contains("ring") || combined.contains("snooze") || combined.contains("tamat") || combined.contains("penggera"))) ||
                (combined.contains("alarm") && (combined.contains("ring") || combined.contains("snooze") || combined.contains("dismiss"))) ||
                (combined.contains("timer") && (combined.contains("time's up") || combined.contains("done") || combined.contains("finished"))) ->
                "alarm_ring"
            notif.category == Notification.CATEGORY_STOPWATCH ||
                (isClockPkg && (isOngoing || usesChrono || hasLiveBadge || combined.contains("stopwatch") || combined.contains("timer") || combined.contains("jam randik") || combined.contains("pemasa"))) ||
                ((isOngoing || usesChrono || hasLiveBadge) && (combined.contains("stopwatch") || combined.contains("jam randik") || combined.contains("timer") || combined.contains("pemasa"))) ->
                "stopwatch_run"
            (isScreenRecPkg && (isOngoing || hasLiveBadge || combined.contains("record") || combined.contains("rakam") || combined.contains("capture"))) ||
                ((isOngoing || hasLiveBadge) && (combined.contains("screen record") || combined.contains("screenrecorder") || pkg.contains("screenrecord"))) ->
                "rec_screen"
            (isAudioRecPkg && (isOngoing || hasLiveBadge || combined.contains("record") || combined.contains("rakam") || combined.contains("voice"))) ||
                ((isOngoing || hasLiveBadge) && (combined.contains("recording") || pkg.contains("soundrecorder") || pkg.contains("voicenote") || pkg.contains("recorder"))) ->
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

        AppLogger.i(
            "REACTION",
            "LiveActivity detected: kind=$kind pkg=$pkg ongoing=$isOngoing chrono=$usesChrono liveKeys=${if (liveKeys.isEmpty()) "none" else liveKeys.joinToString(",")}",
        )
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
        if (activeKeys.remove(key)) {
            AppLogger.i("REACTION", "LiveActivity ended: pkg=${sbn.packageName}")
        }
    }

    companion object {
        private const val COOLDOWN_MS = 18_000L

        private val CLOCK_PACKAGES = setOf(
            "com.coloros.alarmclock",
            "com.oneplus.deskclock",
            "com.sec.android.app.clockpackage",
            "com.google.android.deskclock",
            "com.android.deskclock",
        )

        private val AUDIO_RECORDER_PACKAGES = setOf(
            "com.oneplus.soundrecorder",
            "com.coloros.soundrecorder",
            "com.sec.android.app.voicenote",
        )

        private val SCREEN_RECORDER_PACKAGES = setOf(
            "com.oplus.screenrecorder",
            "com.coloros.screenrecorder",
            "com.samsung.android.app.smartcapture",
        )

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
