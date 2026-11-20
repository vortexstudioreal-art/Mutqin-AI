package com.mutqin.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mutqin.core.salah.Prayer
import kotlin.math.sin

/**
 * The sky behind Salah, chosen by the window the clock is actually in.
 *
 * ## Why not a tint
 *
 * The first version painted the page one flat colour per prayer. That reads as a
 * theme setting, not as a time of day: at Maghrib the screen was "beige", and
 * nothing told the learner that the sun was going down. This draws a sky — a
 * gradient with a lit horizon, a sun or a moon at the height it holds at that
 * hour, and stars at Isha and before Fajr.
 *
 * The layers matter more than any single colour. A sunset is deep violet at the
 * zenith, rose in the middle and a burnt orange band at the horizon; a single
 * `background(0xFFFFEDD5)` throws all of that away.
 *
 * ## Cost
 *
 * One gradient rectangle, a halo, up to thirty small circles and a crescent. The
 * slow values are read inside the draw lambda, so the animation invalidates the
 * drawing only and never recomposes the list above it. The bodies drift on a
 * two-minute cycle, which is visible if you watch and invisible if you do not —
 * the point is that the screen is alive, not that it is busy.
 */
internal class SkyLook(
    val top: Color,
    val middle: Color,
    val horizon: Color,
    val body: SkyBody,
    /** True when the sky is dark enough that page text needs light ink. */
    val dark: Boolean,
    val onInk: Color,
    val onMuted: Color,
    val accent: Color,
)

internal enum class SkyBody { STARS_DAWN, SUN_HIGH, SUN_LOW, SUNSET, MOON, DAWN, NONE }

/**
 * The palette for [window].
 *
 * `null` is a future day in the week strip, or a cached week that is not today's.
 * It gets a calm page rather than a fabricated sky: inventing a noon sun for a
 * day you are only reading about would be a lie about the time.
 */
internal fun skyLook(window: Prayer?): SkyLook = when (window) {
    Prayer.FAJR -> SkyLook(
        top = Color(0xFF131F44),
        middle = Color(0xFF4B3A66),
        horizon = Color(0xFFE0A177),
        body = SkyBody.STARS_DAWN,
        dark = true,
        onInk = Color(0xFFF7F2E6),
        onMuted = Color(0xFFC5BBD3),
        accent = Color(0xFFF0C57E),
    )

    Prayer.SUNRISE -> SkyLook(
        top = Color(0xFF6D94B8),
        middle = Color(0xFFE7B895),
        horizon = Color(0xFFF8E4C2),
        body = SkyBody.DAWN,
        dark = false,
        onInk = Color(0xFF16222E),
        onMuted = Color(0xFF4A5A68),
        accent = Color(0xFFB07C2E),
    )

    Prayer.DHUHR -> SkyLook(
        top = Color(0xFF3D87B8),
        middle = Color(0xFF8FC0DA),
        horizon = Color(0xFFEFE9D9),
        body = SkyBody.SUN_HIGH,
        dark = false,
        onInk = Color(0xFF0F2C3F),
        onMuted = Color(0xFF3A5568),
        accent = Color(0xFF8A6A22),
    )

    Prayer.ASR -> SkyLook(
        top = Color(0xFF4A87A8),
        middle = Color(0xFFB9CFCC),
        horizon = Color(0xFFF0D6A4),
        body = SkyBody.SUN_LOW,
        dark = false,
        onInk = Color(0xFF122B3A),
        onMuted = Color(0xFF40596A),
        accent = Color(0xFF8A6420),
    )

    Prayer.MAGHRIB -> SkyLook(
        top = Color(0xFF34265A),
        middle = Color(0xFFA9497A),
        horizon = Color(0xFFEE9A58),
        body = SkyBody.SUNSET,
        dark = true,
        onInk = Color(0xFFFBF0E2),
        onMuted = Color(0xFFE0C2C9),
        accent = Color(0xFFF6C27A),
    )

    Prayer.ISHA -> SkyLook(
        top = Color(0xFF080D1E),
        middle = Color(0xFF141F3C),
        horizon = Color(0xFF2A3654),
        body = SkyBody.MOON,
        dark = true,
        onInk = Color(0xFFEDEDE3),
        onMuted = Color(0xFFA8B2C6),
        accent = Color(0xFFE4CE96),
    )

    null -> SkyLook(
        top = Color(0xFFF3EEE3),
        middle = Color(0xFFF9F5EC),
        horizon = Color(0xFFE8DDC8),
        body = SkyBody.NONE,
        dark = false,
        onInk = Color(0xFF16222E),
        onMuted = Color(0xFF7B8794),
        accent = Color(0xFFA9873F),
    )
}

@Composable
internal fun PrayerSky(look: SkyLook, modifier: Modifier = Modifier) {
    // Fixed positions, generated once with a simple LCG. `Random` would reshuffle
    // on every recomposition and the sky would crawl; a saved seed would depend
    // on a library default. This is deterministic and has no dependency.
    val stars = remember { starField(30) }

    val transition = rememberInfiniteTransition(label = "prayer-sky")
    val twinkle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "twinkle",
    )
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(150_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "drift",
    )

    Canvas(modifier) {
        drawSky(look)
        when (look.body) {
            SkyBody.STARS_DAWN -> {
                drawStars(stars, twinkle, horizonFade = true)
                drawCrescent(
                    center = Offset(size.width * 0.74f, size.height * 0.17f),
                    radius = size.minDimension * 0.045f,
                    color = look.accent.copy(alpha = 0.75f),
                )
                drawHorizonGlow(look, height = 0.10f)
            }

            SkyBody.SUN_HIGH -> {
                drawSun(
                    center = Offset(size.width * 0.73f, size.height * 0.16f),
                    radius = size.minDimension * 0.070f,
                    look = look,
                )
                drawHaze(look)
            }

            SkyBody.SUN_LOW -> {
                drawSun(
                    center = Offset(size.width * 0.70f, size.height * 0.30f),
                    radius = size.minDimension * 0.078f,
                    look = look,
                )
                drawHaze(look)
            }

            SkyBody.SUNSET -> {
                drawHorizonGlow(look, height = 0.20f)
                drawSun(
                    center = Offset(
                        size.width * 0.64f + (drift - 0.5f) * size.width * 0.02f,
                        size.height * 0.46f,
                    ),
                    radius = size.minDimension * 0.085f,
                    look = look,
                )
            }

            SkyBody.MOON -> {
                drawStars(stars, twinkle, horizonFade = false)
                drawCrescent(
                    center = Offset(
                        size.width * 0.70f + (drift - 0.5f) * size.width * 0.02f,
                        size.height * 0.19f,
                    ),
                    radius = size.minDimension * 0.055f,
                    color = Color(0xFFF3E7C6),
                )
            }

            SkyBody.DAWN -> {
                drawHorizonGlow(look, height = 0.24f)
                drawSun(
                    center = Offset(size.width * 0.30f, size.height * 0.54f),
                    radius = size.minDimension * 0.055f,
                    look = look,
                )
            }

            SkyBody.NONE -> Unit
        }
    }
}

// --- layers ------------------------------------------------------------------

private fun DrawScope.drawSky(look: SkyLook) {
    drawRect(
        brush = Brush.verticalGradient(
            0f to look.top,
            0.58f to look.middle,
            1f to look.horizon,
        ),
        size = size,
    )
}

/** A band of light sitting on the horizon, the way a real dawn or dusk does. */
private fun DrawScope.drawHorizonGlow(look: SkyLook, height: Float) {
    val band = size.height * height
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, look.accent.copy(alpha = 0.28f)),
            startY = size.height - band * 2.2f,
            endY = size.height,
        ),
        topLeft = Offset(0f, size.height - band * 2.2f),
        size = Size(size.width, band * 2.2f),
    )
}

/** Warm air near the sun: a broad, very low-alpha wash, not a lens flare. */
private fun DrawScope.drawHaze(look: SkyLook) {
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, look.horizon.copy(alpha = 0.35f)),
            startY = size.height * 0.55f,
            endY = size.height,
        ),
        topLeft = Offset(0f, size.height * 0.55f),
        size = Size(size.width, size.height * 0.45f),
    )
}

private fun DrawScope.drawStars(
    stars: List<Offset>,
    twinkle: Float,
    horizonFade: Boolean,
) {
    stars.forEachIndexed { index, at ->
        // Each star is offset in the cycle so the field shimmers instead of
        // blinking in unison.
        val phase = (index * 37 % 100) / 100f
        val pulse = 0.45f + 0.55f * ((sin((phase + twinkle) * 6.2832f) + 1f) / 2f)
        val heightFade = if (horizonFade) (1f - at.y / 0.8f).coerceIn(0.12f, 1f) else 1f
        val radius = if (index % 7 == 0) 1.9f else 1.2f
        drawCircle(
            color = Color(0xFFF6F2DE).copy(alpha = 0.75f * pulse * heightFade),
            radius = radius,
            center = Offset(at.x * size.width, at.y * size.height),
        )
    }
}

private fun DrawScope.drawSun(center: Offset, radius: Float, look: SkyLook) {
    // Halo first, three widening rings of falling alpha. A radial gradient would
    // also work, but this keeps the core crisp at every screen density.
    listOf(3.4f to 0.10f, 2.3f to 0.16f, 1.5f to 0.24f).forEach { (scale, alpha) ->
        drawCircle(
            color = look.accent.copy(alpha = alpha),
            radius = radius * scale,
            center = center,
            style = Stroke(width = radius * 0.55f),
        )
    }
    drawCircle(color = Color(0xFFFFF6DC).copy(alpha = 0.92f), radius = radius, center = center)
    drawCircle(color = look.accent.copy(alpha = 0.55f), radius = radius * 1.06f, center = center)
}

/**
 * A crescent, not a disc with a bite.
 *
 * Filling a circle and clearing a second one needs an offscreen layer on every
 * frame. A thick arc leaves the same shape in one call: it is the lit limb of the
 * moon, which is all a crescent is.
 */
private fun DrawScope.drawCrescent(center: Offset, radius: Float, color: Color) {
    drawCircle(
        color = color.copy(alpha = 0.10f),
        radius = radius * 1.9f,
        center = center,
    )
    drawArc(
        color = color,
        startAngle = 35f,
        sweepAngle = 290f,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(width = radius * 0.62f, cap = StrokeCap.Round),
    )
}

/** Thirty points in the upper four-fifths, from a fixed-seed generator. */
private fun starField(count: Int): List<Offset> {
    var seed = 0x5EED2026L
    fun next(): Float {
        seed = seed * 6364136223846793005L + 1442695040888963407L
        val bits = ((seed ushr 33) and 0x7FFFFFFF).toFloat()
        return bits / 0x7FFFFFFF.toFloat()
    }
    return List(count) {
        // Slight bias upwards: near the horizon a star is washed out by the glow.
        Offset(next(), next() * next().coerceAtLeast(0.18f) * 0.92f)
    }
}
