package com.rizqing.blueoschibi.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.rizqing.blueoschibi.BlueOSChibiApp
import com.rizqing.blueoschibi.MainActivity
import com.rizqing.blueoschibi.R
import com.rizqing.blueoschibi.chibi.ChibiAudio
import com.rizqing.blueoschibi.chibi.ChibiFxView
import com.rizqing.blueoschibi.chibi.ChibiGlbHelper
import com.rizqing.blueoschibi.data.ChibiConfig
import com.rizqing.blueoschibi.data.ChibiPrefs
import com.rizqing.blueoschibi.data.ChibiStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/**
 * Non-rooted floating multi-chibi companion using Android TYPE_APPLICATION_OVERLAY.
 * Renders all active chibis (up to 5) inside a SINGLE full-screen FLAG_NOT_TOUCHABLE transparent
 * SurfaceView backed by a SINGLE Filament Engine, Scene, View, SwapChain, and Choreographer loop,
 * paired with small per-chibi touch-proxy views so SurfaceFlinger never relayouts the render surface.
 */
class ChibiOverlayService : Service() {

    private data class Shelf(val l: Float, val r: Float, val top: Float, val ground: Boolean = false)

    private lateinit var wm: WindowManager
    private lateinit var audio: ChibiAudio
    private lateinit var stageRoot: FrameLayout
    private lateinit var stageLp: WindowManager.LayoutParams
    private lateinit var surfaceView: SurfaceView
    private lateinit var fxOverlay: ChibiFxView
    private var stageAttached = false
    private var imeProbe: View? = null
    private var imeGlobalListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var imeFullHeightPx = 0

    // Bounded overlay window rect (strictly < 70% of screen area to avoid ColorOS/OxygenOS warning)
    private var stageXPx = 0
    private var stageYPx = 0
    private var stageWPx = 400
    private var stageHPx = 400

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var density = 3f
    private var screenWPx = 1080
    private var screenHPx = 2400
    private var imeHeightDp = 0f
    private var safeTopDp = 32f
    private var safeBottomDp = 24f
    private var safeLeftDp = 0f
    private var safeRightDp = 0f

    private var cfg = ChibiConfig()
    private var gl: SharedSceneGl? = null
    private val pets = ArrayList<OverlayPet>(ChibiPrefs.MAX_ACTIVE_CHIBIS)
    private val shelves = ArrayList<Shelf>()
    private var groundShelf = Shelf(16f, 360f, 700f, true)

    private var loadedSig = ""
    private var running = false
    private var destroyed = false
    private var inAppForeground = false
    private var screenOffPaused = false
    private var thermalThrottled = false
    private var thermalListener: Any? = null
    private var a11yImeTopYDp = 0f
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var imeBridgeJob: Job? = null
    private var lastFrameNanos = 0L
    private var lastDrawNanos = 0L
    private var nextAutoTalk = 0L
    private var lastStatTickMs = 0L

    // System state listeners & flags
    private var silentModeActive = false
    private var musicPlayingActive = false
    private var lastNightMask = -1
    private var batteryFullNotified = false
    private var netInitialized = false
    private var torchInitialized = false

    private var audioMgr: AudioManager? = null
    private var powerMgr: PowerManager? = null
    private var playbackCb: AudioManager.AudioPlaybackCallback? = null
    private var connMgr: ConnectivityManager? = null
    private var netCb: ConnectivityManager.NetworkCallback? = null
    private var camMgr: CameraManager? = null
    private var torchCb: CameraManager.TorchCallback? = null
    private var sysReceiverRegistered = false

    private val musicPollRun = object : Runnable {
        override fun run() {
            if (destroyed) return
            val interactive = powerMgr?.isInteractive ?: true
            if (interactive && cfg.reactionsMaster && cfg.reactMusic) {
                val playing = audioMgr?.isMusicActive == true
                if (playing != musicPlayingActive) {
                    musicPlayingActive = playing
                    if (playing) {
                        triggerSystemReaction("music_on", ChibiFxView.EMOTE_NOTE, dance = true)
                    }
                }
            }
            main.postDelayed(this, 1500L)
        }
    }

    private val sysReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (destroyed) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOffPaused = true
                    running = false
                    Choreographer.getInstance().removeFrameCallback(frame)
                    main.removeCallbacks(musicPollRun)
                    return
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    screenOffPaused = false
                    main.removeCallbacks(musicPollRun)
                    main.postDelayed(musicPollRun, 1500L)
                    wake()
                    return
                }
            }
            if (!cfg.reactionsMaster) return
            when (intent?.action) {
                AudioManager.RINGER_MODE_CHANGED_ACTION -> if (cfg.reactSilent) {
                    val mode = audioMgr?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
                    val nowSilent = mode != AudioManager.RINGER_MODE_NORMAL
                    if (nowSilent != silentModeActive) {
                        silentModeActive = nowSilent
                        triggerSystemReaction(
                            if (nowSilent) "silent_on" else "silent_off",
                            if (nowSilent) ChibiFxView.EMOTE_SWEAT else ChibiFxView.EMOTE_HEART,
                            hop = !nowSilent,
                        )
                    }
                }
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> if (cfg.reactAirplane) {
                    val on = intent.getBooleanExtra("state", false)
                    triggerSystemReaction(
                        if (on) "airplane_on" else "airplane_off",
                        if (on) ChibiFxView.EMOTE_WOW else ChibiFxView.EMOTE_HEART,
                        hop = on,
                    )
                }
                Intent.ACTION_POWER_CONNECTED -> if (cfg.reactBattery) {
                    batteryFullNotified = false
                    triggerSystemReaction("charge_on", ChibiFxView.EMOTE_HEART, hop = true)
                }
                Intent.ACTION_POWER_DISCONNECTED -> if (cfg.reactBattery) {
                    batteryFullNotified = false
                    triggerSystemReaction("charge_off", ChibiFxView.EMOTE_NOTE)
                }
                Intent.ACTION_BATTERY_LOW -> if (cfg.reactBattery) {
                    triggerSystemReaction("battery_low", ChibiFxView.EMOTE_SWEAT)
                }
                Intent.ACTION_BATTERY_CHANGED -> if (cfg.reactBattery) {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val pct = (level * 100) / scale
                    if (pct >= 100 && !batteryFullNotified) {
                        batteryFullNotified = true
                        triggerSystemReaction("battery_full", ChibiFxView.EMOTE_HEART, hop = true)
                    } else if (pct < 98) {
                        batteryFullNotified = false
                    }
                }
                Intent.ACTION_HEADSET_PLUG -> if (cfg.reactAudioDevice) {
                    if (intent.getIntExtra("state", 0) == 1) {
                        triggerSystemReaction("audio_dev", ChibiFxView.EMOTE_NOTE)
                    }
                }
                BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> if (cfg.reactAudioDevice) {
                    val st = intent.getIntExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, -1)
                    if (st == BluetoothAdapter.STATE_CONNECTED) {
                        triggerSystemReaction("audio_dev", ChibiFxView.EMOTE_NOTE)
                    }
                }
            }
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        main.post {
            if (!destroyed) {
                cfg = ChibiPrefs.load(this)
                if (stageAttached) {
                    stageRoot.alpha = (cfg.characterOpacityPct / 100f).coerceIn(0.2f, 1f)
                }
                rebuildShelves()
                gl?.applyQuality()
                for (i in 0 until pets.size) {
                    pets[i].applyConfig()
                }
                updateNotification()
                reloadModels()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            ChibiPrefs.update(this) { it.copy(overlayEnabled = false) }
            stopSelf()
            return
        }

        cfg = ChibiPrefs.load(this)
        density = resources.displayMetrics.density
        screenWPx = resources.displayMetrics.widthPixels
        screenHPx = resources.displayMetrics.heightPixels
        inAppForeground = BlueOSChibiApp.isAppInForeground
        lastNightMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        audio = ChibiAudio(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        powerMgr = getSystemService(POWER_SERVICE) as? PowerManager
        screenOffPaused = powerMgr?.isInteractive == false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val tl = PowerManager.OnThermalStatusChangedListener { status ->
                    thermalThrottled = status >= PowerManager.THERMAL_STATUS_MODERATE
                }
                thermalListener = tl
                powerMgr?.addThermalStatusListener(tl)
                thermalThrottled = (powerMgr?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_MODERATE
            } catch (_: Exception) {
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, buildNotification())
        }
        attachStageOverlay()
        attachImeProbe()
        registerSystemReactions()
        imeBridgeJob = serviceScope.launch {
            ImeStateBridge.keyboardTopYDp.collect { topYDp ->
                a11yImeTopYDp = topYDp
                val screenHDp = screenHPx / density
                val kbDp = if (topYDp > 0f && topYDp < screenHDp - 80f) (screenHDp - topYDp) else 0f
                updateImeHeight(kbDp)
            }
        }
        rebuildShelves()
        ChibiPrefs.registerListener(this, prefListener)
        applyForegroundVisibility()
        reloadModels()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val mask = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (mask != lastNightMask) {
            lastNightMask = mask
            if (cfg.reactionsMaster && cfg.reactTheme) {
                val dark = mask == Configuration.UI_MODE_NIGHT_YES
                triggerSystemReaction(
                    if (dark) "theme_dark" else "theme_light",
                    if (dark) ChibiFxView.EMOTE_NOTE else ChibiFxView.EMOTE_HEART,
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ChibiPrefs.update(this) { it.copy(overlayEnabled = false) }
                clearPets()
                detachStageOverlay()
                detachImeProbe()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAT -> {
                for (i in 0 until pets.size) pets[i].patBurst()
                audio.playPick(cfg.soundMode)
                wake()
            }
            ACTION_TOGGLE_LOCK -> {
                val updated = ChibiPrefs.update(this) { it.copy(touchLocked = !it.touchLocked) }
                cfg = updated
                for (i in 0 until pets.size) pets[i].applyConfig()
                updateNotification()
            }
            ACTION_APP_FOREGROUND -> {
                inAppForeground = true
                applyForegroundVisibility()
            }
            ACTION_APP_BACKGROUND -> {
                inAppForeground = false
                applyForegroundVisibility()
            }
            ACTION_IME_UPDATE -> {
                val topDp = intent.getFloatExtra("kb_top_dp", 0f)
                a11yImeTopYDp = topDp
                val screenHDp = screenHPx / density
                val kbDp = if (topDp > 0f && topDp < screenHDp - 80f) (screenHDp - topDp) else 0f
                updateImeHeight(kbDp)
            }
            ACTION_SOCIAL_APP -> {
                val appName = intent.getStringExtra("app_name") ?: return START_STICKY
                if (cfg.reactionsMaster && cfg.reactSocialMedia && !inAppForeground && !silentModeActive && stageAttached && pets.isNotEmpty()) {
                    val p = pets[0]
                    fxOverlay.emote(ChibiFxView.EMOTE_WOW) { p.publicAnchor() }
                    if (cfg.speech) {
                        fxOverlay.speak(ChibiStrings.socialMediaLine(appName, cfg), force = true) { p.publicAnchor() }
                    }
                    wake()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        destroyed = true
        running = false
        imeBridgeJob?.cancel()
        serviceScope.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (thermalListener as? PowerManager.OnThermalStatusChangedListener)?.let { tl ->
                try {
                    powerMgr?.removeThermalStatusListener(tl)
                } catch (_: Exception) {
                }
            }
        }
        thermalListener = null
        main.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(frame)
        unregisterSystemReactions()
        try {
            ChibiPrefs.unregisterListener(this, prefListener)
        } catch (_: Exception) {
        }
        clearPets()
        detachStageOverlay()
        detachImeProbe()
        gl?.destroy()
        gl = null
        if (::audio.isInitialized) audio.release()
        io.shutdownNow()
        super.onDestroy()
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun applyForegroundVisibility() {
        val vis = if (inAppForeground) View.GONE else View.VISIBLE
        if (stageAttached) {
            stageRoot.visibility = vis
        }
        for (i in 0 until pets.size) {
            pets[i].setTouchVisible(!inAppForeground)
        }
        if (inAppForeground) {
            running = false
            Choreographer.getInstance().removeFrameCallback(frame)
        } else {
            wake()
        }
    }

    private fun attachStageOverlay() {
        surfaceView = SurfaceView(this).apply {
            setZOrderOnTop(true)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        fxOverlay = ChibiFxView(this)
        stageRoot = FrameLayout(this).apply {
            addView(
                surfaceView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            addView(
                fxOverlay,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        stageWPx = (screenWPx * 0.52f).toInt().coerceAtLeast(260)
        stageHPx = (screenHPx * 0.42f).toInt().coerceAtLeast(260)
        stageXPx = ((screenWPx - stageWPx) / 2).coerceAtLeast(0)
        stageYPx = ((screenHPx - stageHPx) / 2).coerceAtLeast(0)

        stageLp = WindowManager.LayoutParams(
            stageWPx,
            stageHPx,
            stageXPx,
            stageYPx,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 1.0f
        }
        try {
            wm.addView(stageRoot, stageLp)
            stageAttached = true
            stageRoot.alpha = (cfg.characterOpacityPct / 100f).coerceIn(0.2f, 1f)
            fxOverlay.setOriginOffsetDp(stageXPx / density, stageYPx / density)
        } catch (e: Exception) {
            Log.w(TAG, "Failed attaching bounded stage overlay", e)
        }
    }

    private fun detachStageOverlay() {
        if (stageAttached) {
            try {
                wm.removeView(stageRoot)
            } catch (_: Exception) {
            }
            stageAttached = false
        }
    }

    private fun attachImeProbe() {
        val probe = View(this)
        imeFullHeightPx = 0
        @Suppress("DEPRECATION")
        val lp = WindowManager.LayoutParams(
            1,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.TOP
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            alpha = 1.0f
        }
        val checkProbeHeight = {
            val h = probe.height
            if (h > imeFullHeightPx) {
                imeFullHeightPx = h
            }
            if (imeFullHeightPx > 0 && h > 0) {
                val kbPx = max(0, imeFullHeightPx - h)
                val kbDp = kbPx / density
                updateImeHeight(if (kbDp > 150f) kbDp else 0f)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            probe.setOnApplyWindowInsetsListener { _, insets ->
                val status = insets.getInsets(WindowInsets.Type.statusBars())
                val nav = insets.getInsets(WindowInsets.Type.navigationBars())
                safeTopDp = max(24f, status.top / density)
                safeBottomDp = max(16f, nav.bottom / density)
                safeLeftDp = max(status.left, nav.left) / density
                safeRightDp = max(status.right, nav.right) / density
                insets
            }
        }
        probe.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            checkProbeHeight()
        }
        val globalListener = ViewTreeObserver.OnGlobalLayoutListener {
            checkProbeHeight()
        }
        probe.viewTreeObserver.addOnGlobalLayoutListener(globalListener)
        imeGlobalListener = globalListener
        try {
            wm.addView(probe, lp)
            imeProbe = probe
        } catch (e: Exception) {
            Log.w(TAG, "Failed attaching IME probe", e)
        }
    }

    private fun detachImeProbe() {
        imeProbe?.let { p ->
            imeGlobalListener?.let { l ->
                try {
                    if (p.viewTreeObserver.isAlive) p.viewTreeObserver.removeOnGlobalLayoutListener(l)
                } catch (_: Exception) {
                }
            }
            try {
                wm.removeView(p)
            } catch (_: Exception) {
            }
        }
        imeGlobalListener = null
        imeProbe = null
    }

    private fun updateImeHeight(newImeDp: Float) {
        val clamped = if (newImeDp > 40f) newImeDp else 0f
        if (abs(clamped - imeHeightDp) < 4f) return
        val wasOpen = imeHeightDp > 40f
        val nowOpen = clamped > 40f
        imeHeightDp = clamped
        rebuildShelves()
        for (i in 0 until pets.size) {
            pets[i].onKeyboardChanged(wasOpen, nowOpen)
        }
        wake()
    }

    private fun minSafeTopY(): Float {
        // Factor in status bar + chibi height + speech bubble clearance
        return safeTopDp + cfg.sizeDp + 54f
    }

    private fun rebuildShelves() {
        val screenWDp = screenWPx / density
        val screenHDp = screenHPx / density
        val leftEdge = safeLeftDp + 16f
        val rightEdge = max(leftEdge + 80f, screenWDp - safeRightDp - 16f)
        val effectiveIme = when {
            a11yImeTopYDp > 0f -> max(0f, screenHDp - a11yImeTopYDp)
            imeHeightDp > 40f -> imeHeightDp
            cfg.keyboardLift && cfg.keyboardOffsetDp > 0 -> cfg.keyboardOffsetDp.toFloat()
            else -> 0f
        }
        val kbOffset = if (cfg.keyboardLift && effectiveIme > 40f) effectiveIme + 12f else 0f
        val safeMarginBottom = max(safeBottomDp + 24f, cfg.bottomSafeMarginDp.toFloat())
        val baseFloor = screenHDp - safeMarginBottom
        val activeFloor = min(baseFloor, screenHDp - kbOffset).coerceAtLeast(minSafeTopY())

        shelves.clear()
        groundShelf = Shelf(leftEdge, rightEdge, activeFloor, ground = true)
        shelves += groundShelf

        if (cfg.gridEnabled) {
            val cols = cfg.gridCols.coerceIn(3, 6)
            val rows = cfg.gridRows.coerceIn(3, 7)
            val topStart = max(minSafeTopY(), safeTopDp + 96f)
            val dockTop = (screenHDp - safeBottomDp - 96f).coerceAtLeast(topStart + 120f)
            val rowStep = (dockTop - topStart) / rows.toFloat()
            val sidePad = safeLeftDp + 18f
            val totalW = max(80f, screenWDp - safeLeftDp - safeRightDp - 36f)
            val colW = totalW / cols.toFloat()

            for (r in 0 until rows) {
                val rowTop = topStart + r * rowStep + rowStep * 0.62f
                if (rowTop < activeFloor - 36f && rowTop >= minSafeTopY()) {
                    shelves += Shelf(sidePad, sidePad + totalW, rowTop, ground = false)
                    for (c in 0 until cols step 2) {
                        val endCol = min(cols, c + 2)
                        val l = sidePad + c * colW + 4f
                        val right = sidePad + endCol * colW - 4f
                        if (right - l >= 48f) {
                            shelves += Shelf(l, right, rowTop, ground = false)
                        }
                    }
                }
            }
        }
    }

    private fun clearPets() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frame)
        for (i in 0 until pets.size) {
            pets[i].destroy()
        }
        pets.clear()
        if (::fxOverlay.isInitialized) fxOverlay.clearAll()
    }

    private fun reloadModels() {
        if (destroyed) return
        val entries = ChibiPrefs.listModels(this)
            .filter { it.enabled }
            .take(ChibiPrefs.MAX_ACTIVE_CHIBIS)
        val sig = entries.joinToString("|") { "${it.id}:${it.sizeBytes}:${it.file?.lastModified() ?: 0L}" } +
            "|cel=${cfg.unlitCel}"
        if (sig == loadedSig) return
        loadedSig = sig
        clearPets()
        if (entries.isEmpty()) {
            gl?.destroy()
            gl = null
            return
        }
        val total = entries.size
        io.execute {
            for ((idx, entry) in entries.withIndex()) {
                if (destroyed || sig != loadedSig) return@execute
                val buf = try {
                    val raw = entry.file?.readBytes() ?: assets.open("sample_chibi.glb").use { it.readBytes() }
                    ChibiGlbHelper.glbForLoading(raw, unlit = cfg.unlitCel)
                } catch (t: Throwable) {
                    Log.w(TAG, "Overlay failed reading ${entry.displayName}", t)
                    null
                } ?: continue
                main.post {
                    if (destroyed || sig != loadedSig) return@post
                    val sharedGl = gl ?: SharedSceneGl().also { gl = it }
                    val model = sharedGl.loadModel(buf, entry.displayName) ?: return@post
                    val pet = OverlayPet(sharedGl, model, idx, total)
                    pet.setTouchVisible(!inAppForeground)
                    pets += pet
                    wake()
                }
            }
        }
    }

    private fun lowPowerEffective(): Boolean =
        cfg.lowPowerMode || (powerMgr?.isPowerSaveMode == true)

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            if (!running || destroyed || inAppForeground || screenOffPaused || pets.isEmpty()) {
                running = false
                return
            }
            Choreographer.getInstance().postFrameCallback(this)

            var anyBusy = false
            for (i in 0 until pets.size) {
                if (pets[i].isBusy()) {
                    anyBusy = true
                    break
                }
            }
            val lowPower = lowPowerEffective()
            val capFps = when {
                thermalThrottled -> 10
                lowPower -> if (anyBusy) 22 else 10
                else -> if (anyBusy) 30 else min(cfg.idleFps, 15)
            }.coerceAtLeast(10)
            val minIntervalNanos = (1_000_000_000L / capFps) - 1_500_000L
            if (lastDrawNanos != 0L && nanos - lastDrawNanos < minIntervalNanos) return

            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((nanos - lastFrameNanos).coerceIn(1_000_000L, 50_000_000L)) / 1_000_000_000f
            }
            lastFrameNanos = nanos
            lastDrawNanos = nanos
            val now = SystemClock.uptimeMillis()
            if (lastStatTickMs == 0L) {
                lastStatTickMs = now
            } else if (now - lastStatTickMs >= 30_000L) {
                val deltaSec = (now - lastStatTickMs) / 1000L
                lastStatTickMs = now
                ChibiPrefs.addCompanionSeconds(this@ChibiOverlayService, deltaSec)
            }

            for (i in 0 until pets.size) {
                pets[i].step(dt, now)
            }
            syncStageBounds()
            gl?.draw(nanos)
            if (stageAttached) fxOverlay.step(now)

            if (cfg.speech && !silentModeActive && now > nextAutoTalk && pets.isNotEmpty()) {
                val intervalBase = if (lowPower) 360_000L else 180_000L
                nextAutoTalk = now + intervalBase + (Math.random() * 180_000L).toLong()
                var idleCount = 0
                for (i in 0 until pets.size) {
                    if (!pets[i].isBusy()) idleCount++
                }
                if (idleCount > 0) {
                    var pick = (Math.random() * idleCount).toInt()
                    for (i in 0 until pets.size) {
                        if (!pets[i].isBusy()) {
                            if (pick == 0) {
                                pets[i].sayIdleLine()
                                break
                            }
                            pick--
                        }
                    }
                }
            }
        }
    }

    private fun syncStageBounds() {
        if (!stageAttached || pets.isEmpty()) return
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (i in 0 until pets.size) {
            val (px, py) = pets[i].currentPosDp()
            if (px < minX) minX = px
            if (px > maxX) maxX = px
            if (py < minY) minY = py
            if (py > maxY) maxY = py
        }
        val padSide = cfg.sizeDp * 0.75f + 56f
        val padTop = cfg.sizeDp + 64f
        val padBottom = 48f
        val reqLeftPx = ((minX - padSide) * density).toInt().coerceIn(0, max(0, screenWPx - 200))
        val reqTopPx = ((minY - padTop) * density).toInt().coerceIn(0, max(0, screenHPx - 200))
        val reqRightPx = ((maxX + padSide) * density).toInt().coerceIn(reqLeftPx + 200, screenWPx)
        val reqBottomPx = ((maxY + padBottom) * density).toInt().coerceIn(reqTopPx + 200, screenHPx)

        // Full union of all active chibis' bounding boxes so no chibi is ever sliced when apart
        val newW = (reqRightPx - reqLeftPx).coerceIn(200, screenWPx)
        val newH = (reqBottomPx - reqTopPx).coerceIn(200, screenHPx)
        val newX = reqLeftPx.coerceIn(0, max(0, screenWPx - newW))
        val newY = reqTopPx.coerceIn(0, max(0, screenHPx - newH))

        // Only relayout if a chibi gets close to the current box edge or size differs noticeably
        val curRight = stageXPx + stageWPx
        val curBottom = stageYPx + stageHPx
        val needsMove = reqLeftPx < stageXPx + 8 || reqRightPx > curRight - 8 ||
            reqTopPx < stageYPx + 8 || reqBottomPx > curBottom - 8 ||
            abs(newW - stageWPx) > (48 * density) || abs(newH - stageHPx) > (48 * density)

        if (needsMove && (newX != stageXPx || newY != stageYPx || newW != stageWPx || newH != stageHPx)) {
            stageXPx = newX
            stageYPx = newY
            stageWPx = newW
            stageHPx = newH
            stageLp.x = newX
            stageLp.y = newY
            stageLp.width = newW
            stageLp.height = newH
            fxOverlay.setOriginOffsetDp(newX / density, newY / density)
            try {
                if (stageRoot.isAttachedToWindow) wm.updateViewLayout(stageRoot, stageLp)
            } catch (_: Exception) {
            }
        }
    }

    private fun wake() {
        if (running || destroyed || inAppForeground || screenOffPaused || pets.isEmpty()) return
        running = true
        lastFrameNanos = 0L
        lastDrawNanos = 0L
        Choreographer.getInstance().removeFrameCallback(frame)
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun updateNotification() {
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "BA Companion Overlay", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            mgr.createNotificationChannel(ch)
        }
        val openPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val patPi = PendingIntent.getService(
            this, 2, Intent(this, ChibiOverlayService::class.java).apply { action = ACTION_PAT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val lockPi = PendingIntent.getService(
            this, 3, Intent(this, ChibiOverlayService::class.java).apply { action = ACTION_TOGGLE_LOCK },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, ChibiOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val lockLabel = if (cfg.touchLocked) getString(R.string.notif_unlock) else getString(R.string.notif_lock)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_chibi_notif)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(
                if (cfg.touchLocked) {
                    "Touch-through locked • Tap $lockLabel to interact"
                } else {
                    "Grid ${cfg.gridCols}×${cfg.gridRows} • Tap ${getString(R.string.notif_stop)} anytime"
                },
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setContentIntent(openPi)
            .addAction(0, getString(R.string.notif_pat), patPi)
            .addAction(0, lockLabel, lockPi)
            .addAction(0, getString(R.string.notif_stop), stopPi)
            .setOngoing(true)
            .build()
    }

    private fun triggerSystemReaction(kind: String, emote: Int, hop: Boolean = false, dance: Boolean = false) {
        if (destroyed || inAppForeground || pets.isEmpty()) return
        main.post {
            if (destroyed || inAppForeground || pets.isEmpty()) return@post
            for (i in 0 until pets.size) {
                val p = pets[i]
                when {
                    dance -> p.danceQuiet()
                    hop -> p.hopInPlace()
                }
                if (stageAttached) {
                    fxOverlay.emote(emote) { p.publicAnchor() }
                    if (i == 0 && cfg.speech) {
                        fxOverlay.speak(ChibiStrings.reactionLine(kind, cfg), force = true) { p.publicAnchor() }
                    }
                }
            }
            wake()
        }
    }

    private fun registerSystemReactions() {
        try {
            powerMgr = getSystemService(POWER_SERVICE) as? PowerManager
            val am = getSystemService(AUDIO_SERVICE) as? AudioManager
            audioMgr = am
            if (am != null) {
                silentModeActive = am.ringerMode != AudioManager.RINGER_MODE_NORMAL
                musicPlayingActive = am.isMusicActive
                val cb = object : AudioManager.AudioPlaybackCallback() {
                    override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                        if (destroyed || !cfg.reactionsMaster || !cfg.reactMusic) return
                        val playing = am.isMusicActive || !configs.isNullOrEmpty()
                        if (playing != musicPlayingActive) {
                            musicPlayingActive = playing
                            if (playing) {
                                triggerSystemReaction("music_on", ChibiFxView.EMOTE_NOTE, dance = true)
                            }
                        }
                    }
                }
                playbackCb = cb
                am.registerAudioPlaybackCallback(cb, main)
            }
            main.postDelayed(musicPollRun, 1500L)
        } catch (_: Exception) {
        }

        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_LOW)
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_HEADSET_PLUG)
                addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            }
            ContextCompat.registerReceiver(this, sysReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            sysReceiverRegistered = true
        } catch (_: Exception) {
        }

        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
            connMgr = cm
            if (cm != null) {
                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (!netInitialized) {
                            netInitialized = true
                            return
                        }
                        if (cfg.reactionsMaster && cfg.reactNetwork) {
                            triggerSystemReaction("net_ok", ChibiFxView.EMOTE_HEART)
                        }
                    }

                    override fun onLost(network: Network) {
                        if (!netInitialized) {
                            netInitialized = true
                            return
                        }
                        if (cfg.reactionsMaster && cfg.reactNetwork) {
                            triggerSystemReaction("net_lost", ChibiFxView.EMOTE_SWEAT)
                        }
                    }
                }
                netCb = cb
                cm.registerDefaultNetworkCallback(cb)
            }
        } catch (_: Exception) {
        }

        try {
            val cam = getSystemService(CAMERA_SERVICE) as? CameraManager
            camMgr = cam
            if (cam != null) {
                val cb = object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (!torchInitialized) {
                            torchInitialized = true
                            return
                        }
                        if (enabled && cfg.reactionsMaster && cfg.reactTorch) {
                            triggerSystemReaction("torch_on", ChibiFxView.EMOTE_WOW, hop = true)
                        }
                    }
                }
                torchCb = cb
                cam.registerTorchCallback(cb, main)
            }
        } catch (_: Exception) {
        }
    }

    private fun unregisterSystemReactions() {
        main.removeCallbacks(musicPollRun)
        if (sysReceiverRegistered) {
            try {
                unregisterReceiver(sysReceiver)
            } catch (_: Exception) {
            }
            sysReceiverRegistered = false
        }
        playbackCb?.let { cb ->
            try {
                audioMgr?.unregisterAudioPlaybackCallback(cb)
            } catch (_: Exception) {
            }
        }
        playbackCb = null
        netCb?.let { cb ->
            try {
                connMgr?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
            }
        }
        netCb = null
        torchCb?.let { cb ->
            try {
                camMgr?.unregisterTorchCallback(cb)
            } catch (_: Exception) {
            }
        }
        torchCb = null
    }

    // ------------------------------------------------------------------ Single Shared Filament Engine & Scene

    private inner class SharedSceneGl {
        val engine: Engine = Engine.create()
        val renderer: Renderer = engine.createRenderer()
        val scene: Scene = engine.createScene()
        val view = engine.createView()
        val camEntity = EntityManager.get().create()
        val camera: Camera = engine.createCamera(camEntity)
        val ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
        val provider = UbershaderProvider(engine)
        val loader = AssetLoader(engine, provider, EntityManager.get())
        val resources = ResourceLoader(engine)
        val lights = IntArray(2) { EntityManager.get().create() }
        var swap: SwapChain? = null
        private var vpW = 0
        private var vpH = 0
        private var msaaEnabled = false

        init {
            view.scene = scene
            view.camera = camera
            view.blendMode = com.google.android.filament.View.BlendMode.TRANSLUCENT
            view.isPostProcessingEnabled = false
            view.antiAliasing = com.google.android.filament.View.AntiAliasing.NONE
            view.isShadowingEnabled = false
            view.dithering = com.google.android.filament.View.Dithering.NONE
            applyQuality()

            renderer.clearOptions = renderer.clearOptions.apply {
                clear = true
                clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
            }
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1f, 1f, 1f).intensity(110_000f).direction(0.4f, -0.8f, -0.6f).build(engine, lights[0])
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.85f, 0.9f, 1f).intensity(45_000f).direction(-0.5f, -0.2f, -0.8f).build(engine, lights[1])
            scene.addEntities(lights)
            camera.lookAt(0.0, 0.0, 5000.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)

            ui.isOpaque = false
            ui.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        try {
                            surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
                        } catch (_: Exception) {
                        }
                    }
                    swap?.let { engine.destroySwapChain(it) }
                    swap = engine.createSwapChain(surface, ui.swapChainFlags)
                    syncViewport(surfaceView.width, surfaceView.height)
                    wake()
                }

                override fun onDetachedFromSurface() {
                    swap?.let {
                        engine.destroySwapChain(it)
                        engine.flushAndWait()
                    }
                    swap = null
                }

                override fun onResized(width: Int, height: Int) {
                    val w = if (width > 0) width else surfaceView.width
                    val h = if (height > 0) height else surfaceView.height
                    syncViewport(w, h)
                }
            }
            ui.attachTo(surfaceView)
        }

        fun applyQuality() {
            val lowPower = lowPowerEffective()
            view.antiAliasing = com.google.android.filament.View.AntiAliasing.NONE
            view.isPostProcessingEnabled = false
            view.isShadowingEnabled = false
            view.dithering = com.google.android.filament.View.Dithering.NONE
            view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply {
                enabled = true
                if (lowPower || thermalThrottled) {
                    minScale = 0.55f
                    maxScale = 0.60f
                } else {
                    minScale = 0.60f
                    maxScale = 0.65f
                }
            }
            if (msaaEnabled) {
                msaaEnabled = false
                view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply {
                    enabled = false
                }
            }
        }

        private fun syncViewport(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            if (vpW != w || vpH != h) {
                vpW = w
                vpH = h
                view.viewport = Viewport(0, 0, w, h)
                ui.setDesiredSize(w, h)
            }
            val ox = (stageXPx / density).toDouble()
            val oy = (stageYPx / density).toDouble()
            val wDp = (w / density).toDouble()
            val hDp = (h / density).toDouble()
            camera.setProjection(Camera.Projection.ORTHO, ox, ox + wDp, -(oy + hDp), -oy, 1.0, 10000.0)
        }

        fun loadModel(buf: ByteBuffer, name: String): ChibiGlbHelper.Model? {
            val asset = loader.createAsset(buf) ?: run {
                Log.w(TAG, "Overlay invalid glb: $name")
                return null
            }
            resources.loadResources(asset)
            resources.evictResourceData()
            asset.releaseSourceData()
            scene.addEntities(asset.entities)
            return ChibiGlbHelper.Model(engine, asset, name)
        }

        fun unloadModel(m: ChibiGlbHelper.Model) {
            scene.removeEntities(m.asset.entities)
            loader.destroyAsset(m.asset)
        }

        fun draw(nanos: Long) {
            val s = swap ?: return
            if (surfaceView.width > 0 && surfaceView.height > 0) {
                syncViewport(surfaceView.width, surfaceView.height)
            } else if (vpW > 0 && vpH > 0) {
                syncViewport(vpW, vpH)
            }
            if (vpW <= 0 || vpH <= 0) return
            if (renderer.beginFrame(s, nanos)) {
                renderer.render(view)
                renderer.endFrame()
            }
        }

        fun destroy() {
            ui.detach()
            swap?.let { engine.destroySwapChain(it) }
            swap = null
            resources.destroy()
            loader.destroy()
            provider.destroyMaterials()
            provider.destroy()
            lights.forEach { engine.destroyEntity(it) }
            engine.destroyCameraComponent(camEntity)
            engine.destroyView(view)
            engine.destroyScene(scene)
            engine.destroyRenderer(renderer)
            engine.destroy()
        }
    }

    // ------------------------------------------------------------------ Chibi Actor + Small Touch Proxy

    @SuppressLint("ClickableViewAccessibility")
    private inner class OverlayPet(
        private val sg: SharedSceneGl,
        private val model: ChibiGlbHelper.Model,
        index: Int,
        total: Int,
    ) {
        private val touchTarget = object : View(this@ChibiOverlayService) {
            override fun onTouchEvent(event: MotionEvent): Boolean = handleTouch(event)
        }
        private val touchLp: WindowManager.LayoutParams

        private var touchW = calcTouchW()
        private var touchH = calcTouchH()
        private var lastTouchX = Int.MIN_VALUE
        private var lastTouchY = Int.MIN_VALUE
        private var lastTouchW = -1
        private var lastTouchH = -1
        private var lastTouchFlags = -1

        private val screenWDp = screenWPx / density
        private var petX = 160f
        private var petY = groundShelf.top
        private var currentShelf: Shelf = groundShelf

        // Remember resting area before IME keyboard lift
        private var wasLiftedByIme = false
        private var preImeY = groundShelf.top
        private var preImeShelf: Shelf = groundShelf

        private var state = IDLE
        private var until = 0L
        private var start = 0L
        private var sitFor = 0L
        private var targetX = 160f
        private var hx0 = 0f
        private var hy0 = 0f
        private var hopArc = 0f
        private var hopDur = 600f
        private var face = 0f
        private var turn = 0f
        private var vx = 0f
        private var vy = 0f

        private var clip = -1
        private var clipT = 0f
        private var once = false
        private var prevClip = -1
        private var prevT = 0f
        private var prevOnce = false
        private var fade = 1f

        private var patOn = false
        private var patAmt = 0f
        private var patOff = 0f
        private var patOffNow = 0f
        private var bob = 0f
        private var strokes = 0
        private var dir = 0f
        private var lastPatX = 0f
        private var heartAt = 0L

        private var downRawX = 0f
        private var downRawY = 0f
        private var downX = 0f
        private var downY = 0f
        private var downTime = 0L
        private var lastRawX = 0f
        private var lastRawY = 0f
        private var lastMoveT = 0L
        private var velX = 0f
        private var velY = 0f
        private var lastTapAt = 0L
        private var onHead = false
        private var patting = false
        private var held = false
        private var startPetX = 0f
        private var startPetY = 0f

        private val holdRun = Runnable {
            if (!patting && !held) {
                held = true
                state = HELD
                face = 0f
                play(if (model.pick >= 0) model.pick else model.idle, true)
                if (stageAttached) fxOverlay.emote(ChibiFxView.EMOTE_WOW) { anchor() }
                audio.playPick(cfg.soundMode)
                wake()
            }
        }

        private fun calcTouchW(): Int {
            val scale = (cfg.touchAreaPct / 100f).coerceIn(0.5f, 1.15f)
            val maxPx = (72f * density).toInt()
            return (cfg.sizeDp * 0.55f * scale * density).toInt().coerceIn(48, maxPx)
        }

        private fun calcTouchH(): Int {
            val scale = (cfg.touchAreaPct / 100f).coerceIn(0.5f, 1.15f)
            val maxPx = (72f * density).toInt()
            return (cfg.sizeDp * 0.58f * scale * density).toInt().coerceIn(48, maxPx)
        }

        private fun touchFlags(): Int =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL

        init {
            val nonGround = shelves.filter { !it.ground }
            currentShelf = if (nonGround.isNotEmpty() && index % 2 == 1) {
                nonGround[(index * 2) % nonGround.size]
            } else {
                groundShelf
            }
            val mg = margin()
            val span = max(20f, currentShelf.r - currentShelf.l - 2 * mg)
            val frac = if (total <= 1) 0.5f else (index + 0.5f) / total.toFloat()
            petX = (currentShelf.l + mg + span * frac).coerceIn(currentShelf.l + mg, max(currentShelf.l + mg, currentShelf.r - mg))
            petY = currentShelf.top.coerceIn(minSafeTopY(), groundShelf.top)

            touchLp = WindowManager.LayoutParams(
                touchW,
                touchH,
                overlayWindowType(),
                touchFlags(),
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            if (!cfg.touchLocked) {
                wm.addView(touchTarget, touchLp)
            }
            syncTouchPosition()
            idle(SystemClock.uptimeMillis(), 900L + (index * 500L))
        }

        fun setTouchVisible(visible: Boolean) {
            if (cfg.touchLocked) {
                if (touchTarget.isAttachedToWindow) {
                    try {
                        wm.removeView(touchTarget)
                    } catch (_: Exception) {
                    }
                }
                return
            }
            touchTarget.visibility = if (visible) View.VISIBLE else View.GONE
        }

        private fun margin() = max(cfg.sizeDp * 0.35f, 18f)

        fun isBusy() = patOn || held || fade < 1f || state in BUSY_STATES

        fun onKeyboardChanged(wasOpen: Boolean, nowOpen: Boolean) {
            if (held) return
            val floorTop = groundShelf.top
            if (nowOpen && cfg.keyboardLift) {
                if (petY > floorTop - 4f || currentShelf.top > floorTop - 4f) {
                    if (!wasOpen) {
                        wasLiftedByIme = true
                        preImeY = petY
                        preImeShelf = currentShelf
                    }
                    // Smoothly hop up to sit cleanly above the keyboard
                    hx0 = petX
                    hy0 = petY
                    targetX = petX.coerceIn(groundShelf.l + margin(), max(groundShelf.l + margin(), groundShelf.r - margin()))
                    currentShelf = groundShelf
                    state = HOP
                    start = SystemClock.uptimeMillis()
                    hopArc = max(28f, abs(hy0 - floorTop) * 0.45f)
                    hopDur = 340f
                    face = 0f
                    play(if (model.hop >= 0) model.hop else model.idle, model.hop < 0)
                }
            } else if (!nowOpen && wasLiftedByIme) {
                wasLiftedByIme = false
                val destShelf = if (preImeShelf in shelves) preImeShelf else groundShelf
                hx0 = petX
                hy0 = petY
                targetX = petX.coerceIn(destShelf.l + margin(), max(destShelf.l + margin(), destShelf.r - margin()))
                currentShelf = destShelf
                state = HOP
                start = SystemClock.uptimeMillis()
                hopArc = 24f
                hopDur = 380f
                face = 0f
                play(if (model.hop >= 0) model.hop else model.idle, model.hop < 0)
            } else if (currentShelf !in shelves) {
                currentShelf = landing(petX, petY)
                state = DROP
                vy = 0f
            }
        }

        fun currentPosDp(): Pair<Float, Float> = petX to petY
        fun publicAnchor(): Pair<Float, Float> = anchor()

        fun danceQuiet() {
            if (held) return
            state = ACT
            start = SystemClock.uptimeMillis()
            face = 0f
            val clipIdx = model.acts.randomOrNull() ?: if (model.react >= 0) model.react else model.idle
            play(clipIdx, false)
        }

        fun hopInPlace() {
            if (held) return
            hx0 = petX
            hy0 = petY
            targetX = petX
            state = HOP
            start = SystemClock.uptimeMillis()
            hopArc = max(30f, cfg.sizeDp * 0.34f)
            hopDur = 420f
            play(if (model.hop >= 0) model.hop else model.idle, model.hop < 0)
        }

        fun patBurst() {
            if (stageAttached) {
                fxOverlay.emote(ChibiFxView.EMOTE_HEART) { anchor() }
                if (cfg.speech) fxOverlay.speak(ChibiStrings.appreciationLine(cfg), force = true) { anchor() }
            }
            state = REACT
            start = SystemClock.uptimeMillis()
            play(if (model.react >= 0) model.react else model.idle, false)
        }

        fun dance() {
            if (held) return
            state = ACT
            start = SystemClock.uptimeMillis()
            face = 0f
            val clipIdx = model.acts.randomOrNull() ?: if (model.react >= 0) model.react else model.idle
            play(clipIdx, false)
            if (stageAttached) {
                fxOverlay.emote(ChibiFxView.EMOTE_HEART) { anchor() }
                if (cfg.speech) fxOverlay.speak(ChibiStrings.danceLine(cfg), force = true) { anchor() }
            }
        }

        fun sayIdleLine() {
            if (!stageAttached) return
            val line = if (Math.random() < 0.55) {
                ChibiStrings.appreciationLine(cfg)
            } else {
                ChibiStrings.timeGreetingLine(cfg)
            }
            fxOverlay.speak(line) { anchor() }
        }

        fun applyConfig() {
            touchW = calcTouchW()
            touchH = calcTouchH()
            if (currentShelf !in shelves && state != HELD) {
                currentShelf = landing(petX, petY)
                petY = petY.coerceIn(minSafeTopY(), groundShelf.top)
            }
            syncTouchPosition()
        }

        private fun syncTouchPosition() {
            if (cfg.touchLocked) {
                if (touchTarget.isAttachedToWindow) {
                    try {
                        wm.removeView(touchTarget)
                    } catch (_: Exception) {
                    }
                }
                return
            }
            if (!touchTarget.isAttachedToWindow) {
                try {
                    wm.addView(touchTarget, touchLp)
                } catch (_: Exception) {
                    return
                }
            }
            val sitExtra = if (state == SIT) cfg.sizeDp * (cfg.sitDepthPct / 100f) else 0f
            val torsoPxY = (petY + sitExtra - cfg.sizeDp * 0.48f) * density
            val centerPxX = petX * density

            val tFlags = touchFlags()
            val tx = (centerPxX - touchW / 2f).toInt()
            val ty = (torsoPxY - touchH / 2f).toInt()
            if (tx != lastTouchX || ty != lastTouchY || touchW != lastTouchW || touchH != lastTouchH || tFlags != lastTouchFlags) {
                touchLp.x = tx
                touchLp.y = ty
                touchLp.width = touchW
                touchLp.height = touchH
                touchLp.flags = tFlags
                lastTouchX = tx
                lastTouchY = ty
                lastTouchW = touchW
                lastTouchH = touchH
                lastTouchFlags = tFlags
                try {
                    wm.updateViewLayout(touchTarget, touchLp)
                } catch (_: Exception) {
                }
            }
        }

        private fun landing(x: Float, y: Float): Shelf =
            shelves.filter { x >= it.l + 4f && x <= it.r - 4f && it.top >= y - 6f }
                .minByOrNull { it.top } ?: groundShelf

        private fun play(c: Int, loop: Boolean) {
            if (c < 0) return
            if (clip >= 0 && clip != c) {
                prevClip = clip
                prevT = clipT
                prevOnce = once
                fade = 0f
            }
            clip = c
            clipT = 0f
            once = !loop
        }

        private fun idle(now: Long, wait: Long = 2200L + (Math.random() * 3200).toLong()) {
            state = IDLE
            play(model.idle, true)
            until = now + wait
        }

        private fun anchor(): Pair<Float, Float> {
            val sitExtra = if (state == SIT) cfg.sizeDp * (cfg.sitDepthPct / 100f) else 0f
            return petX to (petY + sitExtra - cfg.sizeDp * 0.96f)
        }

        fun step(dt: Float, now: Long) {
            val minX = safeLeftDp + margin()
            val maxX = max(minX + 10f, screenWDp - safeRightDp - margin())
            val minY = minSafeTopY()
            val maxY = groundShelf.top

            // Strictly clamp chibi above active keyboard even during walk/drop/hop
            if (cfg.keyboardLift && (a11yImeTopYDp > 0f || imeHeightDp > 40f) && petY > maxY) {
                petY = maxY
                if (state == DROP) {
                    vy = 0f
                    idle(now, 1500L)
                }
                syncTouchPosition()
            }

            when (state) {
                HELD -> {
                    petX = petX.coerceIn(minX, maxX)
                    petY = petY.coerceIn(minY, maxY)
                }
                DROP -> {
                    petX += vx * dt
                    vx *= max(0f, 1f - 2.2f * dt)
                    if (petX < minX) {
                        petX = minX
                        vx = abs(vx) * 0.65f
                    } else if (petX > maxX) {
                        petX = maxX
                        vx = -abs(vx) * 0.65f
                    }
                    vy += 2400f * dt
                    petY = (petY + vy * dt).coerceAtLeast(minY)
                    currentShelf = landing(petX, petY - 4f)
                    if (petY >= currentShelf.top) {
                        petY = currentShelf.top
                        petX = petX.coerceIn(
                            max(minX, currentShelf.l + margin()),
                            max(minX, min(maxX, currentShelf.r - margin())),
                        )
                        idle(now, 1800L)
                        if (stageAttached) fxOverlay.emote(ChibiFxView.EMOTE_SWEAT) { anchor() }
                        audio.playLand(cfg.soundMode)
                    }
                    syncTouchPosition()
                }
                WALK -> {
                    val dx = targetX - petX
                    if (abs(dx) < 2f) {
                        idle(now)
                    } else {
                        val sL = max(minX, currentShelf.l + margin() * 0.5f)
                        val sR = min(maxX, currentShelf.r - margin() * 0.5f)
                        petX = (petX + sign(dx) * min(abs(dx), cfg.sizeDp * 0.48f * dt)).coerceIn(sL, max(sL, sR))
                        face = sign(dx) * HALF_PI
                        syncTouchPosition()
                    }
                }
                HOP -> {
                    val k = min(1f, (now - start) / hopDur)
                    petX = (hx0 + (targetX - hx0) * k).coerceIn(minX, maxX)
                    petY = (hy0 + (currentShelf.top - hy0) * k - hopArc * 4f * k * (1f - k)).coerceIn(minY, maxY)
                    syncTouchPosition()
                    if (k >= 1f) {
                        petY = currentShelf.top.coerceIn(minY, maxY)
                        idle(now, 1600L + (Math.random() * 2600).toLong())
                        audio.playLand(cfg.soundMode)
                        syncTouchPosition()
                    }
                }
                SIT -> {
                    if (now > start + sitFor) {
                        idle(now)
                        syncTouchPosition()
                        if (stageAttached && Math.random() < 0.5) fxOverlay.emote(ChibiFxView.EMOTE_NOTE) { anchor() }
                    }
                }
                TAP -> if (now > start + min(model.duration(clip) * 1000f, 3200f)) idle(now)
                REACT, ACT -> if (now > start + min(model.duration(clip) * 1000f, 4800f)) idle(now)
                IDLE -> if (now > until && !patOn && patAmt < 0.05f) {
                    val r = Math.random()
                    if (cfg.sit && !currentShelf.ground && r < 0.24) {
                        state = SIT
                        start = now
                        sitFor = 4500L + (Math.random() * 6500).toLong()
                        face = 0f
                        play(model.sit.takeIf { it >= 0 } ?: model.idle, true)
                        syncTouchPosition()
                    } else if (cfg.walk && shelves.size > 1 && r < 0.56) {
                        val nextShelf = shelves.filter { it != currentShelf }.randomOrNull() ?: currentShelf
                        val sL = max(minX, nextShelf.l + margin() * 0.5f)
                        val sR = max(sL + 4f, min(maxX, nextShelf.r - margin() * 0.5f))
                        targetX = sL + Math.random().toFloat() * (sR - sL)
                        state = HOP
                        start = now
                        hx0 = petX
                        hy0 = petY
                        currentShelf = nextShelf
                        hopArc = max(0f, hy0 - nextShelf.top) + max(34f, cfg.sizeDp * 0.36f)
                        hopDur = (460f + hypot(targetX - petX, (nextShelf.top - petY) * 1.2f) * 1.05f).coerceAtMost(1100f)
                        face = if (abs(targetX - petX) < 1f) 0f else sign(targetX - petX) * HALF_PI
                        audio.playHop(cfg.soundMode)
                        play(if (model.hop >= 0) model.hop else model.walk, model.hop < 0)
                    } else if (cfg.walk && r < 0.78) {
                        val sL = max(minX, currentShelf.l + margin() * 0.5f)
                        val sR = max(sL + 4f, min(maxX, currentShelf.r - margin() * 0.5f))
                        targetX = sL + Math.random().toFloat() * (sR - sL)
                        state = WALK
                        play(model.walk, true)
                    } else if (cfg.acts && model.acts.isNotEmpty() && r < 0.90) {
                        state = ACT
                        start = now
                        face = 0f
                        play(model.acts.random(), false)
                    } else {
                        until = now + 3200L
                    }
                }
            }

            val want = if (state == WALK || state == HOP) face else 0f
            var d = want - turn
            d = atan2(sin(d), cos(d))
            turn += d * min(1f, dt * 8f)

            val len = model.duration(clip).coerceAtLeast(0.05f)
            clipT += dt
            val t = if (once) min(clipT, len) else clipT % len
            if (fade < 1f) {
                fade = min(1f, fade + dt / 0.18f)
                prevT += dt
            }
            val prevLen = model.duration(prevClip).coerceAtLeast(0.05f)
            val pt = if (prevOnce) min(prevT, prevLen) else prevT % prevLen

            patAmt += ((if (patOn) 1f else 0f) - patAmt) * min(1f, dt * (if (patOn) 8f else 4f))
            patOffNow += (patOff - patOffNow) * min(1f, dt * 10f)
            bob = max(0f, bob - dt * 3f)

            val walkBob = if (state == WALK && model.walk == model.idle) abs(sin(clipT * 8f)) * 0.04f else 0f
            val roll = -patOffNow * 0.32f * patAmt
            val pitch = (0.16f + bob * 0.10f) * patAmt
            val sq = bob * 0.05f * patAmt + walkBob
            val sitDrop = if (state == SIT) cfg.sizeDp * (cfg.sitDepthPct / 100f) else 0f

            // Translate & animate directly in the single shared Filament scene (no SurfaceFlinger relayout!)
            model.pose(
                clip = clip,
                t = t,
                prev = prevClip.takeIf { fade < 1f } ?: -1,
                prevT = pt,
                fade = fade,
                pitch = pitch,
                roll = roll,
                px = petX,
                py = -(petY + sitDrop),
                pz = petY,
                tilt = 0.26f,
                turn = turn,
                sizeDp = cfg.sizeDp.toFloat(),
                squash = sq,
            )
        }

        private fun handleTouch(ev: MotionEvent): Boolean {
            if (cfg.touchLocked) return false
            val x = ev.x / density
            val y = ev.y / density
            val tHDp = touchH / density
            val now = SystemClock.uptimeMillis()
            if (lastStatTickMs == 0L) {
                lastStatTickMs = now
            } else if (now - lastStatTickMs >= 30_000L) {
                val deltaSec = (now - lastStatTickMs) / 1000L
                lastStatTickMs = now
                ChibiPrefs.addCompanionSeconds(this@ChibiOverlayService, deltaSec)
            }
            val slop = ViewConfiguration.get(this@ChibiOverlayService).scaledTouchSlop / density

            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    lastRawX = ev.rawX
                    lastRawY = ev.rawY
                    lastMoveT = now
                    velX = 0f
                    velY = 0f
                    downX = x
                    downY = y
                    startPetX = petX
                    startPetY = petY
                    downTime = now
                    patting = false
                    held = false
                    onHead = cfg.pat && y < tHDp * 0.48f
                    main.postDelayed(holdRun, 290)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dtSec = ((now - lastMoveT).coerceAtLeast(1L)) / 1000f
                    val ivx = (((ev.rawX - lastRawX) / density) / dtSec).coerceIn(-900f, 900f)
                    val ivy = (((ev.rawY - lastRawY) / density) / dtSec).coerceIn(-900f, 900f)
                    velX = velX * 0.55f + ivx * 0.45f
                    velY = velY * 0.55f + ivy * 0.45f
                    lastRawX = ev.rawX
                    lastRawY = ev.rawY
                    lastMoveT = now

                    val moved = hypot(x - downX, y - downY)
                    if (patting) {
                        stroke(ev.rawX / density)
                        if (stageAttached) fxOverlay.hand(ev.rawX / density, ev.rawY / density)
                        return true
                    }
                    if (held) {
                        val minX = safeLeftDp + margin()
                        val maxX = max(minX + 10f, screenWDp - safeRightDp - margin())
                        petX = (startPetX + (ev.rawX - downRawX) / density).coerceIn(minX, maxX)
                        petY = (startPetY + (ev.rawY - downRawY) / density).coerceIn(minSafeTopY(), groundShelf.top)
                        syncTouchPosition()
                        return true
                    }
                    if (onHead && moved > 4f) {
                        main.removeCallbacks(holdRun)
                        patting = true
                        stroke(ev.rawX / density)
                        if (stageAttached) fxOverlay.hand(ev.rawX / density, ev.rawY / density)
                        return true
                    }
                    if (moved > max(12f, slop)) {
                        main.removeCallbacks(holdRun)
                        held = true
                        state = HELD
                        face = 0f
                        play(if (model.pick >= 0) model.pick else model.idle, true)
                        audio.playPick(cfg.soundMode)
                        val minX = safeLeftDp + margin()
                        val maxX = max(minX + 10f, screenWDp - safeRightDp - margin())
                        petX = (startPetX + (ev.rawX - downRawX) / density).coerceIn(minX, maxX)
                        petY = (startPetY + (ev.rawY - downRawY) / density).coerceIn(minSafeTopY(), groundShelf.top)
                        syncTouchPosition()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(holdRun)
                    if (patting) {
                        patting = false
                        patOn = false
                        patOff = 0f
                        if (stageAttached) fxOverlay.hand(-1f, -1f)
                        if (strokes >= 3) {
                            if (stageAttached) {
                                fxOverlay.emote(ChibiFxView.EMOTE_NOTE) { anchor() }
                                if (cfg.speech) fxOverlay.speak(ChibiStrings.appreciationLine(cfg), force = true) { anchor() }
                            }
                            audio.playRandomVoice(cfg.soundMode)
                        }
                        return true
                    }
                    if (held) {
                        held = false
                        val minX = safeLeftDp + margin()
                        val maxX = max(minX + 10f, screenWDp - safeRightDp - margin())
                        petX = petX.coerceIn(minX, maxX)
                        state = DROP
                        vx = velX.coerceIn(-650f, 650f)
                        vy = velY.coerceIn(-650f, 250f)
                        play(model.idle, true)
                        return true
                    }
                    if (ev.actionMasked == MotionEvent.ACTION_UP &&
                        now - downTime < 340 &&
                        hypot(x - downX, y - downY) < 14f
                    ) {
                        if (now - lastTapAt < 420) {
                            lastTapAt = 0L
                            dance()
                            audio.playRandomVoice(cfg.soundMode)
                            ChibiPrefs.incrementInteractions(this@ChibiOverlayService)
                        } else {
                            lastTapAt = now
                            state = TAP
                            start = now
                            face = 0f
                            val clipToPlay = if (model.tap >= 0) model.tap else if (model.react >= 0) model.react else model.idle
                            play(clipToPlay, false)
                            if (stageAttached) {
                                fxOverlay.emote(ChibiFxView.EMOTE_HEART) { anchor() }
                                if (cfg.speech) fxOverlay.speak(ChibiStrings.tapLine(cfg)) { anchor() }
                            }
                            audio.playRandomVoice(cfg.soundMode)
                            ChibiPrefs.incrementInteractions(this@ChibiOverlayService)
                        }
                        wake()
                    }
                    return true
                }
            }
            return false
        }

        private fun stroke(rawXDp: Float) {
            val now = SystemClock.uptimeMillis()
            if (lastStatTickMs == 0L) {
                lastStatTickMs = now
            } else if (now - lastStatTickMs >= 30_000L) {
                val deltaSec = (now - lastStatTickMs) / 1000L
                lastStatTickMs = now
                ChibiPrefs.addCompanionSeconds(this@ChibiOverlayService, deltaSec)
            }
            if (!patOn) {
                patOn = true
                strokes = 0
                dir = 0f
                lastPatX = rawXDp
                face = 0f
            }
            patOff = ((rawXDp - petX) / (cfg.sizeDp * 0.28f)).coerceIn(-1f, 1f)
            val d = sign(rawXDp - lastPatX)
            if (d != 0f && d != dir && abs(rawXDp - lastPatX) > 2f) {
                dir = d
                strokes++
                bob = 1f
            }
            lastPatX = rawXDp
            if (strokes >= 2 && now - heartAt > 1000L) {
                heartAt = now
                if (stageAttached) fxOverlay.emote(ChibiFxView.EMOTE_HEART) { anchor() }
            }
            wake()
        }

        fun destroy() {
            main.removeCallbacks(holdRun)
            try {
                if (touchTarget.isAttachedToWindow) wm.removeView(touchTarget)
            } catch (_: Exception) {
            }
            sg.unloadModel(model)
        }
    }

    companion object {
        private const val TAG = "ChibiOverlayService"
        private const val CHANNEL_ID = "blueos_chibi_overlay"
        private const val NOTIF_ID = 1090
        private const val ACTION_STOP = "com.rizqing.blueoschibi.STOP_OVERLAY"
        private const val ACTION_PAT = "com.rizqing.blueoschibi.PAT_OVERLAY"
        private const val ACTION_TOGGLE_LOCK = "com.rizqing.blueoschibi.LOCK_OVERLAY"
        private const val ACTION_APP_FOREGROUND = "com.rizqing.blueoschibi.APP_FOREGROUND"
        private const val ACTION_APP_BACKGROUND = "com.rizqing.blueoschibi.APP_BACKGROUND"
        const val ACTION_IME_UPDATE = "com.rizqing.blueoschibi.IME_UPDATE"
        const val ACTION_SOCIAL_APP = "com.rizqing.blueoschibi.SOCIAL_APP"

        private const val IDLE = 0
        private const val WALK = 1
        private const val HOP = 2
        private const val SIT = 3
        private const val REACT = 4
        private const val ACT = 5
        private const val TAP = 6
        private const val HELD = 7
        private const val DROP = 8
        private val BUSY_STATES = setOf(WALK, HOP, DROP, TAP, REACT, ACT)
        private val HALF_PI = (Math.PI / 2).toFloat()

        private val IDLE_LINES = listOf(
            "Patrol mode active, Sensei~",
            "Double-tap me for a little dance!",
            "Try tossing me across your screen!",
            "Climbing your home screen apps~",
        )

        private val TAP_LINES = listOf(
            "Sensei, I'm right here!",
            "Hehe~ what's up?",
            "Standing by for orders~",
        )

        private val DANCE_LINES = listOf(
            "Ta-da~! Happy dance!",
            "Yay~ look at me go!",
        )

        init {
            Filament.init()
            Gltfio.init()
        }

        fun start(context: Context) {
            val intent = Intent(context, ChibiOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ChibiOverlayService::class.java))
        }

        fun setInAppForeground(context: Context, inForeground: Boolean) {
            val intent = Intent(context, ChibiOverlayService::class.java).apply {
                action = if (inForeground) ACTION_APP_FOREGROUND else ACTION_APP_BACKGROUND
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
