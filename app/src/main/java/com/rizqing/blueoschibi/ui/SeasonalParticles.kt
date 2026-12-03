package com.rizqing.blueoschibi.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.rizqing.blueoschibi.data.resolveActiveSeason
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight, zero-allocation Compose Canvas particle overlay for the Stage screen.
 * Supports Winter (Snow), Spring (Sakura Petals), Summer (Fireflies), and Autumn (Leaves).
 */
@Composable
fun SeasonalAtmosphereOverlay(
    seasonMode: Int,
    modifier: Modifier = Modifier,
) {
    val activeSeason = remember(seasonMode) { resolveActiveSeason(seasonMode) }
    if (activeSeason == 0) return

    val count = if (activeSeason == 3) 28 else 38
    val state = remember(activeSeason) { ParticlePool(count, activeSeason) }
    var frameTick by remember(activeSeason) { mutableLongStateOf(0L) }

    LaunchedEffect(activeSeason) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) {
                    0.016f
                } else {
                    ((nanos - lastNanos).coerceIn(1_000_000L, 50_000_000L)) / 1_000_000_000f
                }
                lastNanos = nanos
                state.step(dt)
                frameTick = nanos
            }
        }
    }

    Canvas(modifier = modifier) {
        // Read frameTick so Compose invalidates only the draw phase
        val tick = frameTick
        if (tick == -1L) return@Canvas
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        for (i in 0 until state.count) {
            val px = state.x[i] * w
            val py = state.y[i] * h
            val sz = state.sizeDp[i].dp.toPx()
            val alpha = state.alpha[i]
            val drift = sin(state.phase[i].toDouble()).toFloat() * (10f * density)

            when (activeSeason) {
                1 -> { // Winter: Snow
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = sz * 0.5f,
                        center = Offset(px + drift, py),
                    )
                }
                2 -> { // Spring: Sakura Petals
                    val cx = px + drift * 1.4f
                    rotate(degrees = state.angle[i], pivot = Offset(cx, py)) {
                        drawOval(
                            color = Color(0xFFFFB7D5).copy(alpha = alpha),
                            topLeft = Offset(cx - sz * 0.65f, py - sz * 0.35f),
                            size = Size(sz * 1.3f, sz * 0.7f),
                        )
                    }
                }
                3 -> { // Summer: Glowing Fireflies
                    val glowAlpha = (alpha * (0.45f + 0.55f * ((sin(state.phase[i].toDouble() * 1.7) + 1.0) * 0.5).toFloat())).coerceIn(0.05f, 1f)
                    val cx = px + drift
                    drawCircle(
                        color = Color(0xFFD6FF6E).copy(alpha = glowAlpha * 0.25f),
                        radius = sz * 1.6f,
                        center = Offset(cx, py),
                    )
                    drawCircle(
                        color = Color(0xFFF3FF99).copy(alpha = glowAlpha),
                        radius = sz * 0.45f,
                        center = Offset(cx, py),
                    )
                }
                4 -> { // Autumn: Falling Leaves
                    val cx = px + drift * 1.6f
                    val leafColor = if (i % 3 == 0) {
                        Color(0xFFE56B38)
                    } else if (i % 3 == 1) {
                        Color(0xFFF2A638)
                    } else {
                        Color(0xFFD14B32)
                    }
                    rotate(degrees = state.angle[i], pivot = Offset(cx, py)) {
                        drawOval(
                            color = leafColor.copy(alpha = alpha),
                            topLeft = Offset(cx - sz * 0.7f, py - sz * 0.38f),
                            size = Size(sz * 1.4f, sz * 0.76f),
                        )
                    }
                }
            }
        }
    }
}

private class ParticlePool(val count: Int, private val season: Int) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val speedY = FloatArray(count)
    val phase = FloatArray(count)
    val phaseSpeed = FloatArray(count)
    val sizeDp = FloatArray(count)
    val alpha = FloatArray(count)
    val angle = FloatArray(count)
    val spin = FloatArray(count)

    init {
        val rng = Random(season * 1337 + 7)
        for (i in 0 until count) {
            x[i] = rng.nextFloat()
            y[i] = rng.nextFloat()
            speedY[i] = when (season) {
                1 -> 0.05f + rng.nextFloat() * 0.09f
                3 -> -(0.015f + rng.nextFloat() * 0.03f) // Fireflies float gently upward
                else -> 0.06f + rng.nextFloat() * 0.10f
            }
            phase[i] = rng.nextFloat() * (PI * 2.0).toFloat()
            phaseSpeed[i] = 0.8f + rng.nextFloat() * 1.6f
            sizeDp[i] = when (season) {
                1 -> 3.5f + rng.nextFloat() * 4.5f
                3 -> 4f + rng.nextFloat() * 4.5f
                else -> 6f + rng.nextFloat() * 5.5f
            }
            alpha[i] = 0.35f + rng.nextFloat() * 0.5f
            angle[i] = rng.nextFloat() * 360f
            spin[i] = (rng.nextFloat() - 0.5f) * 90f
        }
    }

    fun step(dt: Float) {
        for (i in 0 until count) {
            y[i] += speedY[i] * dt
            phase[i] += phaseSpeed[i] * dt
            angle[i] = (angle[i] + spin[i] * dt) % 360f
            if (y[i] > 1.06f) {
                y[i] = -0.06f
            } else if (y[i] < -0.06f) {
                y[i] = 1.06f
            }
        }
    }
}
