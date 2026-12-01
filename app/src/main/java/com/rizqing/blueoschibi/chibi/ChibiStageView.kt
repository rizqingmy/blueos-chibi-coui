package com.rizqing.blueoschibi.chibi

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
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
 * Interactive 3D Chibi Stage powered by Google Filament + gltfio,
 * reproducing BlueOS's home-screen chibi behavior in a standalone non-rooted view.
 */
@SuppressLint("ClickableViewAccessibility")
class ChibiStageView(context: Context) : FrameLayout(context) {

    data class Plat(val l: Float, val r: Float, val top: Float, val ground: Boolean = false) {
        override fun equals(other: Any?) =
            other is Plat && abs(other.l - l) < 1f && abs(other.r - r) < 1f && abs(other.top - top) < 1f

        override fun hashCode() = 0
    }

    private val density = context.resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val audio = ChibiAudio(context)

    private val texture = TextureView(context).apply {
        isOpaque = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val fx = ChibiFxView(context)

    private var gl: Gl? = null
    private val chibis = ArrayList<Chibi>()
    private var loadedSig = ""
    private var running = false
    private var destroyed = false
    private var lastFrame = 0L
    private var lastDraw = 0L
    private var nextAutoTalk = 0L

    private var cfg = ChibiPrefs.load(context)
    private val plats = ArrayList<Plat>()
    private var ground = Plat(12f, 380f, 360f, true)
    private var customPlats: List<Plat>? = null
    private var screenW = 390f
    private var screenH = 440f

    private var onStatsChanged: ((Int, String) -> Unit)? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        main.post {
            if (!destroyed) {
                cfg = ChibiPrefs.load(context)
                chibis.forEach { it.fit(cfg.sizeDp.toFloat()) }
                reload()
            }
        }
    }

    init {
        addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(fx, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        ChibiPrefs.registerListener(context, prefListener)
        reload()
    }

    fun setOnStatsListener(listener: (count: Int, summary: String) -> Unit) {
        onStatsChanged = listener
        notifyStats()
    }

    fun setStagePlatforms(platforms: List<Plat>) {
        customPlats = platforms
        updateEdges()
    }

    fun triggerGift(kind: Int) {
        if (chibis.isEmpty()) return
        val emo = when (kind) {
            0 -> ChibiFxView.EMOTE_HEART
            1 -> ChibiFxView.EMOTE_NOTE
            else -> ChibiFxView.EMOTE_HEART
        }
        val line = when (kind) {
            0 -> "Mmm, strawberry cake! Thank you!"
            1 -> "These flowers are so pretty~"
            else -> "A gift box?! Yay!"
        }
        chibis.forEach { c ->
            c.gifted(emo)
            if (cfg.speech) fx.speak(line) { c.speechAnchor() }
        }
        audio.playRandomVoice(cfg.soundMode)
        wake()
    }

    fun triggerHopAll() {
        chibis.forEach { it.forceHop() }
        wake()
    }

    fun triggerPatAll() {
        chibis.forEach {
            it.gifted(ChibiFxView.EMOTE_HEART)
            if (cfg.speech) fx.speak(CUTE_LINES.random()) { it.speechAnchor() }
        }
        audio.playPick(cfg.soundMode)
        wake()
    }

    fun reloadNow() {
        loadedSig = ""
        cfg = ChibiPrefs.load(context)
        reload()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        destroyed = false
        wake()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            updateEdges()
            gl?.syncSize(w, h)
            wake()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        running = false
    }

    fun dispose() {
        destroyed = true
        running = false
        main.removeCallbacksAndMessages(null)
        ChibiPrefs.unregisterListener(context, prefListener)
        clear()
        gl?.destroy()
        gl = null
        audio.release()
        io.shutdownNow()
    }

    private fun notifyStats() {
        val names = chibis.joinToString(", ") { it.m.name }.ifBlank { "No active model" }
        onStatsChanged?.invoke(chibis.size, names)
    }

    private fun reload() {
        if (destroyed) return
        val models = ChibiPrefs.listModels(context).filter { it.enabled }
        val sig = models.joinToString("|") { "${it.id}:${it.sizeBytes}:${it.file?.lastModified() ?: 0L}" } +
            "|cel=${cfg.unlitCel}"
        if (sig == loadedSig) return
        loadedSig = sig
        clear()
        if (models.isEmpty()) {
            releaseGl()
            notifyStats()
            return
        }
        io.execute {
            val loadedBytes = models.mapNotNull { entry ->
                try {
                    val raw = if (entry.file != null) {
                        entry.file.readBytes()
                    } else {
                        context.assets.open("sample_chibi.glb").use { it.readBytes() }
                    }
                    val buf = ChibiGlbHelper.glbForLoading(raw, unlit = cfg.unlitCel)
                    entry.displayName to buf
                } catch (e: Exception) {
                    Log.w(TAG, "Failed reading ${entry.displayName}", e)
                    null
                }
            }
            main.post {
                if (destroyed || sig != loadedSig) return@post
                val g = gl ?: Gl().also { gl = it }
                updateEdges()
                for ((name, buf) in loadedBytes) {
                    g.load(buf, name)?.let { model ->
                        val c = Chibi(model, chibis.size)
                        c.fit(cfg.sizeDp.toFloat())
                        c.place()
                        chibis += c
                    }
                }
                notifyStats()
                wake()
            }
        }
    }

    private fun clear() {
        chibis.forEach { gl?.unload(it.m) }
        chibis.clear()
        fx.clearAll()
    }

    private fun releaseGl() {
        running = false
        gl?.destroy()
        gl = null
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            if (!running || destroyed) return
            if (!texture.isAvailable || width == 0 || height == 0) {
                main.postDelayed({ if (!destroyed) wake() }, 250)
                running = false
                return
            }
            Choreographer.getInstance().postFrameCallback(this)
            val now = SystemClock.uptimeMillis()
            val busy = press?.taken == true || chibis.any { it.busy() }
            val fps = if (busy) 60 else cfg.idleFps.coerceIn(15, 60)
            if (now - lastDraw < 1000 / fps - 2) return
            val dt = ((now - lastFrame).coerceIn(1, 100)) / 1000f
            lastFrame = now
            lastDraw = now

            updateEdges()
            chibis.forEach { it.update(dt, now) }
            gl?.draw(nanos, screenW, screenH)
            fx.step(now)

            if (cfg.speech && now > nextAutoTalk && chibis.isNotEmpty()) {
                nextAutoTalk = now + 9000L + (Math.random() * 8000L).toLong()
                val speaker = chibis.filter { !it.busy() }.randomOrNull()
                if (speaker != null) {
                    fx.speak(CUTE_LINES.random()) { speaker.speechAnchor() }
                }
            }
        }
    }

    private fun wake() {
        if (running || destroyed || chibis.isEmpty()) return
        running = true
        lastFrame = SystemClock.uptimeMillis()
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun updateEdges() {
        if (width <= 0 || height <= 0) return
        screenW = width / density
        screenH = height / density
        plats.clear()

        val custom = customPlats
        if (!custom.isNullOrEmpty()) {
            plats.addAll(custom)
            ground = custom.lastOrNull { it.ground } ?: Plat(12f, max(60f, screenW - 12f), screenH - 16f, true)
            if (ground !in plats) plats += ground
        } else {
            val midY = screenH * 0.44f
            val highY = screenH * 0.25f
            if (screenW > 220f) {
                plats += Plat(20f, screenW * 0.48f, highY)
                plats += Plat(screenW * 0.50f, screenW - 20f, midY)
            }
            ground = Plat(12f, max(60f, screenW - 12f), screenH - 18f, true)
            plats += ground
        }

        chibis.forEach { c ->
            if (c.plat !in plats && c.state !in FLYING) {
                c.fallFrom(c.x, c.y)
            }
        }
    }

    private fun landing(x: Float, y: Float): Plat =
        plats.filter { x >= it.l + 4f && x <= it.r - 4f && it.top >= y - 6f }
            .minByOrNull { it.top } ?: ground

    // ------------------------------------------------------------------ Touch

    private class Press(val c: Chibi, val x: Float, val y: Float, val t: Long, val onHead: Boolean) {
        var taken = false
        var patting = false
        var held = false
    }

    private var press: Press? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop / density
    private val hold = Runnable {
        press?.let { p ->
            if (!p.taken) {
                p.taken = true
                p.held = true
                p.c.pickUp()
            }
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (chibis.isEmpty()) return super.onTouchEvent(ev)
        val x = ev.x / density
        val y = ev.y / density
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                press = null
                val c = chibis.filter { it.hit(x, y) }.maxByOrNull { it.y } ?: return false
                parent?.requestDisallowInterceptTouchEvent(true)
                val onHead = cfg.pat && y < c.headY() + c.h * 0.28f && c.state !in FLYING
                press = Press(c, x, y, SystemClock.uptimeMillis(), onHead)
                main.postDelayed(hold, 340)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val p = press ?: return false
                if (p.taken) {
                    if (p.patting) {
                        p.c.stroke(x)
                        fx.hand(x, y)
                    } else if (p.held) {
                        p.c.drag(x, y)
                    }
                    return true
                }
                val moved = hypot(x - p.x, y - p.y)
                if (p.onHead && moved > 3f) {
                    main.removeCallbacks(hold)
                    p.taken = true
                    p.patting = true
                    p.c.stroke(x)
                    fx.hand(x, y)
                    return true
                }
                if (moved > max(14f, slop)) {
                    main.removeCallbacks(hold)
                    p.taken = true
                    p.held = true
                    p.c.pickUp()
                    p.c.drag(x, y)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val p = press ?: return false
                press = null
                main.removeCallbacks(hold)
                val up = ev.actionMasked == MotionEvent.ACTION_UP
                if (p.patting) {
                    p.c.endPat()
                    fx.hand(-1f, -1f)
                    return true
                }
                if (p.held) {
                    p.c.letGo()
                    return true
                }
                if (up && SystemClock.uptimeMillis() - p.t < 360 && hypot(x - p.x, y - p.y) < 14f) {
                    p.c.tapped()
                    return true
                }
                return true
            }
        }
        return false
    }

    // ------------------------------------------------------------------ Chibi Actor

    private inner class Chibi(val m: ChibiGlbHelper.Model, val index: Int) {
        var x = 0f
        var y = 0f
        var plat: Plat = ground
        var state = IDLE
        var h = 124f
        var w = 54f
        private var until = 0L
        private var start = 0L
        private var sitFor = 0L
        private var face = 0f
        private var turn = 0f
        private var tx = 0f
        private var hx0 = 0f
        private var hy0 = 0f
        private var hx1 = 0f
        private var arc = 0f
        private var dur = 1f
        private var vy = 0f

        private var clip = -1
        private var clipT = 0f
        private var once = false
        private var prevClip = -1
        private var prevT = 0f
        private var fade = 1f

        private var patOn = false
        private var patAmt = 0f
        private var patOff = 0f
        private var patOffNow = 0f
        private var bob = 0f
        private var strokes = 0
        private var dir = 0f
        private var lastX = 0f
        private var heartAt = 0L

        private var dragX = 0f
        private var dragY = 0f

        fun fit(size: Float) {
            h = size
            w = m.widthPerHeight * size
        }

        fun place() {
            plat = (plats.filter { !it.ground }.ifEmpty { listOf(ground) }).random()
            val span = max(1f, plat.r - plat.l - 60f)
            x = plat.l + 30f + Math.random().toFloat() * span
            y = plat.top
            idle(SystemClock.uptimeMillis(), 800L + (Math.random() * 2000).toLong())
        }

        fun busy() = state in BUSY || patOn || patAmt > 0.05f || fade < 1f

        fun hit(px: Float, py: Float): Boolean {
            val hw = max(w, h * 0.48f) * 0.68f
            val bottom = y + if (state == SIT) h * (cfg.sitDepthPct / 100f) else 0f
            return px > x - hw && px < x + hw && py > bottom - h * 1.08f && py < bottom + 14f
        }

        fun headY(): Float = m.headScreenY() ?: (y - h * 0.85f)
        fun speechAnchor(): Pair<Float, Float> = (m.headScreenX() ?: x) to (headY() - h * 0.14f)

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

        fun idle(now: Long, wait: Long = 2000L + (Math.random() * 3200).toLong()) {
            state = IDLE
            play(m.idle, true)
            until = now + wait
        }

        private fun margin() = max(w * 0.5f, 16f) + 6f

        fun forceHop() {
            val now = SystemClock.uptimeMillis()
            val mg = margin()
            val other = plats.filter { it != plat }.randomOrNull() ?: plat
            val t = (other.l + mg + Math.random().toFloat() * max(1f, other.r - other.l - 2 * mg))
            val d = hypot(t - x, (other.top - y) * 1.3f)
            state = HOP
            start = now
            hx0 = x
            hy0 = y
            hx1 = t
            plat = other
            arc = max(0f, hy0 - other.top) + max(36f, h * 0.38f)
            dur = 450f + d * 1.05f
            face = if (abs(t - x) < 1f) 0f else sign(t - x) * HALF_PI
            audio.playHop(cfg.soundMode)
            play(if (m.hop >= 0) m.hop else m.walk, m.hop < 0)
        }

        private fun next(now: Long) {
            val r = Math.random()
            val mg = margin()
            if (cfg.sit && !plat.ground && r < 0.25) {
                state = SIT
                start = now
                sitFor = 5000L + (Math.random() * 7000).toLong()
                face = 0f
                x = x.coerceIn(plat.l + mg, max(plat.l + mg, plat.r - mg))
                play(m.sit.takeIf { it >= 0 } ?: m.idle, true)
                return
            }
            if (cfg.walk && r < 0.55) {
                val near = plats.filter { it != plat }.map { p ->
                    val t = (x + ((Math.random() - 0.5) * 140).toFloat())
                        .coerceIn(p.l + mg, max(p.l + mg, p.r - mg))
                    Triple(p, t, hypot(t - x, (p.top - y) * 1.3f))
                }.sortedBy { it.third }.take(3)
                if (near.isNotEmpty()) {
                    val (p, t, d) = near.random()
                    state = HOP
                    start = now
                    hx0 = x
                    hy0 = y
                    hx1 = t
                    plat = p
                    arc = max(0f, hy0 - p.top) + max(32f, h * 0.36f)
                    dur = 450f + d * 1.1f
                    face = if (abs(t - x) < 1f) 0f else sign(t - x) * HALF_PI
                    audio.playHop(cfg.soundMode)
                    play(if (m.hop >= 0) m.hop else m.walk, m.hop < 0)
                    return
                }
            }
            if (cfg.acts && m.acts.isNotEmpty() && r < 0.72) {
                state = ACT
                start = now
                face = 0f
                play(m.acts.random(), false)
                return
            }
            if (cfg.walk) {
                state = WALK
                tx = plat.l + mg + Math.random().toFloat() * max(0f, plat.r - plat.l - 2 * mg)
                play(m.walk, true)
                return
            }
            until = now + 3500L
        }

        fun fallFrom(px: Float, py: Float) {
            plat = landing(px, py)
            val mg = margin()
            x = px.coerceIn(plat.l + mg, max(plat.l + mg, plat.r - mg))
            y = py
            state = DROP
            vy = 0f
            play(m.idle, true)
        }

        fun pickUp() {
            state = HELD
            face = 0f
            dragX = x
            dragY = y - h * 0.55f
            play(if (m.pick >= 0) m.pick else m.idle, true)
            fx.emote(ChibiFxView.EMOTE_WOW) { speechAnchor() }
            audio.playPick(cfg.soundMode)
            wake()
        }

        fun drag(px: Float, py: Float) {
            dragX = px
            dragY = py
        }

        fun letGo() {
            fallFrom(x, y)
        }

        fun tapped() {
            if (state == HELD || state == TAP) return
            if (m.tap < 0) {
                gifted(ChibiFxView.EMOTE_NOTE)
                return
            }
            state = TAP
            start = SystemClock.uptimeMillis()
            face = 0f
            play(m.tap, false)
            fx.emote(ChibiFxView.EMOTE_WOW) { speechAnchor() }
            if (cfg.speech) fx.speak(TAP_LINES.random()) { speechAnchor() }
            audio.playRandomVoice(cfg.soundMode)
            wake()
        }

        fun gifted(emo: Int = ChibiFxView.EMOTE_HEART) {
            if (state == HELD) return
            state = REACT
            start = SystemClock.uptimeMillis()
            face = 0f
            play(if (m.react >= 0) m.react else m.idle, m.react < 0)
            fx.emote(emo) { speechAnchor() }
            wake()
        }

        fun stroke(px: Float) {
            val now = SystemClock.uptimeMillis()
            if (!patOn) {
                patOn = true
                strokes = 0
                dir = 0f
                lastX = px
                if (state == WALK || state == REACT || state == ACT) idle(now, Long.MAX_VALUE / 4)
                face = 0f
            }
            patOff = ((px - x) / (h * 0.28f)).coerceIn(-1f, 1f)
            val d = sign(px - lastX)
            if (d != 0f && d != dir && abs(px - lastX) > 2f) {
                dir = d
                strokes++
                bob = 1f
            }
            lastX = px
            if (strokes >= 2 && now - heartAt > 1000L) {
                heartAt = now
                fx.emote(ChibiFxView.EMOTE_HEART) { speechAnchor() }
            }
            wake()
        }

        fun endPat() {
            if (!patOn) return
            patOn = false
            patOff = 0f
            if (state == IDLE) until = SystemClock.uptimeMillis() + 2200L
            if (strokes >= 3) {
                fx.emote(ChibiFxView.EMOTE_NOTE) { speechAnchor() }
                if (cfg.speech) fx.speak("Hehe~ that feels nice, Sensei!") { speechAnchor() }
                audio.playRandomVoice(cfg.soundMode)
            }
        }

        fun update(dt: Float, now: Long) {
            when (state) {
                HELD -> {
                    x += (dragX - x) * min(1f, dt * 18f)
                    y += (dragY + h * 0.55f - y) * min(1f, dt * 18f)
                }
                DROP -> {
                    vy += 2600f * dt
                    y += vy * dt
                    if (y >= plat.top) {
                        y = plat.top
                        idle(now, 2200L)
                        fx.emote(ChibiFxView.EMOTE_SWEAT) { speechAnchor() }
                        audio.playLand(cfg.soundMode)
                    }
                }
                WALK -> {
                    val dx = tx - x
                    if (abs(dx) < 1.5f) {
                        idle(now)
                    } else {
                        x += sign(dx) * min(abs(dx), h * 0.5f * dt)
                        face = sign(dx) * HALF_PI
                    }
                    y = plat.top
                }
                HOP -> {
                    val k = min(1f, (now - start) / dur)
                    x = hx0 + (hx1 - hx0) * k
                    y = hy0 + (plat.top - hy0) * k - arc * 4f * k * (1f - k)
                    if (k >= 1f) {
                        y = plat.top
                        idle(now, 1500L + (Math.random() * 2800).toLong())
                        audio.playLand(cfg.soundMode)
                    }
                }
                SIT -> if (now > start + sitFor) {
                    idle(now)
                    if (Math.random() < 0.5) fx.emote(ChibiFxView.EMOTE_NOTE) { speechAnchor() }
                }
                TAP -> if (now > start + m.duration(m.tap) * 1000f + 1200f) {
                    idle(now)
                    fx.emote(ChibiFxView.EMOTE_SWEAT) { speechAnchor() }
                }
                REACT, ACT -> if (now > start + min(m.duration(clip) * 1000f, if (state == ACT) 8000f else 5000f)) {
                    idle(now)
                }
                IDLE -> if (now > until && !patOn && patAmt < 0.05f) next(now)
            }

            val want = if (state == WALK || state == HOP) face else 0f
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
            val sitDrop = if (state == SIT) h * (cfg.sitDepthPct / 100f) else 0f

            m.pose(
                clip = clip,
                t = t,
                prev = prevClip.takeIf { fade < 1f } ?: -1,
                prevT = prevT % m.duration(prevClip).coerceAtLeast(0.05f),
                fade = fade,
                pitch = pitch,
                roll = roll,
                px = x,
                py = -(y + sitDrop),
                pz = y,
                tilt = TILT,
                turn = turn,
                sizeDp = h,
                squash = sq,
            )
        }
    }

    // ------------------------------------------------------------------ Filament Engine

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
            val asset = loader.createAsset(buf) ?: run {
                Log.w(TAG, "Invalid glb: $name")
                return null
            }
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
        private const val TAG = "ChibiStageView"
        private const val IDLE = 0
        private const val WALK = 1
        private const val HOP = 2
        private const val SIT = 3
        private const val REACT = 4
        private const val ACT = 5
        private const val TAP = 6
        private const val HELD = 7
        private const val DROP = 8
        private val BUSY = setOf(WALK, HOP, HELD, DROP)
        private val FLYING = setOf(HOP, HELD, DROP)
        private const val TILT = 0.30f
        private const val HALF_PI = (Math.PI / 2).toFloat()

        private val CUTE_LINES = listOf(
            "Everything looks super peaceful today!",
            "Need a quick break, Sensei?",
            "Try patting my head or dragging me around~",
            "BlueOS Chibi Companion standing by!",
            "Ready for today's tasks!",
        )

        private val TAP_LINES = listOf(
            "Wah! That startled me!",
            "Hey~ stop poking!",
            "Yes, yes, I'm listening!",
        )

        init {
            Filament.init()
            Gltfio.init()
        }
    }
}
