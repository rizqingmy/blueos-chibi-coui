package com.rizqing.blueoschibi.chibi

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Emotes, patting hand, gift drag preview, and speech bubbles rendered over the 3D chibis.
 * Adapted from BlueOSChibiFx (https://github.com/m89wppy/BlueOS).
 */
class ChibiFxView(context: Context) : View(context) {

    private val dp = context.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val oval = RectF()
    private val box = RectF()
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12.5f * context.resources.displayMetrics.scaledDensity
    }

    private class Emote(val kind: Int, val at: Long, val pos: () -> Pair<Float, Float>)
    private class Speech(
        val layout: StaticLayout,
        val at: Long,
        val until: Long,
        val pos: () -> Pair<Float, Float>,
    )

    private val placedRects = ArrayList<RectF>(6)
    private val rectPool = Array(6) { RectF() }
    private var originXDp = 0f
    private var originYDp = 0f
    var topSafeMarginDp = 8f

    fun setOriginOffsetDp(ox: Float, oy: Float) {
        originXDp = ox
        originYDp = oy
    }

    private val emotes = ArrayList<Emote>()
    private val speech = ArrayList<Speech>()
    private var lastSpeakAt = 0L
    private var handX = -1f
    private var handY = -1f
    private var ghostKind = -1
    private var ghostX = 0f
    private var ghostY = 0f

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }

    fun emote(kind: Int, pos: () -> Pair<Float, Float>) {
        emotes += Emote(kind, SystemClock.uptimeMillis(), pos)
        invalidate()
    }

    fun speak(text: String, force: Boolean = false, pos: () -> Pair<Float, Float>) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastSpeakAt < 2500L && speech.any { it.pos === pos }) {
            return
        }
        lastSpeakAt = now
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        words.color = if (dark) 0xFFF3F6FF.toInt() else 0xFF16233A.toInt()
        bubble.color = if (dark) 0xEB222A3B.toInt() else 0xF5FFFFFF.toInt()
        val maxW = (176 * dp).toInt().coerceAtLeast(80)
        val w = min(maxW, words.measureText(text).toInt() + 2)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, words, w)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(3)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        // Strictly limit each chibi to ONE active speech bubble at a time
        speech.removeAll { it.pos === pos }
        speech += Speech(layout, now, now + (2200L + 55L * text.length).coerceAtMost(6500L), pos)
        invalidate()
    }

    fun hand(x: Float, y: Float) {
        handX = x
        handY = y
        invalidate()
    }

    fun ghost(kind: Int, x: Float, y: Float) {
        ghostKind = kind
        ghostX = x
        ghostY = y
        invalidate()
    }

    fun clearAll() {
        emotes.clear()
        speech.clear()
        handX = -1f
        ghostKind = -1
        invalidate()
    }

    fun step(now: Long) {
        emotes.removeAll { now - it.at > LIFE }
        speech.removeAll { now > it.until }
        if (emotes.isNotEmpty() || speech.isNotEmpty() || handX >= 0 || ghostKind >= 0) {
            invalidate()
        }
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        emotes.removeAll { now - it.at > LIFE }
        speech.removeAll { now > it.until }

        placedRects.clear()
        for (i in 0 until speech.size) {
            drawSpeech(c, speech[i], now)
        }
        for (i in 0 until emotes.size) {
            val e = emotes[i]
            val (x, y) = e.pos()
            val k = min(1f, (now - e.at) / 350f)
            val s = (0.2f + 0.8f * (1 - (1 - k) * (1 - k))) * 20 * dp
            val a = if (now - e.at > LIFE - 300) ((LIFE - (now - e.at)) / 300f).coerceIn(0f, 1f) else 1f
            // Offset emote to the top-right of the chibi's head so it never collides with centered speech bubbles
            val lx = x - originXDp
            val ly = y - originYDp
            val ex = ((lx + 28f) * dp).coerceIn(s + 4f * dp, max(s + 4f * dp, width - s - 4f * dp))
            val ey = ((ly - 6f) * dp).coerceAtLeast(s + 4f * dp)
            drawEmote(c, e.kind, ex, ey, s, a)
        }
        if (handX >= 0) drawHand(c, handX * dp, (handY - 10) * dp, 24 * dp)
        if (ghostKind >= 0) {
            drawGift(c, ghostKind, ghostX * dp, ghostY * dp, 30 * dp, fill, path)
        }
        if (emotes.isNotEmpty() || speech.isNotEmpty()) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawSpeech(c: Canvas, s: Speech, now: Long) {
        val (hx, hy) = s.pos()
        val ax = (hx - originXDp) * dp
        val ay = (hy - originYDp) * dp
        val fadeIn = min(1f, (now - s.at) / 180f)
        val fadeOut = ((s.until - now) / 250f).coerceIn(0f, 1f)
        val a = min(fadeIn, fadeOut)
        if (a <= 0f) return
        val pad = 9 * dp
        val tail = 6 * dp
        val bw = s.layout.width + 2 * pad
        val bh = s.layout.height + 1.4f * pad
        val minMargin = 8 * dp
        val minTop = max(8f, topSafeMarginDp) * dp
        val left = (ax - bw / 2f).coerceIn(minMargin, max(minMargin, width - bw - minMargin))
        var top = (ay - tail - bh).coerceAtLeast(minTop)

        // Prevent multiple speech bubbles from stacking on top of each other
        val gap = 6 * dp
        for (attempt in 0 until placedRects.size) {
            var bumped = false
            for (r in placedRects) {
                if (left < r.right + gap && left + bw + gap > r.left &&
                    top < r.bottom + gap && top + bh + gap > r.top
                ) {
                    top = (r.top - bh - gap).coerceAtLeast(minTop)
                    bumped = true
                }
            }
            if (!bumped) break
        }
        if (placedRects.size < rectPool.size) {
            val slot = rectPool[placedRects.size]
            slot.set(left, top, left + bw, top + bh)
            placedRects.add(slot)
        }

        val al = (a * 255).toInt()

        bubble.alpha = al
        bubble.setShadowLayer(4 * dp, 0f, 2 * dp, Color.argb((al * 0.25f).toInt(), 0, 0, 0))
        box.set(left, top, left + bw, top + bh)
        c.drawRoundRect(box, 14 * dp, 14 * dp, bubble)
        bubble.clearShadowLayer()

        c.save()
        c.translate(left + pad, top + 0.7f * pad)
        words.alpha = al
        s.layout.draw(c)
        c.restore()
    }

    private fun drawEmote(c: Canvas, kind: Int, cx: Float, cy: Float, r: Float, alpha: Float) {
        val al = (alpha * 255).toInt()
        fill.color = Color.WHITE
        fill.alpha = al
        fill.setShadowLayer(3 * dp, 0f, 1 * dp, Color.argb((al * 0.35f).toInt(), 0, 0, 0))
        c.drawCircle(cx, cy, r, fill)
        fill.clearShadowLayer()

        val u = r / 20f
        path.reset()
        when (kind) {
            0 -> { // Heart
                fill.color = 0xFFFF5C8A.toInt()
                path.moveTo(cx, cy + 11 * u)
                path.cubicTo(cx - 10 * u, cy + 5 * u, cx - 10 * u, cy - 7 * u, cx - 4.4f * u, cy - 7 * u)
                path.cubicTo(cx - 2 * u, cy - 7 * u, cx, cy - 5.6f * u, cx, cy - 3.6f * u)
                path.cubicTo(cx, cy - 5.6f * u, cx + 2 * u, cy - 7 * u, cx + 4.4f * u, cy - 7 * u)
                path.cubicTo(cx + 10 * u, cy - 7 * u, cx + 10 * u, cy + 5 * u, cx, cy + 11 * u)
            }
            1 -> { // Music Note
                fill.color = 0xFF128AFA.toInt()
                fill.alpha = al
                c.drawCircle(cx - 5 * u, cy + 7 * u, 3.6f * u, fill)
                c.drawCircle(cx + 5 * u, cy + 4.5f * u, 3.6f * u, fill)
                path.addRect(cx - 2.4f * u, cy - 9 * u, cx - 0.6f * u, cy + 7 * u, Path.Direction.CW)
                path.addRect(cx + 7.6f * u, cy - 11 * u, cx + 9.4f * u, cy + 4.5f * u, Path.Direction.CW)
                path.moveTo(cx - 2.4f * u, cy - 9 * u)
                path.lineTo(cx + 9.4f * u, cy - 12 * u)
                path.lineTo(cx + 9.4f * u, cy - 9 * u)
                path.lineTo(cx - 2.4f * u, cy - 6 * u)
                path.close()
            }
            2 -> { // Exclamation
                fill.color = 0xFFFF9F1C.toInt()
                oval.set(cx - 2.5f * u, cy - 12 * u, cx + 2.5f * u, cy + 4 * u)
                path.addRoundRect(oval, 2.5f * u, 2.5f * u, Path.Direction.CW)
                path.addCircle(cx, cy + 10 * u, 3 * u, Path.Direction.CW)
            }
            else -> { // Sweat Drop
                fill.color = 0xFF5EC8FF.toInt()
                path.moveTo(cx, cy - 12 * u)
                path.cubicTo(cx + 4 * u, cy - 6 * u, cx + 7 * u, cy - 2 * u, cx + 7 * u, cy + 2 * u)
                path.cubicTo(cx + 7 * u, cy + 6 * u, cx + 4 * u, cy + 9 * u, cx, cy + 9 * u)
                path.cubicTo(cx - 4 * u, cy + 9 * u, cx - 7 * u, cy + 6 * u, cx - 7 * u, cy + 2 * u)
                path.cubicTo(cx - 7 * u, cy - 2 * u, cx - 4 * u, cy - 6 * u, cx, cy - 12 * u)
            }
        }
        fill.alpha = al
        c.drawPath(path, fill)
    }

    private fun drawHand(c: Canvas, cx: Float, cy: Float, size: Float) {
        val u = size / 24f
        path.reset()
        oval.set(cx - 9 * u, cy - 2 * u, cx + 9 * u, cy + 14 * u)
        path.addRoundRect(oval, 7 * u, 7 * u, Path.Direction.CW)
        for (i in 0 until 4) {
            val fx = cx - 7.5f * u + i * 5 * u
            oval.set(fx - 2.2f * u, cy - 12 * u + (if (i == 0 || i == 3) 3 * u else 0f), fx + 2.2f * u, cy + 2 * u)
            path.addRoundRect(oval, 2.2f * u, 2.2f * u, Path.Direction.CW)
        }
        oval.set(cx + 7 * u, cy + 1 * u, cx + 15 * u, cy + 6 * u)
        path.addRoundRect(oval, 2.5f * u, 2.5f * u, Path.Direction.CW)
        fill.color = Color.WHITE
        fill.alpha = 255
        c.drawPath(path, fill)
        line.color = 0xFF16233A.toInt()
        line.strokeWidth = 1.6f * u
        c.drawPath(path, line)
    }

    companion object {
        const val EMOTE_HEART = 0
        const val EMOTE_NOTE = 1
        const val EMOTE_WOW = 2
        const val EMOTE_SWEAT = 3
        private const val LIFE = 1800L

        fun drawGift(c: Canvas, kind: Int, cx: Float, cy: Float, size: Float, p: Paint, path: Path) {
            val u = size / 48f
            val x0 = cx - 24 * u
            val y0 = cy - 24 * u
            fun x(v: Float) = x0 + v * u
            fun y(v: Float) = y0 + v * u
            p.style = Paint.Style.FILL
            p.alpha = 255
            when (kind) {
                0 -> {
                    p.color = 0xFFFFE1C2.toInt(); c.drawRoundRect(x(8f), y(26f), x(40f), y(42f), 2 * u, 2 * u, p)
                    p.color = 0xFFFF7AA2.toInt(); c.drawRect(x(8f), y(26f), x(40f), y(31f), p)
                    p.color = Color.WHITE; c.drawRoundRect(x(22f), y(12f), x(26f), y(24f), 2 * u, 2 * u, p)
                    p.color = 0xFFFFC23D.toInt(); c.drawOval(x(21.5f), y(5f), x(26.5f), y(11.5f), p)
                }
                1 -> {
                    p.color = 0xFF3DB06B.toInt(); c.drawRect(x(23f), y(26f), x(25f), y(43f), p)
                    p.color = 0xFFFFB3CF.toInt()
                    for ((dx, dy) in listOf(24f to 12f, 31.5f to 18f, 28.5f to 27f, 19.5f to 27f, 16.5f to 18f)) {
                        c.drawCircle(x(dx), y(dy), 6 * u, p)
                    }
                    p.color = 0xFFFFD34D.toInt(); c.drawCircle(x(24f), y(20f), 4.5f * u, p)
                }
                else -> {
                    p.color = 0xFF5EC8FF.toInt(); c.drawRoundRect(x(8f), y(20f), x(40f), y(42f), 3 * u, 3 * u, p)
                    p.color = 0xFF128AFA.toInt(); c.drawRoundRect(x(6f), y(14f), x(42f), y(22f), 3 * u, 3 * u, p)
                    p.color = 0xFFFFD34D.toInt(); c.drawRect(x(21f), y(14f), x(27f), y(42f), p)
                    path.reset()
                    path.moveTo(x(24f), y(14f))
                    path.cubicTo(x(21f), y(8f), x(13f), y(7f), x(14f), y(12f))
                    path.cubicTo(x(15f), y(16f), x(24f), y(14f), x(24f), y(14f))
                    path.moveTo(x(24f), y(14f))
                    path.cubicTo(x(27f), y(8f), x(35f), y(7f), x(34f), y(12f))
                    path.cubicTo(x(33f), y(16f), x(24f), y(14f), x(24f), y(14f))
                    c.drawPath(path, p)
                }
            }
        }
    }
}
