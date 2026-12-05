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
import android.graphics.SurfaceTexture
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.Viewport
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
import com.rizqing.blueoschibi.data.AppLogger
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
    private lateinit var textureView: TextureView
    private var textureSurface: Surface? = null
    private lateinit var fxOverlay: ChibiFxView
    private var stageAttached = false
    private var imeProbe: View? = null
    private var currentKeyboardHeightPx = 0
    private var lastLoggedInsetProbePx = -1
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var imeBridgeJob: Job? = null

    private val main = Handler(Looper.getMainLooper())
    private val renderThread = HandlerThread("FilamentOverlayThread", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val renderHandler = Handler(renderThread.looper)
    @Volatile
    private var renderChoreographer: Choreographer? = null
    @Volatile
    private var boostUntilMs = 0L
    private var lastBoundsCheckMs = 0L
    private var slowVulkanFrames = 0
    private val io = Executors.newSingleThreadExecutor()
    private var density = 3f
    private var screenWPx = 1080
    private var screenHPx = 2400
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
    private var lastFrameNanos = 0L
    private var lastDrawNanos = 0L
    private var nextAutoTalk = 0L
    private var lastStatTickMs = 0L

    // System state listeners & flags
    private var silentModeActive = false
    private var musicPlayingActive = false
    private var lastNightMask = -1
    private var batteryFullNotified = false
    private var batteryTargetNotified = false
    private var netInitialized = false
    private var torchInitialized = false

    private var lastRecReactAt = 0L
    private var lastShakeAt = 0L
    private var lastAlarmAt = 0L

    private var audioMgr: AudioManager? = null
    private var powerMgr: PowerManager? = null
    private var playbackCb: AudioManager.AudioPlaybackCallback? = null
    private var recordingCb: AudioManager.AudioRecordingCallback? = null
    private var displayMgr: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var sensorMgr: SensorManager? = null
    private var shakeListener: SensorEventListener? = null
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
                    unregisterShakeSensor()
                    return
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    screenOffPaused = false
                    main.removeCallbacks(musicPollRun)
                    main.postDelayed(musicPollRun, 1500L)
                    registerShakeSensor()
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
                    batteryTargetNotified = false
                    triggerSystemReaction("charge_on", ChibiFxView.EMOTE_SPARK, hop = true)
                }
                Intent.ACTION_POWER_DISCONNECTED -> if (cfg.reactBattery) {
                    batteryFullNotified = false
                    batteryTargetNotified = false
                    triggerSystemReaction("charge_off", ChibiFxView.EMOTE_BATTERY, hop = true)
                }
                Intent.ACTION_BATTERY_LOW -> if (cfg.reactBattery) {
                    triggerSystemReaction("battery_low", ChibiFxView.EMOTE_SWEAT)
                }
                Intent.ACTION_BATTERY_CHANGED -> if (cfg.reactBattery) {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val pct = (level * 100) / scale
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    if (plugged && cfg.customBatteryAlertEnabled && pct in cfg.customBatteryAlertPct..99 && !batteryTargetNotified) {
                        batteryTargetNotified = true
                        triggerSystemReaction("battery_target", ChibiFxView.EMOTE_SPARK, hop = true)
                    } else if (pct < cfg.customBatteryAlertPct - 2) {
                        batteryTargetNotified = false
                    }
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
                val prevBackend = cfg.graphicsBackend
                val prevTouchLocked = cfg.touchLocked
                cfg = ChibiPrefs.load(this)
                if (prevTouchLocked != cfg.touchLocked) {
                    AppLogger.i("TOUCH", "Lock Touch-Through toggled -> ${cfg.touchLocked}")
                }
                val appliedAlpha = currentOverlayAlpha()
                if (stageAttached && stageLp.alpha != appliedAlpha) {
                    stageRoot.alpha = 1.0f
                    textureView.alpha = 1.0f
                    stageLp.alpha = appliedAlpha
                    try {
                        wm.updateViewLayout(stageRoot, stageLp)
                    } catch (_: Exception) {
                    }
                    AppLogger.i("TOUCH", "Updated overlay alpha -> $appliedAlpha (cap=${cfg.touchSafeOpacityCap})")
                }
                rebuildShelves()
                updateNotification()
                renderHandler.post {
                    if (destroyed) return@post
                    if (prevBackend != cfg.graphicsBackend) {
                        loadedSig = ""
                        clearPets()
                        gl?.destroy()
                        gl = null
                    } else {
                        gl?.applyQuality()
                    }
                    for (i in 0 until pets.size) {
                        pets[i].applyConfig()
                    }
                    reloadModels()
                }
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
                    val next = status >= PowerManager.THERMAL_STATUS_MODERATE
                    if (next != thermalThrottled) {
                        thermalThrottled = next
                        AppLogger.i("FILAMENT", "Thermal status=$status, throttled=$next")
                    }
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
        renderHandler.post {
            renderChoreographer = Choreographer.getInstance()
        }
        imeBridgeJob = serviceScope.launch {
            ImeStateBridge.keyboardHeightPx.collect { kbPx ->
                onKeyboardHeightUpdated(kbPx)
            }
        }
        rebuildShelves()
        ChibiPrefs.registerListener(this, prefListener)
        applyForegroundVisibility()
        reloadModels()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val newW = resources.displayMetrics.widthPixels
        val newH = resources.displayMetrics.heightPixels
        if (newW != screenWPx || newH != screenHPx) {
            screenWPx = newW
            screenHPx = newH
            density = resources.displayMetrics.density
            rebuildShelves()
            if (stageAttached) {
                try {
                    wm.updateViewLayout(stageRoot, stageLp)
                } catch (_: Exception) {
                }
            }
            renderHandler.post {
                for (i in 0 until pets.size) pets[i].applyConfig()
            }
        }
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
                boostFps()
                renderHandler.post {
                    for (i in 0 until pets.size) pets[i].patBurst()
                    wake()
                }
                audio.playPick(cfg.soundMode)
            }
            ACTION_TOGGLE_LOCK -> {
                val updated = ChibiPrefs.update(this) { it.copy(touchLocked = !it.touchLocked) }
                cfg = updated
                AppLogger.i("TOUCH", "Notification toggle Lock Touch-Through -> ${updated.touchLocked}")
                renderHandler.post {
                    for (i in 0 until pets.size) pets[i].applyConfig()
                }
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
            ACTION_SOCIAL_APP -> {
                val appName = intent.getStringExtra("app_name") ?: return START_STICKY
                if (cfg.reactionsMaster && cfg.reactSocialMedia && !inAppForeground && !silentModeActive && stageAttached && pets.isNotEmpty()) {
                    val p = pets[0]
                    fxOverlay.emote(ChibiFxView.EMOTE_WOW, owner = p) { p.publicAnchor() }
                    if (cfg.speech) {
                        fxOverlay.speak(ChibiStrings.socialMediaLine(appName, cfg), force = true, owner = p) { p.publicAnchor() }
                    }
                    wake()
                }
            }
            ACTION_LIVE_ACTIVITY -> {
                val kind = intent.getStringExtra("kind") ?: return START_STICKY
                if (cfg.reactionsMaster && !inAppForeground && !silentModeActive && stageAttached && pets.isNotEmpty()) {
                    val emote = when (kind) {
                        "stopwatch_run", "alarm_ring" -> ChibiFxView.EMOTE_ALARM
                        "rec_audio" -> ChibiFxView.EMOTE_MIC
                        "rec_screen" -> ChibiFxView.EMOTE_REC
                        "torch_on" -> ChibiFxView.EMOTE_WOW
                        "music_on" -> ChibiFxView.EMOTE_NOTE
                        else -> ChibiFxView.EMOTE_HEART
                    }
                    val hop = kind == "alarm_ring" || kind == "torch_on"
                    val dance = kind == "rec_screen" || kind == "music_on"
                    triggerSystemReaction(kind, emote, hop = hop, dance = dance)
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
        unregisterSystemReactions()
        try {
            ChibiPrefs.unregisterListener(this, prefListener)
        } catch (_: Exception) {
        }
        val destroyLatch = CountDownLatch(1)
        renderHandler.post {
            try {
                renderChoreographer?.removeFrameCallback(frame)
                clearPets()
                gl?.destroy()
                gl = null
            } finally {
                destroyLatch.countDown()
            }
        }
        try {
            destroyLatch.await(500, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
        renderThread.quitSafely()
        detachStageOverlay()
        textureSurface?.release()
        textureSurface = null
        detachImeProbe()
        if (::audio.isInitialized) audio.release()
        io.shutdownNow()
        super.onDestroy()
    }

    private fun currentOverlayAlpha(): Float {
        val userOpacity = (cfg.characterOpacityPct / 100f).coerceIn(0.1f, 1.0f)
        val safeAlpha = maxTouchSafeAlpha()
        lastMaxTouchSafeAlpha = safeAlpha
        val applied = if (cfg.touchSafeOpacityCap) minOf(userOpacity, safeAlpha) else userOpacity
        lastAppliedOverlayAlpha = applied
        return applied
    }

    private fun maxTouchSafeAlpha(): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 1.0f
        val im = getSystemService(android.hardware.input.InputManager::class.java)
        val raw = im?.maximumObscuringOpacityForTouch ?: 0.8f
        return (raw - 0.01f).coerceIn(0.75f, 0.79f)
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
            renderHandler.post { renderChoreographer?.removeFrameCallback(frame) }
        } else {
            wake()
        }
    }

    private fun attachStageOverlay() {
        textureView = TextureView(this).apply {
            isOpaque = false
            alpha = 1.0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    val surf = Surface(st)
                    textureSurface = surf
                    renderHandler.post {
                        gl?.onSurfaceChanged(surf, width, height)
                        wake()
                    }
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                    val surf = textureSurface ?: Surface(st).also { textureSurface = it }
                    renderHandler.post {
                        gl?.onSurfaceChanged(surf, width, height)
                        wake()
                    }
                }

                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    val latch = CountDownLatch(1)
                    renderHandler.post {
                        try {
                            gl?.onSurfaceDestroyed()
                        } finally {
                            latch.countDown()
                        }
                    }
                    try {
                        latch.await(500, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                    }
                    textureSurface?.release()
                    textureSurface = null
                    return true
                }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
            }
        }
        fxOverlay = ChibiFxView(this)
        stageRoot = FrameLayout(this).apply {
            alpha = 1.0f
            addView(
                textureView,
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
        val appliedAlpha = currentOverlayAlpha()
        stageLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            0,
            0,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = appliedAlpha
        }
        try {
            wm.addView(stageRoot, stageLp)
            stageAttached = true
            stageRoot.alpha = 1.0f
            textureView.alpha = 1.0f
            fxOverlay.setOriginOffsetDp(0f, 0f)
            AppLogger.i(
                "TOUCH",
                "Static fullscreen TextureView attached: MATCH_PARENTxMATCH_PARENT alpha=$appliedAlpha (cap=${cfg.touchSafeOpacityCap}) flags=0x${Integer.toHexString(stageLp.flags)}",
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed attaching static TextureView overlay", e)
            AppLogger.w("OVERLAY", "Failed attaching static TextureView overlay", e)
        }
    }

    private fun detachStageOverlay() {
        if (stageAttached) {
            try {
                wm.removeViewImmediate(stageRoot)
            } catch (_: Exception) {
                try {
                    wm.removeView(stageRoot)
                } catch (_: Exception) {
                }
            }
            stageAttached = false
        }
    }

    private fun attachImeProbe() {
        if (imeProbe != null) return
        val probe = View(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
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
            alpha = 0f
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        val thresholdPx = (120f * density).toInt()
        probe.fitsSystemWindows = true
        ViewCompat.setOnApplyWindowInsetsListener(probe) { v, insets ->
            val curScreenH = resources.displayMetrics.heightPixels
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val layoutDiff = if (v.height in 1 until curScreenH) (curScreenH - v.height) else 0
            val detected = maxOf(
                if (imeBottom > thresholdPx) imeBottom else 0,
                if (layoutDiff > thresholdPx) layoutDiff else 0,
            )
            if (detected != lastLoggedInsetProbePx) {
                lastLoggedInsetProbePx = detected
                AppLogger.i("IME", "InsetProbe detected imeHeight=$detected (insets=$imeBottom, layoutDiff=$layoutDiff)")
            }
            ImeStateBridge.updateInsetProbeHeight(detected)
            insets
        }
        probe.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val curScreenH = resources.displayMetrics.heightPixels
            val rootInsets = ViewCompat.getRootWindowInsets(v)
            val imeBottom = rootInsets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            val layoutDiff = if (v.height in 1 until curScreenH) (curScreenH - v.height) else 0
            val detected = maxOf(
                if (imeBottom > thresholdPx) imeBottom else 0,
                if (layoutDiff > thresholdPx) layoutDiff else 0,
            )
            if (detected != lastLoggedInsetProbePx) {
                lastLoggedInsetProbePx = detected
                AppLogger.i("IME", "InsetProbe detected imeHeight=$detected (layoutChange h=${v.height}, screenH=$curScreenH)")
            }
            ImeStateBridge.updateInsetProbeHeight(detected)
        }

        try {
            wm.addView(probe, lp)
            imeProbe = probe
            ViewCompat.requestApplyInsets(probe)
            AppLogger.i("IME", "Attached FLAG_ALT_FOCUSABLE_IM inset probe")
        } catch (e: Exception) {
            AppLogger.w("IME", "Failed attaching IME inset probe", e)
        }
    }

    private fun detachImeProbe() {
        val probe = imeProbe ?: return
        imeProbe = null
        try {
            wm.removeView(probe)
        } catch (_: Exception) {
        }
    }

    private fun boostFps() {
        boostUntilMs = SystemClock.uptimeMillis() + 2500L
    }

    private fun onKeyboardHeightUpdated(newKbPx: Int) {
        val oldKbPx = currentKeyboardHeightPx
        if (oldKbPx == newKbPx) return
        currentKeyboardHeightPx = newKbPx
        rebuildShelves()
        val floorYPx = (groundShelf.top * density).toInt()
        AppLogger.i("IME", "Floor updated: kb=$newKbPx, floorY=$floorYPx, source=${ImeStateBridge.lastSource}")
        boostFps()
        renderHandler.post {
            for (i in 0 until pets.size) {
                pets[i].onKeyboardChanged(oldKbPx, newKbPx)
            }
            wake()
        }
    }

    private fun minSafeTopY(): Float {
        // Status bar + chibi height + speech bubble clearance (stageYPx is 0 so keyboard lifts never clamp down)
        return safeTopDp + cfg.sizeDp + 28f
    }

    private fun rebuildShelves() {
        val screenWDp = screenWPx / density
        val screenHDp = screenHPx / density
        val leftEdge = safeLeftDp + 16f
        val rightEdge = max(leftEdge + 80f, screenWDp - safeRightDp - 16f)
        val userBottomSafeMarginPx = max((safeBottomDp + 24f) * density, cfg.bottomSafeMarginDp * density)
        val kbPx = if (cfg.keyboardLift) currentKeyboardHeightPx.toFloat() else 0f
        val effectiveBottomMarginPx = maxOf(userBottomSafeMarginPx, kbPx)
        val dynamicFloorY = (screenHPx - effectiveBottomMarginPx).coerceAtLeast(minSafeTopY() * density)
        val activeFloor = dynamicFloorY / density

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
        renderChoreographer?.removeFrameCallback(frame)
        for (i in 0 until pets.size) {
            pets[i].destroy()
        }
        pets.clear()
        if (::fxOverlay.isInitialized) main.post { fxOverlay.clearAll() }
    }

    private fun reloadModels() {
        if (destroyed) return
        val entries = ChibiPrefs.listModels(this)
            .filter { it.enabled }
            .take(ChibiPrefs.MAX_ACTIVE_CHIBIS)
        val sig = entries.joinToString("|") { "${it.id}:${it.sizeBytes}:${it.file?.lastModified() ?: 0L}" } +
            "|cel=${cfg.unlitCel}|gfx=${cfg.graphicsBackend}"
        if (sig == loadedSig) return
        loadedSig = sig
        renderHandler.post {
            if (destroyed) return@post
            clearPets()
            if (entries.isEmpty()) {
                gl?.destroy()
                gl = null
                return@post
            }
        }
        if (entries.isEmpty()) return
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
                renderHandler.post {
                    if (destroyed || sig != loadedSig) return@post
                    val sharedGl = gl ?: SharedSceneGl().also { gl = it }
                    val model = sharedGl.loadModel(buf, entry.displayName) ?: return@post
                    AppLogger.i("GLB", "Loaded ${entry.displayName}: scale=${"%.2f".format(model.normalizedScale(cfg.sizeDp.toFloat()))}")
                    val pet = OverlayPet(sharedGl, model, idx, total)
                    pet.setTouchVisible(!inAppForeground)
                    pets += pet
                    boostFps()
                    wake()
                }
            }
        }
    }

    private fun lowPowerEffective(): Boolean = cfg.lowPowerMode

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            val ch = renderChoreographer
            if (!running || destroyed || inAppForeground || screenOffPaused || pets.isEmpty() || ch == null) {
                running = false
                return
            }
            ch.postFrameCallback(this)

            var anyBusy = false
            for (i in 0 until pets.size) {
                if (pets[i].isBusy()) {
                    anyBusy = true
                    break
                }
            }
            val now = SystemClock.uptimeMillis()
            val boosting = now < boostUntilMs
            val lowPower = lowPowerEffective()
            val capFps = when {
                thermalThrottled -> 10
                lowPower -> if (boosting || anyBusy) 24 else 12
                boosting || anyBusy -> 60
                else -> cfg.idleFps.coerceIn(15, 60)
            }.coerceAtLeast(10)
            val minIntervalNanos = when {
                capFps >= 60 -> 0L // Draw at native vsync (no artificial 45fps judder on 90Hz/120Hz)
                else -> (1_000_000_000L / capFps) - 2_500_000L
            }
            if (minIntervalNanos > 0L && lastDrawNanos != 0L && nanos - lastDrawNanos < minIntervalNanos) return

            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((nanos - lastFrameNanos).coerceIn(1_000_000L, 200_000_000L)) / 1_000_000_000f
            }
            lastFrameNanos = nanos
            if (lastStatTickMs == 0L) {
                lastStatTickMs = now
            } else if (now - lastStatTickMs >= 30_000L) {
                val deltaSec = (now - lastStatTickMs) / 1000L
                lastStatTickMs = now
                ChibiPrefs.addCompanionSeconds(this@ChibiOverlayService, deltaSec)
            }

            val t0 = SystemClock.elapsedRealtime()
            for (i in 0 until pets.size) {
                pets[i].step(dt, now)
            }
            val drew = gl?.draw(nanos) == true
            if (drew) lastDrawNanos = nanos
            val renderMs = SystemClock.elapsedRealtime() - t0
            if (activeGraphicsBackend == "VULKAN" && renderMs > 120L) {
                slowVulkanFrames++
                if (slowVulkanFrames >= 5) {
                    slowVulkanFrames = 0
                    AppLogger.w("FILAMENT", "Vulkan frame stall detected (${renderMs}ms/frame); falling back to OpenGL ES")
                    cfg = cfg.copy(graphicsBackend = 2)
                    loadedSig = ""
                    clearPets()
                    gl?.destroy()
                    gl = null
                    reloadModels()
                    return
                }
            } else {
                slowVulkanFrames = 0
            }

            if (stageAttached && fxOverlay.hasActiveFx()) {
                main.post {
                    if (!destroyed && stageAttached) {
                        fxOverlay.step(now)
                    }
                }
            }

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

    private fun wake() {
        renderHandler.post {
            val ch = renderChoreographer ?: Choreographer.getInstance().also { renderChoreographer = it }
            if (running || destroyed || inAppForeground || screenOffPaused || pets.isEmpty()) return@post
            running = true
            lastFrameNanos = 0L
            lastDrawNanos = 0L
            ch.removeFrameCallback(frame)
            ch.postFrameCallback(frame)
        }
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
        AppLogger.i("REACTION", "Triggered reaction=$kind hop=$hop dance=$dance")
        boostFps()
        renderHandler.post {
            if (destroyed || inAppForeground || pets.isEmpty()) return@post
            for (i in 0 until pets.size) {
                val p = pets[i]
                when {
                    dance -> p.danceQuiet()
                    hop -> p.hopInPlace()
                }
                if (stageAttached) {
                    main.post {
                        fxOverlay.emote(emote, owner = p) { p.publicAnchor() }
                        if (i == 0 && cfg.speech) {
                            fxOverlay.speak(ChibiStrings.reactionLine(kind, cfg), force = true, owner = p) { p.publicAnchor() }
                        }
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
                        if (destroyed || !cfg.reactionsMaster) return
                        val now = SystemClock.uptimeMillis()
                        if (cfg.reactTimer && configs?.any {
                                it.audioAttributes.usage == AudioAttributes.USAGE_ALARM
                            } == true && now - lastAlarmAt >= 12_000L
                        ) {
                            lastAlarmAt = now
                            triggerSystemReaction("alarm_ring", ChibiFxView.EMOTE_ALARM, hop = true)
                        }
                        if (!cfg.reactMusic) return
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

                val rcb = object : AudioManager.AudioRecordingCallback() {
                    override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                        if (destroyed || !cfg.reactionsMaster || !cfg.reactRecording) return
                        val now = SystemClock.uptimeMillis()
                        if (!configs.isNullOrEmpty() && now - lastRecReactAt >= 10_000L) {
                            lastRecReactAt = now
                            triggerSystemReaction("rec_audio", ChibiFxView.EMOTE_MIC)
                        }
                    }
                }
                recordingCb = rcb
                am.registerAudioRecordingCallback(rcb, main)
            }
            main.postDelayed(musicPollRun, 1500L)
        } catch (_: Exception) {
        }

        try {
            val dm = getSystemService(DISPLAY_SERVICE) as? DisplayManager
            displayMgr = dm
            if (dm != null) {
                val dl = object : DisplayManager.DisplayListener {
                    override fun onDisplayAdded(displayId: Int) {
                        if (destroyed || !cfg.reactionsMaster || !cfg.reactRecording) return
                        val now = SystemClock.uptimeMillis()
                        if (now - lastRecReactAt >= 10_000L) {
                            lastRecReactAt = now
                            triggerSystemReaction("rec_screen", ChibiFxView.EMOTE_REC, dance = true)
                        }
                    }

                    override fun onDisplayRemoved(displayId: Int) {}
                    override fun onDisplayChanged(displayId: Int) {}
                }
                displayListener = dl
                dm.registerDisplayListener(dl, main)
            }
        } catch (_: Exception) {
        }

        registerShakeSensor()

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
        recordingCb?.let { cb ->
            try {
                audioMgr?.unregisterAudioRecordingCallback(cb)
            } catch (_: Exception) {
            }
        }
        recordingCb = null
        displayListener?.let { dl ->
            try {
                displayMgr?.unregisterDisplayListener(dl)
            } catch (_: Exception) {
            }
        }
        displayListener = null
        unregisterShakeSensor()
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

    private fun registerShakeSensor() {
        if (shakeListener != null || screenOffPaused || !cfg.gyroShakeEnabled) return
        val sm = (sensorMgr ?: getSystemService(SENSOR_SERVICE) as? SensorManager)?.also { sensorMgr = it } ?: return
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (destroyed || screenOffPaused || !cfg.reactionsMaster || !cfg.gyroShakeEnabled) return
                val v = event?.values ?: return
                val gx = v[0] / SensorManager.GRAVITY_EARTH
                val gy = v[1] / SensorManager.GRAVITY_EARTH
                val gz = v[2] / SensorManager.GRAVITY_EARTH
                val gForce = kotlin.math.sqrt(gx * gx + gy * gy + gz * gz)
                if (gForce > 2.45f) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastShakeAt >= 3500L) {
                        lastShakeAt = now
                        triggerSystemReaction("shake", ChibiFxView.EMOTE_DIZZY, hop = true)
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        shakeListener = listener
        sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
    }

    private fun unregisterShakeSensor() {
        val listener = shakeListener ?: return
        shakeListener = null
        try {
            sensorMgr?.unregisterListener(listener)
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ Single Shared Filament Engine & Scene

    private fun createEngineWithFallback(): Engine {
        val vkSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        val wantVulkan = cfg.graphicsBackend == 1 && vkSupported
        if (wantVulkan) {
            try {
                val eng = Engine.Builder().backend(Engine.Backend.VULKAN).build()
                activeGraphicsBackend = "VULKAN"
                AppLogger.i("FILAMENT", "Engine initialized on renderThread with backend=VULKAN")
                return eng
            } catch (t: Throwable) {
                AppLogger.w("FILAMENT", "Vulkan backend failed (${t.message}); falling back to OpenGL ES", t)
            }
        } else {
            val reason = when {
                cfg.graphicsBackend == 1 && !vkSupported -> "Vulkan unsupported on API ${Build.VERSION.SDK_INT}"
                cfg.graphicsBackend == 2 -> "user selected OpenGL ES"
                else -> "Auto (OpenGL ES default for smooth translucent overlay)"
            }
            AppLogger.i("FILAMENT", "Using OpenGL ES backend ($reason)")
        }
        activeGraphicsBackend = "OPENGL"
        return Engine.Builder().backend(Engine.Backend.OPENGL).build()
    }

    private inner class SharedSceneGl {
        val engine: Engine = createEngineWithFallback()
        val renderer: Renderer = engine.createRenderer()
        val scene: Scene = engine.createScene()
        val view = engine.createView()
        val camEntity = EntityManager.get().create()
        val camera: Camera = engine.createCamera(camEntity)
        val provider = UbershaderProvider(engine)
        val loader = AssetLoader(engine, provider, EntityManager.get())
        val resources = ResourceLoader(engine)
        val lights = IntArray(2) { EntityManager.get().create() }
        val linearColorGrading: ColorGrading = ColorGrading.Builder()
            .toneMapper(ToneMapper.Linear())
            .saturation(1.12f)
            .contrast(1.04f)
            .build(engine)
        var swap: SwapChain? = null
        private var currentSurface: Surface? = null
        private var vpW = 0
        private var vpH = 0
        private var lastProjW = -1
        private var lastProjH = -1

        init {
            view.scene = scene
            view.camera = camera
            view.blendMode = com.google.android.filament.View.BlendMode.TRANSLUCENT
            view.colorGrading = linearColorGrading
            view.isPostProcessingEnabled = true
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
            AppLogger.i(
                "FILAMENT",
                "SharedSceneGl initialized (backend=$activeGraphicsBackend, Linear+1.12sat, lowPower=${lowPowerEffective()}, thermal=$thermalThrottled)",
            )

            main.post {
                if (::textureView.isInitialized && textureView.isAvailable) {
                    val st = textureView.surfaceTexture
                    if (st != null) {
                        val surf = textureSurface ?: Surface(st).also { textureSurface = it }
                        val w = textureView.width
                        val h = textureView.height
                        renderHandler.post {
                            onSurfaceChanged(surf, w, h)
                            wake()
                        }
                    }
                }
            }
        }

        fun onSurfaceChanged(surface: Surface, w: Int, h: Int) {
            if (!surface.isValid) return
            if (swap == null || currentSurface !== surface) {
                swap?.let { engine.destroySwapChain(it) }
                swap = null
                currentSurface = null
                try {
                    swap = engine.createSwapChain(surface, SwapChain.CONFIG_TRANSPARENT)
                    currentSurface = surface
                } catch (t: Throwable) {
                    AppLogger.w("FILAMENT", "SwapChain creation failed on $activeGraphicsBackend", t)
                    if (activeGraphicsBackend == "VULKAN") {
                        cfg = cfg.copy(graphicsBackend = 2)
                        loadedSig = ""
                        clearPets()
                        destroy()
                        gl = null
                        reloadModels()
                    }
                    return
                }
            }
            if (w > 0 && h > 0) {
                if (vpW != w || vpH != h) {
                    vpW = w
                    vpH = h
                    view.viewport = Viewport(0, 0, w, h)
                }
                if (lastProjW != w || lastProjH != h) {
                    lastProjW = w
                    lastProjH = h
                    val wDp = (w / density).toDouble()
                    val hDp = (h / density).toDouble()
                    camera.setProjection(Camera.Projection.ORTHO, 0.0, wDp, -hDp, 0.0, 1.0, 10000.0)
                }
            }
        }

        fun onSurfaceDestroyed() {
            swap?.let {
                engine.destroySwapChain(it)
                engine.flushAndWait()
            }
            swap = null
            currentSurface = null
        }

        fun applyQuality() {
            val lowPower = lowPowerEffective()
            view.antiAliasing = com.google.android.filament.View.AntiAliasing.NONE
            view.isShadowingEnabled = false
            view.dithering = com.google.android.filament.View.Dithering.NONE
            view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply {
                enabled = true
                if (lowPower || thermalThrottled) {
                    minScale = 0.55f
                    maxScale = 0.55f
                } else {
                    minScale = 0.70f
                    maxScale = 0.70f
                }
            }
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
            m.destroyWrapper()
            loader.destroyAsset(m.asset)
        }

        fun draw(nanos: Long): Boolean {
            val s = swap ?: return false
            if (vpW <= 0 || vpH <= 0) return false
            if (renderer.beginFrame(s, nanos)) {
                renderer.render(view)
                renderer.endFrame()
                return true
            }
            return false
        }

        fun destroy() {
            swap?.let {
                engine.destroySwapChain(it)
                engine.flushAndWait()
            }
            swap = null
            engine.destroyColorGrading(linearColorGrading)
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
        private val index: Int,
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
        private var lastTouchUpdateMs = 0L
        private var lastDragLogMs = 0L
        private var lastPatLogMs = 0L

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
                if (stageAttached) fxOverlay.emote(ChibiFxView.EMOTE_WOW, owner = this@OverlayPet) { anchor() }
                audio.playPick(cfg.soundMode)
                wake()
            }
        }

        private fun calcTouchW(): Int {
            val scale = (cfg.touchAreaPct / 100f).coerceIn(0.5f, 1.15f)
            val maxPx = (56f * density).toInt()
            return (cfg.sizeDp * 0.50f * scale * density).toInt().coerceIn(40, maxPx)
        }

        private fun calcTouchH(): Int {
            val scale = (cfg.touchAreaPct / 100f).coerceIn(0.5f, 1.15f)
            val maxPx = (56f * density).toInt()
            return (cfg.sizeDp * 0.52f * scale * density).toInt().coerceIn(40, maxPx)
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
                main.post {
                    if (!destroyed && !touchTarget.isAttachedToWindow) {
                        try {
                            wm.addView(touchTarget, touchLp)
                            AppLogger.i(
                                "TOUCH",
                                "Touch-proxy[$index] attached: size=${touchW}x${touchH}px (max=${(56f * density).toInt()}px) flags=0x${Integer.toHexString(touchLp.flags)}",
                            )
                        } catch (_: Exception) {
                        }
                    }
                }
            } else {
                AppLogger.i("TOUCH", "Touch-proxy[$index] skipped (touchLocked=true)")
            }
            syncTouchPosition()
            idle(SystemClock.uptimeMillis(), 900L + (index * 500L))
        }

        fun setTouchVisible(visible: Boolean) {
            main.post {
                if (cfg.touchLocked) {
                    if (touchTarget.isAttachedToWindow) {
                        try {
                            wm.removeViewImmediate(touchTarget)
                        } catch (_: Exception) {
                        }
                    }
                    return@post
                }
                touchTarget.visibility = if (visible) View.VISIBLE else View.GONE
            }
        }

        private fun margin() = max(cfg.sizeDp * 0.35f, 18f)

        fun isBusy() = patOn || held || fade < 1f || state in BUSY_STATES

        fun onKeyboardChanged(oldKbPx: Int, newKbPx: Int) {
            if (held) return
            val kbActive = newKbPx > 0 && cfg.keyboardLift
            val wasOpen = oldKbPx > 0 && cfg.keyboardLift
            val maxAllowedY = if (kbActive) (groundShelf.top - 8f).coerceAtLeast(minSafeTopY()) else groundShelf.top
            if (kbActive) {
                if (petY > maxAllowedY || currentShelf.top > maxAllowedY) {
                    if (!wasOpen) {
                        wasLiftedByIme = true
                        preImeY = petY
                        preImeShelf = currentShelf
                    }
                    // Smoothly hop up to sit cleanly above the keyboard
                    hx0 = petX
                    hy0 = petY
                    targetX = petX.coerceIn(groundShelf.l + margin(), max(groundShelf.l + margin(), groundShelf.r - margin()))
                    currentShelf = groundShelf.copy(top = maxAllowedY)
                    state = HOP
                    start = SystemClock.uptimeMillis()
                    hopArc = max(24f, abs(hy0 - maxAllowedY) * 0.35f)
                    hopDur = 300f
                    face = 0f
                    play(if (model.hop >= 0) model.hop else model.idle, model.hop < 0)
                    AppLogger.i("IME", "Chibi lifted: petY=${(petY * density).toInt()} -> targetFloor=${(maxAllowedY * density).toInt()}")
                }
            } else if (!kbActive && wasLiftedByIme) {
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
                fxOverlay.emote(ChibiFxView.EMOTE_HEART, owner = this@OverlayPet) { anchor() }
                if (cfg.speech) fxOverlay.speak(ChibiStrings.appreciationLine(cfg), force = true, owner = this@OverlayPet) { anchor() }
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
                fxOverlay.emote(ChibiFxView.EMOTE_HEART, owner = this@OverlayPet) { anchor() }
                if (cfg.speech) fxOverlay.speak(ChibiStrings.danceLine(cfg), force = true, owner = this@OverlayPet) { anchor() }
            }
        }

        fun sayIdleLine() {
            if (!stageAttached) return
            val line = if (Math.random() < 0.55) {
                ChibiStrings.appreciationLine(cfg)
            } else {
                ChibiStrings.timeGreetingLine(cfg)
            }
            fxOverlay.speak(line, owner = this@OverlayPet) { anchor() }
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
            val sitExtra = if (state == SIT) cfg.sizeDp * (cfg.sitDepthPct / 100f) else 0f
            val torsoPxY = (petY + sitExtra - cfg.sizeDp * 0.48f) * density
            val centerPxX = petX * density

            val tFlags = touchFlags()
            val tx = (centerPxX - touchW / 2f).toInt()
            val ty = (torsoPxY - touchH / 2f).toInt()
            val nowMs = SystemClock.uptimeMillis()

            if (cfg.touchLocked) {
                if (lastTouchFlags != -2) {
                    lastTouchFlags = -2
                    main.post {
                        if (touchTarget.isAttachedToWindow) {
                            try {
                                wm.removeViewImmediate(touchTarget)
                            } catch (_: Exception) {
                                try {
                                    wm.removeView(touchTarget)
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
                return
            }

            val sizeOrFlagsChanged = touchW != lastTouchW || touchH != lastTouchH || tFlags != lastTouchFlags
            if (!sizeOrFlagsChanged && tx == lastTouchX && ty == lastTouchY) {
                return
            }

            val minStepPx = (10f * density).toInt()
            val movedEnough = abs(tx - lastTouchX) >= minStepPx || abs(ty - lastTouchY) >= minStepPx
            val minIntervalMs = if (held) 33L else 120L
            val timeReady = nowMs - lastTouchUpdateMs >= minIntervalMs

            if (sizeOrFlagsChanged || (movedEnough && timeReady) || lastTouchX == Int.MIN_VALUE) {
                lastTouchX = tx
                lastTouchY = ty
                lastTouchW = touchW
                lastTouchH = touchH
                lastTouchFlags = tFlags
                lastTouchUpdateMs = nowMs
                main.post {
                    if (destroyed || cfg.touchLocked) return@post
                    touchLp.x = tx
                    touchLp.y = ty
                    touchLp.width = touchW
                    touchLp.height = touchH
                    touchLp.flags = tFlags
                    if (!touchTarget.isAttachedToWindow) {
                        try {
                            wm.addView(touchTarget, touchLp)
                        } catch (_: Exception) {
                        }
                        return@post
                    }
                    try {
                        wm.updateViewLayout(touchTarget, touchLp)
                    } catch (_: Exception) {
                    }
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
            val kbActive = currentKeyboardHeightPx > 0 && cfg.keyboardLift
            val maxY = if (kbActive) (groundShelf.top - 8f).coerceAtLeast(minY) else groundShelf.top

            if (kbActive && state != HELD && state != HOP && petY > maxY) {
                petY += (maxY - petY) * min(1f, dt * 14f)
                if (abs(petY - maxY) < 1f) petY = maxY
                if (currentShelf.top > maxY) currentShelf = groundShelf.copy(top = maxY)
                syncTouchPosition()
            }

            when (state) {
                HELD -> {
                    petX = petX.coerceIn(minX, maxX)
                    petY = petY.coerceIn(minY, maxY)
                }
                DROP -> {
                    petX += vx * dt
                    vx *= max(0f, 1f - 3.5f * dt)
                    if (petX < minX) {
                        petX = minX
                        vx = 0f
                    } else if (petX > maxX) {
                        petX = maxX
                        vx = 0f
                    }
                    vy += 2000f * dt
                    petY = (petY + vy * dt).coerceAtLeast(minY)
                    currentShelf = landing(petX, petY - 4f)
                    val dropFloor = min(currentShelf.top, maxY)
                    if (petY >= dropFloor) {
                        petY = dropFloor
                        petX = petX.coerceIn(
                            max(minX, currentShelf.l + margin()),
                            max(minX, min(maxX, currentShelf.r - margin())),
                        )
                        if (vy > 420f) {
                            vy = -vy * 0.22f
                            petY = (dropFloor - 1f).coerceAtLeast(minY)
                        } else {
                            vx = 0f
                            vy = 0f
                            idle(now, 1800L)
                            if (stageAttached) fxOverlay.emote(ChibiFxView.EMOTE_SWEAT, owner = this@OverlayPet) { anchor() }
                            audio.playLand(cfg.soundMode)
                        }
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
                        if (Math.random() < 0.5 && stageAttached) fxOverlay.emote(ChibiFxView.EMOTE_NOTE, owner = this@OverlayPet) { anchor() }
                    }
                }
                TAP -> if (now > start + min(model.duration(clip) * 1000f, 3200f)) idle(now)
                REACT, ACT -> if (now > start + min(model.duration(clip) * 1000f, 4800f)) idle(now)
                IDLE -> if (now > until && !patOn && patAmt < 0.05f) {
                    val r = Math.random()
                    val onFloorOrEdge = (petY >= groundShelf.top - 4f) || (petX <= minX + 4f) || (petX >= maxX - 4f)
                    if (cfg.sit && onFloorOrEdge && r < 0.24) {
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

            // Translate & animate directly in the single static fullscreen Filament scene (zero TextureView relayout!)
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
            if (cfg.touchLocked || ev.actionMasked == MotionEvent.ACTION_OUTSIDE) return false
            boostFps()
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
                        val (ax, ay) = anchor()
                        fxOverlay.touchPulse(ax, ay)
                        if (now - lastPatLogMs >= 500L) {
                            lastPatLogMs = now
                            AppLogger.i("TOUCH", "Headpat stroke at (${petX.toInt()}dp, ${petY.toInt()}dp) strokes=$strokes")
                        }
                        return true
                    }
                    if (held) {
                        val minX = safeLeftDp + margin()
                        val maxX = max(minX + 10f, screenWDp - safeRightDp - margin())
                        petX = (startPetX + (ev.rawX - downRawX) / density).coerceIn(minX, maxX)
                        petY = (startPetY + (ev.rawY - downRawY) / density).coerceIn(minSafeTopY(), groundShelf.top)
                        syncTouchPosition()
                        if (now - lastDragLogMs >= 500L) {
                            lastDragLogMs = now
                            AppLogger.i("TOUCH", "Drag move to (${petX.toInt()}dp, ${petY.toInt()}dp)")
                        }
                        return true
                    }
                    if (onHead && moved > 4f) {
                        main.removeCallbacks(holdRun)
                        patting = true
                        stroke(ev.rawX / density)
                        val (ax, ay) = anchor()
                        fxOverlay.touchPulse(ax, ay, force = true)
                        AppLogger.i("TOUCH", "Headpat started on chibi at (${petX.toInt()}dp, ${petY.toInt()}dp)")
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
                        if (strokes >= 3) {
                            if (stageAttached) {
                                fxOverlay.emote(ChibiFxView.EMOTE_NOTE, owner = this@OverlayPet) { anchor() }
                                if (cfg.speech) fxOverlay.speak(ChibiStrings.appreciationLine(cfg), force = true, owner = this@OverlayPet) { anchor() }
                            }
                            audio.playRandomVoice(cfg.soundMode)
                        }
                        AppLogger.i("TOUCH", "Headpat ended (strokes=$strokes)")
                        return true
                    }
                    if (held) {
                        held = false
                        val minX = safeLeftDp + margin()
                        val maxX = max(minX + 10f, screenWDp - safeRightDp - margin())
                        petX = petX.coerceIn(minX, maxX)
                        state = DROP
                        vx = velX.coerceIn(-450f, 450f)
                        vy = velY.coerceAtLeast(0f).coerceAtMost(250f)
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
                            val (ax, ay) = anchor()
                            fxOverlay.touchPulse(ax, ay, force = true)
                            audio.playRandomVoice(cfg.soundMode)
                            ChibiPrefs.incrementInteractions(this@ChibiOverlayService)
                            AppLogger.i("TOUCH", "Double-tap dance at (${petX.toInt()}dp, ${petY.toInt()}dp)")
                        } else {
                            lastTapAt = now
                            state = TAP
                            start = now
                            face = 0f
                            val clipToPlay = if (model.tap >= 0) model.tap else if (model.react >= 0) model.react else model.idle
                            play(clipToPlay, false)
                            if (stageAttached) {
                                val (ax, ay) = anchor()
                                fxOverlay.touchPulse(ax, ay, force = true)
                                fxOverlay.emote(ChibiFxView.EMOTE_HEART, owner = this@OverlayPet) { anchor() }
                                if (cfg.speech) fxOverlay.speak(ChibiStrings.tapLine(cfg), owner = this@OverlayPet) { anchor() }
                            }
                            audio.playRandomVoice(cfg.soundMode)
                            ChibiPrefs.incrementInteractions(this@ChibiOverlayService)
                            AppLogger.i("TOUCH", "Single tap at (${petX.toInt()}dp, ${petY.toInt()}dp)")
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
                if (stageAttached) fxOverlay.emote(ChibiFxView.EMOTE_HEART, owner = this@OverlayPet) { anchor() }
            }
            wake()
        }

        fun destroy() {
            main.removeCallbacks(holdRun)
            main.post {
                try {
                    if (touchTarget.isAttachedToWindow) wm.removeViewImmediate(touchTarget)
                } catch (_: Exception) {
                    try {
                        if (touchTarget.isAttachedToWindow) wm.removeView(touchTarget)
                    } catch (_: Exception) {
                    }
                }
            }
            sg.unloadModel(model)
        }
    }

    companion object {
        @Volatile
        var activeGraphicsBackend: String = "OPENGL"
            private set

        @Volatile
        var lastMaxTouchSafeAlpha: Float = 0.79f
            private set

        @Volatile
        var lastAppliedOverlayAlpha: Float = 0.79f
            private set

        private const val TAG = "ChibiOverlayService"
        private const val CHANNEL_ID = "blueos_chibi_overlay"
        private const val NOTIF_ID = 1090
        private const val ACTION_STOP = "com.rizqing.blueoschibi.STOP_OVERLAY"
        private const val ACTION_PAT = "com.rizqing.blueoschibi.PAT_OVERLAY"
        private const val ACTION_TOGGLE_LOCK = "com.rizqing.blueoschibi.LOCK_OVERLAY"
        private const val ACTION_APP_FOREGROUND = "com.rizqing.blueoschibi.APP_FOREGROUND"
        private const val ACTION_APP_BACKGROUND = "com.rizqing.blueoschibi.APP_BACKGROUND"
        const val ACTION_SOCIAL_APP = "com.rizqing.blueoschibi.SOCIAL_APP"
        const val ACTION_LIVE_ACTIVITY = "com.rizqing.blueoschibi.LIVE_ACTIVITY"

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
