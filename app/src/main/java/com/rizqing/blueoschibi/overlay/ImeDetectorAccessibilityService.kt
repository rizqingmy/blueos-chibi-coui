package com.rizqing.blueoschibi.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.rizqing.blueoschibi.data.ChibiPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ImeStateBridge {
    private val _keyboardTopYDp = MutableStateFlow(0f)
    val keyboardTopYDp: StateFlow<Float> = _keyboardTopYDp.asStateFlow()

    @Volatile
    var isServiceConnected: Boolean = false

    fun updateKeyboardTopPx(topPx: Int, density: Float) {
        val dp = if (topPx > 0 && density > 0f) topPx / density else 0f
        _keyboardTopYDp.value = dp
    }

    fun isEnabled(ctx: Context): Boolean {
        if (isServiceConnected) return true
        val expected = "${ctx.packageName}/${ImeDetectorAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(
            ctx.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}

class ImeDetectorAccessibilityService : AccessibilityService() {

    private val rect = Rect()
    private var lastImeTopPx = -1
    private val lastSocialAt = HashMap<String, Long>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        ImeStateBridge.isServiceConnected = true
        scanWindows()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_VIEW_FOCUSED
        ) {
            scanWindows()
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            val appName = SOCIAL_APPS[pkg] ?: return
            val now = SystemClock.uptimeMillis()
            val prev = lastSocialAt[pkg] ?: 0L
            if (now - prev >= 15 * 60_000L) {
                val cfg = ChibiPrefs.load(this)
                if (cfg.overlayEnabled && cfg.reactionsMaster && cfg.reactSocialMedia) {
                    lastSocialAt[pkg] = now
                    try {
                        startService(
                            Intent(this, ChibiOverlayService::class.java).apply {
                                action = ChibiOverlayService.ACTION_SOCIAL_APP
                                putExtra("app_name", appName)
                            },
                        )
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        ImeStateBridge.isServiceConnected = false
        ImeStateBridge.updateKeyboardTopPx(0, 1f)
        super.onDestroy()
    }

    private fun scanWindows() {
        val density = resources.displayMetrics.density
        val list = try {
            windows
        } catch (_: Exception) {
            null
        } ?: return
        var imeTop = 0
        for (i in 0 until list.size) {
            val w = list[i]
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                w.getBoundsInScreen(rect)
                if (rect.height() > 120 && rect.top > 0) {
                    imeTop = rect.top
                }
                break
            }
        }
        if (imeTop != lastImeTopPx) {
            lastImeTopPx = imeTop
            ImeStateBridge.updateKeyboardTopPx(imeTop, density)
            if (ChibiPrefs.load(this).overlayEnabled) {
                try {
                    startService(
                        Intent(this, ChibiOverlayService::class.java).apply {
                            action = ChibiOverlayService.ACTION_IME_UPDATE
                            putExtra("kb_top_dp", if (imeTop > 0) imeTop / density else 0f)
                        },
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    companion object {
        private val SOCIAL_APPS = mapOf(
            "com.zhiliaoapp.musically" to "TikTok",
            "com.ss.android.ugc.trill" to "TikTok",
            "com.instagram.android" to "Instagram",
            "com.facebook.katana" to "Facebook",
            "com.twitter.android" to "X",
            "com.google.android.youtube" to "YouTube",
            "com.instagram.barcelona" to "Threads",
            "com.reddit.frontpage" to "Reddit",
        )
    }
}
