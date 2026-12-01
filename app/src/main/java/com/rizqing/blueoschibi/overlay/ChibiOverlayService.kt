package com.rizqing.blueoschibi.overlay

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.PixelFormat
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
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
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
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.rizqing.blueoschibi.MainActivity
import com.rizqing.blueoschibi.R
import com.rizqing.blueoschibi.chibi.ChibiAudio
import com.rizqing.blueoschibi.chibi.ChibiFxView
import com.rizqing.blueoschibi.chibi.ChibiGlbHelper
import com.rizqing.blueoschibi.data.ChibiConfig
import com.rizqing.blueoschibi.data.ChibiPrefs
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
 * Non-rooted floating multi-chibi companion using Android TYPE_APPLICATION_OVERLAY windows.
 * Uses a full-size non-touchable 3D visual window (never crops character arms/props) paired with
 * an adjustable invisible touch hitbox window, IME keyboard lift, grid climbing, and low-power pacing.
 */
class ChibiOverlayService : Service() {

    private data class Shelf(val l: Float, val r: Float, val top: Float, val ground: Boolean = false)

    private lateinit var wm: WindowManager
    private lateinit var audio: ChibiAudio
    private lateinit var fxOverlay: ChibiFxView
    private var fxAttached = false
    private var imeProbe: View? = null

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var density = 3f
    private var screenWPx = 1080
    private var screenHPx = 2400
    private var imeHeightDp = 0f

    private var cfg = ChibiConfig()
    private var shared: SharedGl? = null
    private val pets = ArrayList<OverlayPet>()
    private val shelves = ArrayList<Shelf>()
    private var groundShelf = Shelf(16f, 360f, 700f, true)

    private var loadedSig = ""
    private var running = false
    private var destroyed = false
    private var lastFrameNanos = 0L
    private var lastDraw = 0L
    private var nextAutoTalk = 0L

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        main.post {
            if (!destroyed) {
                cfg = ChibiPrefs.load(this)
                rebuildShelves()
                pets.forEach { it.applyConfig() }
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
        audio = ChibiAudio(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        startForeground(NOTIF_ID, buildNotification())
        attachFxOverlay()
        attachImeProbe()
        rebuildShelves()
        ChibiPrefs.registerListener(this, prefListener)
        reloadModels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ChibiPrefs.update(this) { it.copy(overlayEnabled = false) }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAT -> {
                pets.forEach { it.patBurst() }
                audio.playPick(cfg.soundMode)
                wake()
            }
            ACTION_TOGGLE_LOCK -> {
                val updated = ChibiPrefs.update(this) { it.copy(touchLocked = !it.touchLocked) }
                cfg = updated
                pets.forEach { it.applyConfig() }
                updateNotification()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Keep floating companion alive when user swipes the main app away from Recents
        if (ChibiPrefs.load(this).overlayEnabled && Settings.canDrawOverlays(this)) {
            val restartIntent = Intent(applicationContext, ChibiOverlayService::class.java)
            val piFlags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(applicationContext, 77, restartIntent, piFlags)
            } else {
                PendingIntent.getService(applicationContext, 77, restartIntent, piFlags)
            }
            val am = getSystemService(ALARM_SERVICE) as? AlarmManager
            am?.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 450L, pi)
        }
    }

    override fun onDestroy() {
        destroyed = true
        running = false
        main.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(frame)
        try {
            ChibiPrefs.unregisterListener(this, prefListener)
        } catch (_: Exception) {
        }
        clearPets()
        detachFxOverlay()
        detachImeProbe()
        shared?.destroy()
        shared = null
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

    private fun attachFxOverlay() {
        fxOverlay = ChibiFxView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        try {
            wm.addView(fxOverlay, lp)
            fxAttached = true
        } catch (e: Exception) {
            Log.w(TAG, "Failed attaching FX overlay", e)
        }
    }

    private fun detachFxOverlay() {
        if (fxAttached) {
            try {
                wm.removeView(fxOverlay)
            } catch (_: Exception) {
            }
            fxAttached = false
        }
    }

    private fun attachImeProbe() {
        val probe = View(this)
        val lp = WindowManager.LayoutParams(
            1,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = WindowInsets.Type.ime() or WindowInsets.Type.systemBars()
                isFitInsetsIgnoringVisibility = false
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            probe.setOnApplyWindowInsetsListener { _, insets ->
                val imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom
                updateImeHeight(imeBottom / density)
                insets
            }
        }
        probe.addOnLayoutChangeListener { v, _, _, _, bottom, _, _, _, _ ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                val diff = max(0f, (screenHPx - bottom) / density)
                updateImeHeight(if (diff > 100f) diff else 0f)
            } else {
                val rootIme = v.rootWindowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
                if (rootIme > 0) updateImeHeight(rootIme / density)
            }
        }
        try {
            wm.addView(probe, lp)
            imeProbe = probe
        } catch (e: Exception) {
            Log.w(TAG, "Failed attaching IME probe", e)
        }
    }

    private fun detachImeProbe() {
        imeProbe?.let { p ->
            try {
                wm.removeView(p)
            } catch (_: Exception) {
            }
        }
        imeProbe = null
    }

    private fun updateImeHeight(newImeDp: Float) {
        val clamped = if (newImeDp > 40f) newImeDp else 0f
        if (abs(clamped - imeHeightDp) < 4f) return
        imeHeightDp = clamped
        rebuildShelves()
        pets.forEach { it.onKeyboardChanged() }
        wake()
    }

    private fun rebuildShelves() {
        val screenWDp = screenWPx / density
        val screenHDp = screenHPx / density
        val kbOffset = if (cfg.keyboardLift && imeHeightDp > 40f) imeHeightDp + 16f else 0f
        val baseFloor = screenHDp - 54f
        val activeFloor = min(baseFloor, screenHDp - kbOffset).coerceAtLeast(140f)

        shelves.clear()
        groundShelf = Shelf(16f, max(80f, screenWDp - 16f), activeFloor, ground = true)
        shelves += groundShelf

        if (cfg.gridEnabled) {
            val cols = cfg.gridCols.coerceIn(3, 6)
            val rows = cfg.gridRows.coerceIn(3, 7)
            val topStart = 96f
            val dockTop = (screenHDp - 122f).coerceAtLeast(topStart + 120f)
            val rowStep = (dockTop - topStart) / rows.toFloat()
            val sidePad = 18f
            val totalW = max(80f, screenWDp - sidePad * 2f)
            val colW = totalW / cols.toFloat()

            for (r in 0 until rows) {
                val rowTop = topStart + r * rowStep + rowStep * 0.62f
                if (rowTop < activeFloor - 36f) {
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
        main.removeCallbacks(delayedTick)
        Choreographer.getInstance().removeFrameCallback(frame)
        pets.forEach { it.destroy() }
        pets.clear()
        if (::fxOverlay.isInitialized) fxOverlay.clearAll()
    }

    private fun reloadModels() {
        if (destroyed) return
        val entries = ChibiPrefs.listModels(this).filter { it.enabled }
        val sig = entries.joinToString("|") { "${it.id}:${it.sizeBytes}:${it.file?.lastModified() ?: 0L}" } +
            "|cel=${cfg.unlitCel}"
        if (sig == loadedSig) return
        loadedSig = sig
        clearPets()
        if (entries.isEmpty()) {
            shared?.destroy()
            shared = null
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
                    val sg = shared ?: SharedGl().also { shared = it }
                    val asset = sg.createAsset(buf, entry.displayName) ?: return@post
                    val model = ChibiGlbHelper.Model(sg.engine, asset, entry.displayName)
                    val pet = OverlayPet(sg, model, idx, total)
                    pets += pet
                    wake()
                }
            }
        }
    }

    private val delayedTick: Runnable = Runnable {
        if (running && !destroyed && pets.isNotEmpty()) {
            Choreographer.getInstance().postFrameCallback(frame)
        }
    }

    private val frame: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            if (!running || destroyed || pets.isEmpty()) {
                running = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val busy = pets.any { it.isBusy() }
            val capFps = when (cfg.renderQuality) {
                0 -> if (busy) 30 else min(cfg.idleFps, 18)
                1 -> if (busy) 60 else min(cfg.idleFps, 24)
                else -> if (busy) 60 else cfg.idleFps.coerceIn(15, 60)
            }
            val intervalMs = (1000L / capFps.coerceAtLeast(12)).coerceAtLeast(16L)
            if (capFps >= 55) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                main.removeCallbacks(delayedTick)
                main.postDelayed(delayedTick, intervalMs)
            }
            if (now - lastDraw < intervalMs - 3) return
            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((nanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.08f)
            }
            lastFrameNanos = nanos
            lastDraw = now

            pets.forEach { it.stepAndDraw(dt, now, nanos) }
            if (fxAttached) fxOverlay.step(now)

            if (cfg.speech && now > nextAutoTalk && pets.isNotEmpty()) {
                nextAutoTalk = now + 11_000L + (Math.random() * 9_000L).toLong()
                pets.filter { !it.isBusy() }.randomOrNull()?.sayIdleLine()
            }
        }
    }

    private fun wake() {
        if (running || destroyed || pets.isEmpty()) return
        running = true
        lastFrameNanos = 0L
        main.removeCallbacks(delayedTick)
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
            val ch = NotificationChannel(CHANNEL_ID, "BA Companion Overlay", NotificationManager.IMPORTANCE_LOW)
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
        val lockLabel = if (cfg.touchLocked) "Unlock" else "Lock Touch"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_chibi_notif)
            .setContentTitle("BA Companion Active")
            .setContentText(
                if (cfg.touchLocked) {
                    "Touch-through locked • Tap Unlock to interact"
                } else {
                    "Grid ${cfg.gridCols}×${cfg.gridRows} • Tap Lock Touch if misclicking"
                },
            )
            .setContentIntent(openPi)
            .addAction(0, "Pat", patPi)
            .addAction(0, lockLabel, lockPi)
            .addAction(0, "Hide", stopPi)
            .setOngoing(true)
            .build()
    }

    // ------------------------------------------------------------------ Shared Filament Engine

    private inner class SharedGl {
        val engine: Engine = Engine.create()
        val renderer: Renderer = engine.createRenderer()
        val provider = UbershaderProvider(engine)
        val loader = AssetLoader(engine, provider, EntityManager.get())
        val resources = ResourceLoader(engine)

        init {
            renderer.clearOptions = renderer.clearOptions.apply {
                clear = true
                clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
            }
        }

        fun createAsset(buf: ByteBuffer, name: String) =
            loader.createAsset(buf)?.also { asset ->
                resources.loadResources(asset)
                resources.evictResourceData()
                asset.releaseSourceData()
            } ?: run {
                Log.w(TAG, "Overlay invalid glb: $name")
                null
            }

        fun destroy() {
            resources.destroy()
            loader.destroy()
            provider.destroyMaterials()
            provider.destroy()
            engine.destroyRenderer(renderer)
            engine.destroy()
        }
    }

    // ------------------------------------------------------------------ Per-Chibi Windows (Visual + Separate Hitbox)

    @SuppressLint("ClickableViewAccessibility")
    private inner class OverlayPet(
        private val sg: SharedGl,
        private val model: ChibiGlbHelper.Model,
        index: Int,
        total: Int,
    ) {
        // Full-size non-touchable visual window so arms, hair, and props NEVER get cropped
        private val texture = TextureView(this@ChibiOverlayService).apply {
            isOpaque = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private val visualRoot = FrameLayout(this@ChibiOverlayService).apply {
            addView(texture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        private val visualLp: WindowManager.LayoutParams

        // Separate invisible adjustable touch target centered over the chibi
        private val touchTarget = object : View(this@ChibiOverlayService) {
            override fun onTouchEvent(event: MotionEvent): Boolean = handleTouch(event)
        }
        private val touchLp: WindowManager.LayoutParams

        private val scene: Scene = sg.engine.createScene()
        private val view = sg.engine.createView()
        private val camEntity = EntityManager.get().create()
        private val camera: Camera = sg.engine.createCamera(camEntity)
        private val ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
        private val lights = IntArray(2) { EntityManager.get().create() }
        private var swap: SwapChain? = null
        private var fallbackSurface: Surface? = null
        private var vpW = 0
        private var vpH = 0

        private var winW = calcVisualW()
        private var winH = calcVisualH()
        private var touchW = calcTouchW()
        private var touchH = calcTouchH()
        private var lastVisX = Int.MIN_VALUE
        private var lastVisY = Int.MIN_VALUE
        private var lastVisW = -1
        private var lastVisH = -1
        private var lastTouchX = Int.MIN_VALUE
        private var lastTouchY = Int.MIN_VALUE
        private var lastTouchW = -1
        private var lastTouchH = -1
        private var lastTouchFlags = -1

        private val screenWDp = screenWPx / density
        private var petX = 160f
        private var petY = groundShelf.top
        private var currentShelf: Shelf = groundShelf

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
                if (fxAttached) fxOverlay.emote(ChibiFxView.EMOTE_WOW) { anchor() }
                audio.playPick(cfg.soundMode)
                wake()
            }
        }

        private fun calcVisualW(): Int = (cfg.sizeDp * 1.65f * density).toInt().coerceAtLeast(220)
        private fun calcVisualH(): Int = (cfg.sizeDp * 1.55f * density).toInt().coerceAtLeast(220)

        private fun calcTouchW(): Int {
            val scale = (cfg.touchAreaPct / 100f).coerceIn(0.45f, 1.35f)
            return (cfg.sizeDp * 0.72f * scale * density).toInt().coerceAtLeast(64)
        }

        private fun calcTouchH(): Int {
            val scale = (cfg.touchAreaPct / 100f).coerceIn(0.45f, 1.35f)
            return (cfg.sizeDp * 0.96f * scale * density).toInt().coerceAtLeast(72)
        }

        private fun touchFlags(): Int {
            var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            if (cfg.touchLocked) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            return flags
        }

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
            petY = currentShelf.top

            visualLp = WindowManager.LayoutParams(
                winW,
                winH,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            touchLp = WindowManager.LayoutParams(
                touchW,
                touchH,
                overlayWindowType(),
                touchFlags(),
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            wm.addView(visualRoot, visualLp)
            wm.addView(touchTarget, touchLp)
            syncWindowPosition()

            view.scene = scene
            view.camera = camera
            view.blendMode = com.google.android.filament.View.BlendMode.TRANSLUCENT
            view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(sg.engine)
            view.isShadowingEnabled = false
            view.dithering = com.google.android.filament.View.Dithering.NONE
            applyQuality()
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1f, 1f, 1f).intensity(110_000f).direction(0.4f, -0.8f, -0.6f).build(sg.engine, lights[0])
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.85f, 0.9f, 1f).intensity(45_000f).direction(-0.5f, -0.2f, -0.8f).build(sg.engine, lights[1])
            scene.addEntities(lights)
            scene.addEntities(model.asset.entities)
            camera.lookAt(0.0, 0.0, 5000.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)

            ui.isOpaque = false
            ui.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    swap?.let { sg.engine.destroySwapChain(it) }
                    swap = sg.engine.createSwapChain(surface, ui.swapChainFlags)
                    syncSize(texture.width, texture.height)
                    wake()
                }

                override fun onDetachedFromSurface() {
                    swap?.let {
                        sg.engine.destroySwapChain(it)
                        sg.engine.flushAndWait()
                    }
                    swap = null
                }

                override fun onResized(width: Int, height: Int) {
                    val w = if (width > 0) width else texture.width
                    val h = if (height > 0) height else texture.height
                    syncSize(w, h)
                }
            }
            if (texture.width > 0 && texture.height > 0) {
                val (sw, sh) = scaledDims(texture.width, texture.height)
                ui.setDesiredSize(sw, sh)
            }
            ui.attachTo(texture)
            syncSize(texture.width, texture.height)
            idle(SystemClock.uptimeMillis(), 900L + (index * 500L))
        }

        private fun scaleFactor(): Float = when (cfg.renderQuality) {
            0 -> 0.65f
            1 -> 0.85f
            else -> 1.0f
        }

        private fun scaledDims(w: Int, h: Int): Pair<Int, Int> {
            val s = scaleFactor()
            return max(64, (w * s).toInt()) to max(64, (h * s).toInt())
        }

        private fun applyQuality() {
            val high = cfg.renderQuality >= 2
            view.antiAliasing = com.google.android.filament.View.AntiAliasing.NONE
            view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply {
                enabled = high
                sampleCount = if (high) 4 else 1
            }
            vpW = 0
            vpH = 0
            if (texture.width > 0 && texture.height > 0) {
                syncSize(texture.width, texture.height)
            }
        }

        private fun margin() = max(cfg.sizeDp * 0.35f, 16f)

        fun isBusy() = patOn || held || fade < 1f || state in setOf(WALK, HOP, DROP, TAP, REACT, ACT)

        fun onKeyboardChanged() {
            if (held) return
            val floorTop = groundShelf.top
            if (petY > floorTop || currentShelf.top > floorTop) {
                currentShelf = groundShelf
                petY = floorTop
                state = IDLE
                play(model.idle, true)
                syncWindowPosition()
            } else if (currentShelf !in shelves) {
                currentShelf = landing(petX, petY)
                state = DROP
                vy = 0f
            }
        }

        fun patBurst() {
            if (fxAttached) {
                fxOverlay.emote(ChibiFxView.EMOTE_HEART) { anchor() }
                if (cfg.speech) fxOverlay.speak("Hehe~ thank you Sensei!") { anchor() }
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
            if (fxAttached) {
                fxOverlay.emote(ChibiFxView.EMOTE_HEART) { anchor() }
                if (cfg.speech) fxOverlay.speak(DANCE_LINES.random()) { anchor() }
            }
        }

        fun sayIdleLine() {
            if (!fxAttached) return
            val line = if (Math.random() < 0.35) {
                "Keeping your ${ChibiPrefs.deviceBrandName()} company~"
            } else {
                IDLE_LINES.random()
            }
            fxOverlay.speak(line) { anchor() }
        }

        fun applyConfig() {
            if (!texture.isAttachedToWindow) return
            winW = calcVisualW()
            winH = calcVisualH()
            touchW = calcTouchW()
            touchH = calcTouchH()
            applyQuality()
            if (currentShelf !in shelves && state != HELD) {
                currentShelf = landing(petX, petY)
                petY = min(petY, groundShelf.top)
            }
            syncWindowPosition()
        }

        private fun syncWindowPosition() {
            if (!texture.isAttachedToWindow) return
            val sitExtra = if (state == SIT) cfg.sizeDp * (cfg.sitDepthPct / 100f) else 0f
            val footPxY = (petY + sitExtra) * density
            val centerPxX = petX * density

            val vx = (centerPxX - winW / 2f).toInt()
            val vy = (footPxY - winH + 14f * density).toInt()
            if (vx != lastVisX || vy != lastVisY || winW != lastVisW || winH != lastVisH) {
                visualLp.x = vx
                visualLp.y = vy
                visualLp.width = winW
                visualLp.height = winH
                lastVisX = vx
                lastVisY = vy
                lastVisW = winW
                lastVisH = winH
                try {
                    if (visualRoot.isAttachedToWindow) wm.updateViewLayout(visualRoot, visualLp)
                } catch (_: Exception) {
                }
            }

            val tFlags = touchFlags()
            val tx = (centerPxX - touchW / 2f).toInt()
            val ty = (footPxY - touchH + 6f * density).toInt()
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
                    if (touchTarget.isAttachedToWindow) wm.updateViewLayout(touchTarget, touchLp)
                } catch (_: Exception) {
                }
            }
        }

        private fun syncSize(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            val (sw, sh) = scaledDims(w, h)
            if (vpW != sw || vpH != sh) {
                vpW = sw
                vpH = sh
                view.viewport = Viewport(0, 0, sw, sh)
                ui.setDesiredSize(sw, sh)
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

        fun stepAndDraw(dt: Float, now: Long, nanos: Long) {
            val minX = margin()
            val maxX = max(minX + 10f, screenWDp - minX)

            when (state) {
                HELD -> {
                    // Position updated via drag touch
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
                    petY += vy * dt
                    currentShelf = landing(petX, petY - 4f)
                    if (petY >= currentShelf.top) {
                        petY = currentShelf.top
                        petX = petX.coerceIn(currentShelf.l + minX, max(currentShelf.l + minX, currentShelf.r - minX))
                        idle(now, 1800L)
                        if (fxAttached) fxOverlay.emote(ChibiFxView.EMOTE_SWEAT) { anchor() }
                        audio.playLand(cfg.soundMode)
                    }
                    syncWindowPosition()
                }
                WALK -> {
                    val dx = targetX - petX
                    if (abs(dx) < 2f) {
                        idle(now)
                    } else {
                        val sL = max(minX, currentShelf.l + minX * 0.5f)
                        val sR = min(maxX, currentShelf.r - minX * 0.5f)
                        petX = (petX + sign(dx) * min(abs(dx), cfg.sizeDp * 0.48f * dt)).coerceIn(sL, max(sL, sR))
                        face = sign(dx) * HALF_PI
                        syncWindowPosition()
                    }
                }
                HOP -> {
                    val k = min(1f, (now - start) / hopDur)
                    petX = hx0 + (targetX - hx0) * k
                    petY = hy0 + (currentShelf.top - hy0) * k - hopArc * 4f * k * (1f - k)
                    syncWindowPosition()
                    if (k >= 1f) {
                        petY = currentShelf.top
                        idle(now, 1600L + (Math.random() * 2600).toLong())
                        audio.playLand(cfg.soundMode)
                    }
                }
                SIT -> {
                    if (now > start + sitFor) {
                        idle(now)
                        syncWindowPosition()
                        if (fxAttached && Math.random() < 0.5) fxOverlay.emote(ChibiFxView.EMOTE_NOTE) { anchor() }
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
                        syncWindowPosition()
                    } else if (cfg.walk && shelves.size > 1 && r < 0.56) {
                        val nextShelf = shelves.filter { it != currentShelf }.randomOrNull() ?: currentShelf
                        val sL = max(minX, nextShelf.l + minX * 0.5f)
                        val sR = max(sL + 4f, min(maxX, nextShelf.r - minX * 0.5f))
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
                        val sL = max(minX, currentShelf.l + minX * 0.5f)
                        val sR = max(sL + 4f, min(maxX, currentShelf.r - minX * 0.5f))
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

            val roll = -patOffNow * 0.32f * patAmt
            val pitch = (0.16f + bob * 0.10f) * patAmt
            val sq = bob * 0.05f * patAmt
            val wDp = winW / density
            val hDp = winH / density

            model.pose(
                clip = clip,
                t = t,
                prev = prevClip.takeIf { fade < 1f } ?: -1,
                prevT = pt,
                fade = fade,
                pitch = pitch,
                roll = roll,
                px = wDp * 0.5f,
                py = -(hDp - 14f),
                pz = 0f,
                tilt = 0.26f,
                turn = turn,
                sizeDp = cfg.sizeDp.toFloat(),
                squash = sq,
            )

            if (swap == null && texture.isAvailable) {
                texture.surfaceTexture?.let { st ->
                    fallbackSurface?.release()
                    val surf = Surface(st)
                    fallbackSurface = surf
                    swap = sg.engine.createSwapChain(surf, ui.swapChainFlags)
                }
            }
            val s = swap ?: return
            syncSize(texture.width, texture.height)
            if (vpW <= 0 || vpH <= 0) return
            camera.setProjection(Camera.Projection.ORTHO, 0.0, wDp.toDouble(), -hDp.toDouble(), 0.0, 1.0, 10000.0)
            if (sg.renderer.beginFrame(s, nanos)) {
                sg.renderer.render(view)
                sg.renderer.endFrame()
                texture.invalidate()
            }
        }

        private fun handleTouch(ev: MotionEvent): Boolean {
            if (cfg.touchLocked) return false
            val x = ev.x / density
            val y = ev.y / density
            val tHDp = touchH / density
            val now = SystemClock.uptimeMillis()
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
                        if (fxAttached) fxOverlay.hand(ev.rawX / density, ev.rawY / density)
                        return true
                    }
                    if (held) {
                        petX = startPetX + (ev.rawX - downRawX) / density
                        petY = startPetY + (ev.rawY - downRawY) / density
                        syncWindowPosition()
                        return true
                    }
                    if (onHead && moved > 4f) {
                        main.removeCallbacks(holdRun)
                        patting = true
                        stroke(ev.rawX / density)
                        if (fxAttached) fxOverlay.hand(ev.rawX / density, ev.rawY / density)
                        return true
                    }
                    if (moved > max(12f, slop)) {
                        main.removeCallbacks(holdRun)
                        held = true
                        state = HELD
                        face = 0f
                        play(if (model.pick >= 0) model.pick else model.idle, true)
                        audio.playPick(cfg.soundMode)
                        petX = startPetX + (ev.rawX - downRawX) / density
                        petY = startPetY + (ev.rawY - downRawY) / density
                        syncWindowPosition()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(holdRun)
                    if (patting) {
                        patting = false
                        patOn = false
                        patOff = 0f
                        if (fxAttached) fxOverlay.hand(-1f, -1f)
                        if (strokes >= 3) {
                            if (fxAttached) {
                                fxOverlay.emote(ChibiFxView.EMOTE_NOTE) { anchor() }
                                if (cfg.speech) fxOverlay.speak("Hehe~ Sensei!") { anchor() }
                            }
                            audio.playRandomVoice(cfg.soundMode)
                        }
                        return true
                    }
                    if (held) {
                        held = false
                        val mg = margin()
                        petX = petX.coerceIn(mg, max(mg + 10f, screenWDp - mg))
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
                        } else {
                            lastTapAt = now
                            state = TAP
                            start = now
                            face = 0f
                            val clipToPlay = if (model.tap >= 0) model.tap else if (model.react >= 0) model.react else model.idle
                            play(clipToPlay, false)
                            if (fxAttached) {
                                fxOverlay.emote(ChibiFxView.EMOTE_HEART) { anchor() }
                                if (cfg.speech) fxOverlay.speak(TAP_LINES.random()) { anchor() }
                            }
                            audio.playRandomVoice(cfg.soundMode)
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
                if (fxAttached) fxOverlay.emote(ChibiFxView.EMOTE_HEART) { anchor() }
            }
            wake()
        }

        fun destroy() {
            main.removeCallbacks(holdRun)
            try {
                if (visualRoot.isAttachedToWindow) wm.removeView(visualRoot)
            } catch (_: Exception) {
            }
            try {
                if (touchTarget.isAttachedToWindow) wm.removeView(touchTarget)
            } catch (_: Exception) {
            }
            ui.detach()
            fallbackSurface?.release()
            fallbackSurface = null
            swap?.let { sg.engine.destroySwapChain(it) }
            swap = null
            scene.removeEntities(model.asset.entities)
            sg.engine.flushAndWait()
            sg.engine.destroyScene(scene)
            sg.loader.destroyAsset(model.asset)
            lights.forEach { sg.engine.destroyEntity(it) }
            sg.engine.destroyCameraComponent(camEntity)
            sg.engine.destroyView(view)
        }
    }

    companion object {
        private const val TAG = "ChibiOverlayService"
        private const val CHANNEL_ID = "blueos_chibi_overlay"
        private const val NOTIF_ID = 1090
        private const val ACTION_STOP = "com.rizqing.blueoschibi.STOP_OVERLAY"
        private const val ACTION_PAT = "com.rizqing.blueoschibi.PAT_OVERLAY"
        private const val ACTION_TOGGLE_LOCK = "com.rizqing.blueoschibi.LOCK_OVERLAY"

        private const val IDLE = 0
        private const val WALK = 1
        private const val HOP = 2
        private const val SIT = 3
        private const val REACT = 4
        private const val ACT = 5
        private const val TAP = 6
        private const val HELD = 7
        private const val DROP = 8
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
    }
}
