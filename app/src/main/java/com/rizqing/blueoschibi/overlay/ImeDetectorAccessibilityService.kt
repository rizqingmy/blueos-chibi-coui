package com.rizqing.blueoschibi.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.rizqing.blueoschibi.data.AppLogger
import com.rizqing.blueoschibi.data.ChibiPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ImeStateBridge {
    private val _keyboardHeightPx = MutableStateFlow(0)
    val keyboardHeightPx: StateFlow<Int> = _keyboardHeightPx.asStateFlow()

    @Volatile
    private var insetProbeHeightPx: Int = 0

    @Volatile
    private var a11yImeHeightPx: Int = 0

    @Volatile
    var lastSource: String = "None"
        private set

    @Volatile
    var isServiceConnected: Boolean = false

    fun updateInsetProbeHeight(heightPx: Int) {
        val clean = heightPx.coerceAtLeast(0)
        if (clean == insetProbeHeightPx) return
        insetProbeHeightPx = clean
        recompute("InsetProbe")
    }

    fun updateA11yHeight(heightPx: Int) {
        val clean = heightPx.coerceAtLeast(0)
        if (clean == a11yImeHeightPx) return
        a11yImeHeightPx = clean
        recompute("Accessibility")
    }

    private fun recompute(triggerSource: String) {
        val next = maxOf(insetProbeHeightPx, a11yImeHeightPx)
        lastSource = when {
            next <= 0 -> "None"
            a11yImeHeightPx >= insetProbeHeightPx && a11yImeHeightPx > 0 -> "Accessibility"
            insetProbeHeightPx > 0 -> "InsetProbe"
            else -> triggerSource
        }
        if (_keyboardHeightPx.value != next) {
            _keyboardHeightPx.value = next
        }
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
    private var lastLoggedImeHeight = -1
    private val lastSocialAt = HashMap<String, Long>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        ImeStateBridge.isServiceConnected = true
        AppLogger.i("IME", "Accessibility IME detector connected")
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

    private fun scanWindows() {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val screenHeight = currentScreenHeightPx()
        val thresholdPx = (120f * density).toInt()
        var detectedHeight = 0
        var detectedRect: Rect? = null

        val winList = try {
            windows
        } catch (_: Throwable) {
            null
        } ?: return

        for (window in winList) {
            if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                window.getBoundsInScreen(rect)
                if (!rect.isEmpty && rect.top in 1 until screenHeight) {
                    val h = (screenHeight - rect.top).coerceAtLeast(0)
                    if (h > thresholdPx && h > detectedHeight) {
                        detectedHeight = h
                        detectedRect = Rect(rect)
                    }
                }
            }
        }

        if (detectedHeight != lastLoggedImeHeight) {
            lastLoggedImeHeight = detectedHeight
            if (detectedHeight > 0 && detectedRect != null) {
                AppLogger.i("IME", "A11y detected IME rect=$detectedRect, height=$detectedHeight")
            } else {
                AppLogger.i("IME", "A11y IME closed (height=0)")
            }
        }
        ImeStateBridge.updateA11yHeight(detectedHeight)
    }

    private fun currentScreenHeightPx(): Int {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.maximumWindowMetrics.bounds.height()
        } else {
            resources.displayMetrics.heightPixels
        }
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        ImeStateBridge.isServiceConnected = false
        ImeStateBridge.updateA11yHeight(0)
        super.onDestroy()
    }

    companion object {
        private val SOCIAL_APPS = mapOf(
            "com.zhiliaoapp.musically" to "TikTok",
            "com.ss.android.ugc.trill" to "TikTok",
            "com.instagram.android" to "Instagram",
            "com.google.android.youtube" to "YouTube",
            "com.twitter.android" to "X",
            "com.facebook.katana" to "Facebook",
            "com.reddit.frontpage" to "Reddit",
        )
    }
}
