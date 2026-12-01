package com.rizqing.blueoschibi.overlay

import android.annotation.SuppressLint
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
 * Non-rooted floating chibi companion using Android's standard TYPE_APPLICATION_OVERLAY window.
 */
class ChibiOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var root: FrameLayout
    private lateinit var texture: TextureView
    private lateinit var fx: ChibiFxView
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var audio: ChibiAudio

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var density = 3f
    private var screenWPx = 1080
    private var screenHPx = 2400
    private var winW = 540
    private var winH = 620

    private var cfg = ChibiPrefs.loadFromAppContextPlaceholder()
    private var gl: Gl? = null
    private var model: ChibiGlbHelper.Model? = null
    private var loadedSig = ""
    private var running = false
    private var destroyed = false
    private var lastFrame = 0L
    private var lastDraw = 0L

    // Pet physics in screen dp
    private var petX = 160f
    private var petY = 720f
    private var floorY = 760f
    private var state = IDLE
    private var until = 0L
    private var start = 0L
    private var targetX = 160f
    private var face = 0f
    private var turn = 0f
    private var vy = 0f
    private var clip = -1
    private var clipT = 0f
    private var once = false
    private var prevClip = -1
    private var prevT = 0f
    private var fade = 1f

    // Patting
    private var patOn = false
    private var patAmt = 0f
    private var patOff = 0f
    private var patOffNow = 0f
    private var bob = 0f
    private var strokes = 0
    private var dir = 0f
    private var lastPatX = 0f
    private var heartAt = 0L

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        main.post {
            if (!destroyed) {
                cfg = ChibiPrefs.load(this)
                updateWindowSize()
                reloadModel()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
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

        texture = TextureView(this).apply {
            isOpaque = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        fx = ChibiFxView(this)
        root = object : FrameLayout(this) {
            override fun onTouchEvent(event: MotionEvent): Boolean = handleTouch(event)
        }
        root.addView(texture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(fx, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        winW = (cfg.sizeDp * 1.45f * density).toInt().coerceAtLeast(240)
        winH = (cfg.sizeDp * 1.65f * density).toInt().coerceAtLeast(280)
        val screenWDp = screenWPx / density
        val screenHDp = screenHPx / density
        floorY = screenHDp - 56f
        petX = screenWDp * 0.5f
        petY = floorY

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        lp = WindowManager.LayoutParams(
            winW,
            winH,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((petX * density) - winW / 2f).toInt()
            y = ((petY * density) - winH + 22f * density).toInt()
        }

        wm.addView(root, lp)
        ChibiPrefs.registerListener(this, prefListener)
        reloadModel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ChibiPrefs.update(this) { it.copy(overlayEnabled = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        destroyed = true
        running = false
        main.removeCallbacksAndMessages(null)
        try {
            ChibiPrefs.unregisterListener(this, prefListener)
        } catch (_: Exception) {
        }
        try {
            if (::root.isInitialized && root.isAttachedToWindow) wm.removeView(root)
        } catch (_: Exception) {
        }
        model?.let { gl?.unload(it) }
        model = null
        gl?.destroy()
        gl = null
        if (::audio.isInitialized) audio.release()
        io.shutdownNow()
        super.onDestroy()
    }

    private fun updateWindowSize() {
        if (!::root.isInitialized || !root.isAttachedToWindow) return
        winW = (cfg.sizeDp * 1.45f * density).toInt().coerceAtLeast(240)
        winH = (cfg.sizeDp * 1.65f * density).toInt().coerceAtLeast(280)
        lp.width = winW
        lp.height = winH
        syncWindowPosition()
    }

    private fun syncWindowPosition() {
        if (!::root.isInitialized || !root.isAttachedToWindow) return
        lp.x = ((petX * density) - winW / 2f).toInt()
        lp.y = ((petY * density) - winH + 22f * density).toInt()
        try {
            wm.updateViewLayout(root, lp)
        } catch (_: Exception) {
        }
    }

    private fun reloadModel() {
        if (destroyed) return
        val entry = ChibiPrefs.listModels(this).firstOrNull { it.enabled }
        val sig = entry?.let { "${it.id}:${it.sizeBytes}:${cfg.unlitCel}" } ?: "none"
        if (sig == loadedSig) return
        loadedSig = sig
        model?.let { gl?.unload(it) }
        model = null
        if (entry == null) {
            running = false
            return
        }
        io.execute {
            val buf = try {
                val raw = entry.file?.readBytes() ?: assets.open("sample_chibi.glb").use { it.readBytes() }
                ChibiGlbHelper.glbForLoading(raw, unlit = cfg.unlitCel)
            } catch (e: Exception) {
                Log.w(TAG, "Overlay failed reading model", e)
                null
            } ?: return@execute
            main.post {
                if (destroyed || sig != loadedSig) return@post
                val g = gl ?: Gl().also { gl = it }
                model = g.load(buf, entry.displayName)
                if (model != null) {
                    idle(SystemClock.uptimeMillis(), 1200L)
                    wake()
                }
            }
        }
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            if (!running || destroyed || model == null) return
            if (!texture.isAvailable) {
                running = false
                main.postDelayed({ if (!destroyed) wake() }, 250)
                return
            }
            Choreographer.getInstance().postFrameCallback(this)
            val now = SystemClock.uptimeMillis()
            val busy = patOn || held || state in setOf(WALK, DROP, TAP, REACT)
            val fps = if (busy) 60 else cfg.idleFps.coerceIn(15, 60)
            if (now - lastDraw < 1000 / fps - 2) return
            val dt = ((now - lastFrame).coerceIn(1, 100)) / 1000f
            lastFrame = now
            lastDraw = now

            stepPet(dt, now)
            gl?.draw(nanos, winW / density, winH / density)
            fx.step(now)
        }
    }

    private fun wake() {
        if (running || destroyed || model == null) return
        running = true
        lastFrame = SystemClock.uptimeMillis()
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun play(c: Int, loop: Boolean) {
        if (c < 0) return
        if (clip >= 0 && clip != c) {
            prevClip = clip
            prevT = clipT
            fade = 0f
        }
        clip = c
        clipT = 0f
        once = !loop
    }

    private fun idle(now: Long, wait: Long = 2600L + (Math.random() * 3600).toLong()) {
        val m = model ?: return
        state = IDLE
        play(m.idle, true)
        until = now + wait
    }

    private fun anchor(): Pair<Float, Float> {
        val wDp = winW / density
        val hDp = winH / density
        return (wDp * 0.5f) to (hDp - 22f - cfg.sizeDp * 0.9f)
    }

    private fun stepPet(dt: Float, now: Long) {
        val m = model ?: return
        val screenWDp = screenWPx / density
        val minX = cfg.sizeDp * 0.45f
        val maxX = max(minX + 10f, screenWDp - cfg.sizeDp * 0.45f)

        when (state) {
            HELD -> {
                // Position updated via drag touch
            }
            DROP -> {
                vy += 2400f * dt
                petY += vy * dt
                if (petY >= floorY) {
                    petY = floorY
                    idle(now, 2000L)
                    fx.emote(ChibiFxView.EMOTE_SWEAT) { anchor() }
                    audio.playLand(cfg.soundMode)
                }
                syncWindowPosition()
            }
            WALK -> {
                val dx = targetX - petX
                if (abs(dx) < 2f) {
                    idle(now)
                } else {
                    petX = (petX + sign(dx) * min(abs(dx), cfg.sizeDp * 0.48f * dt)).coerceIn(minX, maxX)
                    face = sign(dx) * HALF_PI
                    syncWindowPosition()
                }
            }
            TAP -> if (now > start + m.duration(m.tap) * 1000f + 1200f) idle(now)
            REACT -> if (now > start + min(m.duration(clip) * 1000f, 5000f)) idle(now)
            IDLE -> if (now > until && !patOn && patAmt < 0.05f) {
                if (cfg.walk && Math.random() < 0.65) {
                    state = WALK
                    targetX = minX + Math.random().toFloat() * (maxX - minX)
                    play(m.walk, true)
                } else {
                    until = now + 3500L
                }
            }
        }

        val want = if (state == WALK) face else 0f
        var d = want - turn
        d = atan2(sin(d), cos(d))
        turn += d * min(1f, dt * 8f)

        val len = m.duration(clip).coerceAtLeast(0.05f)
        clipT += dt
        val t = if (once) min(clipT, len) else clipT % len
        if (fade < 1f) {
            fade = min(1f, fade + dt / 0.25f)
            prevT += dt
        }

        patAmt += ((if (patOn) 1f else 0f) - patAmt) * min(1f, dt * (if (patOn) 8f else 4f))
        patOffNow += (patOff - patOffNow) * min(1f, dt * 10f)
        bob = max(0f, bob - dt * 3f)

        val roll = -patOffNow * 0.32f * patAmt
        val pitch = (0.16f + bob * 0.10f) * patAmt
        val sq = bob * 0.05f * patAmt
        val wDp = winW / density
        val hDp = winH / density

        m.pose(
            clip = clip,
            t = t,
            prev = prevClip.takeIf { fade < 1f } ?: -1,
            prevT = prevT % m.duration(prevClip).coerceAtLeast(0.05f),
            fade = fade,
            pitch = pitch,
            roll = roll,
            px = wDp * 0.5f,
            py = -(hDp - 22f),
            pz = 0f,
            tilt = 0.26f,
            turn = turn,
            sizeDp = cfg.sizeDp.toFloat(),
            squash = sq,
        )
    }

    // ------------------------------------------------------------------ Touch

    private var downRawX = 0f
    private var downRawY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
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
            model?.let { play(if (it.pick >= 0) it.pick else it.idle, true) }
            fx.emote(ChibiFxView.EMOTE_WOW) { anchor() }
            audio.playPick(cfg.soundMode)
            wake()
        }
    }

    private fun handleTouch(ev: MotionEvent): Boolean {
        val m = model ?: return false
        val x = ev.x / density
        val y = ev.y / density
        val hDp = winH / density
        val slop = ViewConfiguration.get(this).scaledTouchSlop / density

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                downX = x
                downY = y
                startPetX = petX
                startPetY = petY
                downTime = SystemClock.uptimeMillis()
                patting = false
                held = false
                onHead = cfg.pat && y < (hDp - 22f - cfg.sizeDp * 0.48f)
                main.postDelayed(holdRun, 300)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val moved = hypot(x - downX, y - downY)
                if (patting) {
                    stroke(x)
                    fx.hand(x, y)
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
                    stroke(x)
                    fx.hand(x, y)
                    return true
                }
                if (moved > max(12f, slop)) {
                    main.removeCallbacks(holdRun)
                    held = true
                    state = HELD
                    face = 0f
                    play(if (m.pick >= 0) m.pick else m.idle, true)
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
                    fx.hand(-1f, -1f)
                    if (strokes >= 3) {
                        fx.emote(ChibiFxView.EMOTE_NOTE) { anchor() }
                        if (cfg.speech) fx.speak("Hehe~ Sensei!") { anchor() }
                        audio.playRandomVoice(cfg.soundMode)
                    }
                    return true
                }
                if (held) {
                    held = false
                    val screenWDp = screenWPx / density
                    val minX = cfg.sizeDp * 0.45f
                    val maxX = max(minX + 10f, screenWDp - cfg.sizeDp * 0.45f)
                    petX = petX.coerceIn(minX, maxX)
                    state = DROP
                    vy = 0f
                    play(m.idle, true)
                    return true
                }
                if (ev.actionMasked == MotionEvent.ACTION_UP &&
                    SystemClock.uptimeMillis() - downTime < 340 &&
                    hypot(x - downX, y - downY) < 14f
                ) {
                    state = if (m.tap >= 0) TAP else REACT
                    start = SystemClock.uptimeMillis()
                    face = 0f
                    val clipToPlay = if (m.tap >= 0) m.tap else if (m.react >= 0) m.react else m.idle
                    play(clipToPlay, false)
                    fx.emote(ChibiFxView.EMOTE_HEART) { anchor() }
                    if (cfg.speech) fx.speak("Sensei, I'm right here!") { anchor() }
                    audio.playRandomVoice(cfg.soundMode)
                    wake()
                }
                return true
            }
        }
        return false
    }

    private fun stroke(px: Float) {
        val now = SystemClock.uptimeMillis()
        val center = (winW / density) * 0.5f
        if (!patOn) {
            patOn = true
            strokes = 0
            dir = 0f
            lastPatX = px
            face = 0f
        }
        patOff = ((px - center) / (cfg.sizeDp * 0.28f)).coerceIn(-1f, 1f)
        val d = sign(px - lastPatX)
        if (d != 0f && d != dir && abs(px - lastPatX) > 2f) {
            dir = d
            strokes++
            bob = 1f
        }
        lastPatX = px
        if (strokes >= 2 && now - heartAt > 1000L) {
            heartAt = now
            fx.emote(ChibiFxView.EMOTE_HEART) { anchor() }
        }
        wake()
    }

    // ------------------------------------------------------------------ Notification & Filament

    private fun buildNotification(): Notification {
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "BlueOS Chibi Overlay", NotificationManager.IMPORTANCE_LOW)
            mgr.createNotificationChannel(ch)
        }
        val openPi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopPi = PendingIntent.getService(
            this,
            1,
            Intent(this, ChibiOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_chibi_notif)
            .setContentTitle("BlueOS Chibi Active")
            .setContentText("Tap to open companion settings or hide overlay")
            .setContentIntent(openPi)
            .addAction(0, "Hide", stopPi)
            .setOngoing(true)
            .build()
    }

    private inner class Gl {
        val engine: Engine = Engine.create()
        val renderer: Renderer = engine.createRenderer()
        val scene: Scene = engine.createScene()
        val view = engine.createView()
        val camEntity = EntityManager.get().create()
        val camera: Camera = engine.createCamera(camEntity)
        val ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
        var swap: SwapChain? = null
        val provider = UbershaderProvider(engine)
        val loader = AssetLoader(engine, provider, EntityManager.get())
        val resources = ResourceLoader(engine)
        val lights = IntArray(2) { EntityManager.get().create() }
        private var fallbackSurface: Surface? = null
        private var vpW = 0
        private var vpH = 0

        init {
            view.scene = scene
            view.camera = camera
            view.blendMode = com.google.android.filament.View.BlendMode.TRANSLUCENT
            view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(engine)
            view.antiAliasing = com.google.android.filament.View.AntiAliasing.NONE
            view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply {
                enabled = true
                sampleCount = 4
            }
            view.dithering = com.google.android.filament.View.Dithering.NONE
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
                    swap?.let { engine.destroySwapChain(it) }
                    swap = engine.createSwapChain(surface, ui.swapChainFlags)
                    syncSize(texture.width, texture.height)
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
                    val w = if (width > 0) width else texture.width
                    val h = if (height > 0) height else texture.height
                    if (w > 0 && h > 0) {
                        vpW = w
                        vpH = h
                        view.viewport = Viewport(0, 0, w, h)
                    }
                }
            }
            if (texture.width > 0 && texture.height > 0) {
                ui.setDesiredSize(texture.width, texture.height)
            }
            ui.attachTo(texture)
            syncSize(texture.width, texture.height)
        }

        fun syncSize(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            if (vpW != w || vpH != h) {
                vpW = w
                vpH = h
                view.viewport = Viewport(0, 0, w, h)
                ui.setDesiredSize(w, h)
            }
        }

        fun load(buf: ByteBuffer, name: String): ChibiGlbHelper.Model? {
            val asset = loader.createAsset(buf) ?: return null
            resources.loadResources(asset)
            asset.releaseSourceData()
            scene.addEntities(asset.entities)
            return ChibiGlbHelper.Model(engine, asset, name)
        }

        fun unload(m: ChibiGlbHelper.Model) {
            scene.removeEntities(m.asset.entities)
            loader.destroyAsset(m.asset)
        }

        fun draw(nanos: Long, wDp: Float, hDp: Float) {
            if (swap == null && texture.isAvailable) {
                texture.surfaceTexture?.let { st ->
                    fallbackSurface?.release()
                    val surf = Surface(st)
                    fallbackSurface = surf
                    swap = engine.createSwapChain(surf, ui.swapChainFlags)
                }
            }
            val s = swap ?: return
            syncSize(texture.width, texture.height)
            if (vpW <= 0 || vpH <= 0) return
            camera.setProjection(Camera.Projection.ORTHO, 0.0, wDp.toDouble(), -hDp.toDouble(), 0.0, 1.0, 10000.0)
            if (renderer.beginFrame(s, nanos)) {
                renderer.render(view)
                renderer.endFrame()
                texture.invalidate()
            }
        }

        fun destroy() {
            ui.detach()
            fallbackSurface?.release()
            fallbackSurface = null
            swap?.let { engine.destroySwapChain(it) }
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

    companion object {
        private const val TAG = "ChibiOverlayService"
        private const val CHANNEL_ID = "blueos_chibi_overlay"
        private const val NOTIF_ID = 1090
        private const val ACTION_STOP = "com.rizqing.blueoschibi.STOP_OVERLAY"

        private const val IDLE = 0
        private const val WALK = 1
        private const val REACT = 4
        private const val TAP = 6
        private const val HELD = 7
        private const val DROP = 8
        private const val HALF_PI = (Math.PI / 2).toFloat()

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

private fun ChibiPrefs.loadFromAppContextPlaceholder() = com.rizqing.blueoschibi.data.ChibiConfig()
