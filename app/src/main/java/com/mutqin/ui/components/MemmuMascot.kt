package com.mutqin.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * MEMMU, the app's mascot.
 *
 * ## Why this is drawn and not an asset
 *
 * MEMMU is an "M" — the Mutqin mark — sitting on an open mushaf, and the six
 * moods differ only in the face and the arms. A PNG sheet would need six cuts
 * with the background removed, six densities, and a replacement whenever the
 * teal shifted by a shade. Drawn once against a 100×100 grid, every mood shares
 * the same body and book, the colour is a constant rather than a baked pixel,
 * and the mascot costs a few hundred bytes of dex instead of a megabyte of
 * images. It is also resolution-free by construction, so it is equally sharp at
 * the 44 dp beside a circle name and the 120 dp above the Home greeting.
 *
 * There is no background rectangle anywhere in this file, which is the other
 * half of "remove the background": what is painted is MEMMU and only MEMMU.
 *
 * ## The moods and when they are used
 *
 * | mood | where |
 * | --- | --- |
 * | [MemmuMood.HAPPY] | Home greeting, and Salah outside the night |
 * | [MemmuMood.THINKING] | reciting, with a pulse, while the mic is open |
 * | [MemmuMood.CORRECTING] | a graded mistake, pointing at the word |
 * | [MemmuMood.CELEBRATING] | an ayah credited, with confetti |
 * | [MemmuMood.SLEEPING] | Isha on the Salah screen |
 * | [MemmuMood.SAD] | a broken streak, or an empty day |
 *
 * ## Animation
 *
 * [animate] is honoured rather than assumed. A mascot that breathes on every
 * screen is charming on Home and an annoyance on a screen the learner reads for
 * ten minutes, so the pulse is opt-in per placement. The idle loop is only read
 * inside the draw lambda, which invalidates drawing without recomposing — a
 * little Canvas at 60 fps costs far less than six state reads a frame.
 */
enum class MemmuMood { HAPPY, CORRECTING, SLEEPING, CELEBRATING, THINKING, SAD }

/**
 * What MEMMU's face says about a streak.
 *
 * Deliberately encouraging rather than punitive: a broken streak is the day a
 * learner most needs a reason to sit again, so it gets the sympathetic face, not
 * a red cross. The tiers are the product rule — see
 * [com.mutqin.core.ajr.AjrLedger.streak] for how the number is earned.
 */
fun memmuMoodForStreak(streak: Int): MemmuMood = when {
    streak <= 0 -> MemmuMood.SAD
    streak <= 2 -> MemmuMood.HAPPY
    streak <= 6 -> MemmuMood.THINKING
    else -> MemmuMood.CELEBRATING
}

/**
 * MEMMU at [size], in [mood].
 *
 * @param animate breathing, pulsing, or confetti depending on the mood;
 *   pass `false` for a still image inside scrolling lists.
 * @param voiceActivity 0..1, how strongly the learner's voice is arriving. It
 *   moves the listening face — eyes, brows and mouth — so the mascot reacts to
 *   the recitation instead of looping a wave.
 * @param contentDescription spoken label; `null` marks the drawing decorative.
 */
@Composable
fun MemmuMascot(
    mood: MemmuMood,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    animate: Boolean = true,
    voiceActivity: Float = 0f,
    contentDescription: String? = null,
) {
    // One idle clock for every mood. Only the moods that use it read it, so a
    // still mascot does not redraw sixty times a second.
    val transition = rememberInfiniteTransition(label = "memmu")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mood) {
                    MemmuMood.THINKING -> 1_500
                    MemmuMood.SLEEPING -> 4_000
                    else -> 2_800
                },
                easing = LinearEasing,
            ),
        ),
        label = "memmuPhase",
    )

    // A one-shot welcome hop when the learner earns something. A spring rather
    // than a repeating bounce: the point is that it happened, not that it keeps
    // happening.
    val hop = remember { Animatable(1f) }
    LaunchedEffect(mood) {
        if (mood == MemmuMood.CELEBRATING && animate) {
            hop.snapTo(0.78f)
            hop.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        } else {
            hop.snapTo(1f)
        }
    }

    // A blink every five seconds. It is a second idle clock rather than a slice
    // of `phase`, because the breathing loop runs at different speeds per mood
    // and a blink must not speed up with the mood. Reading it only in the draw
    // pass keeps the recomposition cost at zero.
    val blinkPhase = if (animate) {
        val blink = rememberInfiniteTransition(label = "memmuBlink")
        val value by blink.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5_000, easing = LinearEasing),
            ),
            label = "memmuBlinkPhase",
        )
        value
    } else {
        1f
    }

    val described = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = hop.value
                scaleY = hop.value
            }
            .then(described),
    ) {
        val unit = this.size.minDimension / 100f
        val offsetX = (this.size.width - 100f * unit) / 2f
        val offsetY = (this.size.height - 100f * unit) / 2f
        // The idle clock is read here, inside the draw pass, so it invalidates
        // the drawing only.
        val tick = if (animate) phase else 0f
        withTransform({
            translate(offsetX, offsetY)
            scale(unit, unit, Offset.Zero)
        }) {
            drawMemmu(
                mood = mood,
                tick = tick,
                blinkPhase = blinkPhase,
                voice = voiceActivity.coerceIn(0f, 1f),
            )
        }
    }
}

// --- the drawing ---------------------------------------------------------------

private val Teal = Color(0xFF14B8A6)
private val TealDeep = Color(0xFF0E9384)
private val Navy = Color(0xFF14324F)
private val Page = Color(0xFFFDFBF4)
private val PageShade = Color(0xFFEDE7D9)
private val Blush = Color(0xFFFF9AA2)
private val Cheer = Color(0xFFF4B740)

private const val OUTLINE = 2.2f

private fun DrawScope.drawMemmu(
    mood: MemmuMood,
    tick: Float,
    blinkPhase: Float,
    voice: Float,
) {
    // Breathing: a whisper of scale, centred on the chest. Only the moods that
    // are meant to feel alive move at all.
    val breath = when (mood) {
        MemmuMood.THINKING -> 1f + 0.025f * sin(tick * 2f * PI).toFloat()
        MemmuMood.SLEEPING -> 1f + 0.012f * sin(tick * 2f * PI).toFloat()
        MemmuMood.HAPPY -> 1f + 0.018f * sin(tick * 2f * PI).toFloat()
        else -> 1f
    }

    when (mood) {
        MemmuMood.THINKING -> drawThinkingHalo(tick)
        MemmuMood.CELEBRATING -> drawConfetti(tick)
        else -> Unit
    }

    withTransform({ scale(breath, breath, Offset(50f, 52f)) }) {
        drawBook()
        drawArms(mood, tick)
        drawBody()
        drawFace(mood, blinkPhase, voice)
    }

    when (mood) {
        MemmuMood.SLEEPING -> drawSleepZ(tick)
        MemmuMood.CELEBRATING -> drawSparks(tick)
        MemmuMood.CORRECTING -> drawCorrectionMarks()
        MemmuMood.THINKING -> drawListeningWaves(tick)
        MemmuMood.SAD -> drawComfort()
        MemmuMood.HAPPY -> Unit
    }
}

/**
 * The mushaf MEMMU sits on: a stack of page edges under two open pages.
 *
 * Drawn as three offset quads rather than one shape because the stack is what
 * makes it read as a book at 44 dp; a single page silhouette reads as a boat.
 */
private fun DrawScope.drawBook() {
    // The under-stack, back to front.
    for (layer in 2 downTo 1) {
        val dy = layer * 2.1f
        drawPath(leftPage(dy), PageShade)
        drawPath(rightPage(dy), PageShade)
    }

    drawPath(leftPage(0f), Page)
    drawPath(rightPage(0f), Page)

    // Two crease lines per page: enough to say "many pages", few enough to stay
    // legible when the mascot is small.
    for (i in 0 until 2) {
        val lift = 1.6f + i * 2.6f
        drawPath(
            Path().apply {
                moveTo(20f, 76.5f + lift)
                cubicTo(30f, 73.4f + lift, 41f, 75.4f + lift, 47.5f, 79.4f + lift)
            },
            PageShade,
            style = Stroke(width = 1.3f, cap = StrokeCap.Round),
        )
        drawPath(
            Path().apply {
                moveTo(80f, 76.5f + lift)
                cubicTo(70f, 73.4f + lift, 59f, 75.4f + lift, 52.5f, 79.4f + lift)
            },
            PageShade,
            style = Stroke(width = 1.3f, cap = StrokeCap.Round),
        )
    }

    drawPath(leftPage(0f), Navy, style = Stroke(width = OUTLINE, join = StrokeJoin.Round))
    drawPath(rightPage(0f), Navy, style = Stroke(width = OUTLINE, join = StrokeJoin.Round))

    // The spine: the one line that makes two pages into one book.
    drawLine(
        color = Navy,
        start = Offset(50f, 77.6f),
        end = Offset(50f, 89.4f),
        strokeWidth = OUTLINE - 0.4f,
        cap = StrokeCap.Round,
    )
}

private fun leftPage(dy: Float): Path = Path().apply {
    moveTo(14f, 73.4f + dy)
    cubicTo(27f, 69.6f + dy, 42f, 72.4f + dy, 50f, 77.6f + dy)
    lineTo(50f, 89.4f + dy)
    cubicTo(42f, 84.2f + dy, 27f, 81.4f + dy, 14f, 85.2f + dy)
    close()
}

private fun rightPage(dy: Float): Path = Path().apply {
    moveTo(86f, 73.4f + dy)
    cubicTo(73f, 69.6f + dy, 58f, 72.4f + dy, 50f, 77.6f + dy)
    lineTo(50f, 89.4f + dy)
    cubicTo(58f, 84.2f + dy, 73f, 81.4f + dy, 86f, 85.2f + dy)
    close()
}

/** The M: two rounded lobes, a valley between them, a soft base on the book. */
private fun memmuBody(): Path = Path().apply {
    moveTo(25f, 71.5f)
    cubicTo(18.2f, 59.5f, 17.4f, 44.0f, 23.4f, 33.2f)
    cubicTo(26.8f, 27.0f, 35.4f, 26.2f, 39.4f, 32.2f)
    cubicTo(43.2f, 37.9f, 46.2f, 43.4f, 50f, 47.2f)
    cubicTo(53.8f, 43.4f, 56.8f, 37.9f, 60.6f, 32.2f)
    cubicTo(64.6f, 26.2f, 73.2f, 27.0f, 76.6f, 33.2f)
    cubicTo(82.6f, 44.0f, 81.8f, 59.5f, 75f, 71.5f)
    cubicTo(60f, 76.2f, 40f, 76.2f, 25f, 71.5f)
    close()
}

private fun DrawScope.drawBody() {
    drawPath(memmuBody(), Teal)
    // A dimple of shade down the right flank so the blob has a lit side. Subtle
    // enough that it reads as form rather than as a second colour.
    drawPath(
        Path().apply {
            moveTo(76.6f, 33.2f)
            cubicTo(82.6f, 44.0f, 81.8f, 59.5f, 75f, 71.5f)
            cubicTo(71f, 72.7f, 67f, 73.6f, 63f, 74.2f)
            cubicTo(70f, 61f, 73f, 45f, 70f, 33f)
            close()
        },
        TealDeep,
    )
    drawPath(memmuBody(), Navy, style = Stroke(width = OUTLINE, join = StrokeJoin.Round))
}

private fun DrawScope.drawFace(mood: MemmuMood, blinkPhase: Float, voice: Float) {
    val leftEye = Offset(41.4f, 51.6f)
    val rightEye = Offset(58.6f, 51.6f)
    // The last 4% of the five-second loop is the blink: about 200 ms, which is
    // long enough to read and short enough not to look like a wink.
    val blink = blinkPhase > 0.96f

    when (mood) {
        MemmuMood.SLEEPING -> {
            // Closed eyes drawn as the same downward curve a sleeping child has.
            closedEye(leftEye)
            closedEye(rightEye)
            mouthSmile(width = 5.2f, y = 60.4f, depth = 1.6f)
        }

        MemmuMood.CELEBRATING -> {
            if (blink) {
                closedEye(leftEye)
                closedEye(rightEye)
            } else {
                joyfulEye(leftEye)
                joyfulEye(rightEye)
            }
            // An open, laughing mouth.
            drawOval(
                color = Navy,
                topLeft = Offset(45.4f, 57.2f),
                size = Size(9.2f, 7.0f),
            )
            drawOval(
                color = Blush,
                topLeft = Offset(47.6f, 61.0f),
                size = Size(4.8f, 2.6f),
            )
        }

        MemmuMood.SAD -> {
            if (blink) {
                closedEye(leftEye)
                closedEye(rightEye)
            } else {
                eyeDot(leftEye)
                eyeDot(rightEye)
            }
            // The mouth turns down; the tear does the rest of the work.
            mouthFrown()
            drawPath(
                Path().apply {
                    moveTo(60.4f, 54.0f)
                    cubicTo(62.6f, 57.2f, 62.2f, 59.6f, 60.4f, 59.6f)
                    cubicTo(58.6f, 59.6f, 58.2f, 57.2f, 60.4f, 54.0f)
                    close()
                },
                color = Color(0xFF8FD8F0),
            )
        }

        MemmuMood.THINKING -> {
            // The listening face, moved by the voice rather than by a loop:
            // the eyes open wider, the brows lift, and the mouth opens as
            // words arrive. At rest it is the same patient half-smile.
            if (blink) {
                closedEye(leftEye)
            } else {
                drawCircle(color = Navy, radius = 2.4f + 0.7f * voice, center = leftEye)
            }
            // One eye narrower: the face of someone listening closely.
            drawArc(
                color = Navy,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(55.4f, 49.4f - 0.6f * voice),
                size = Size(6.4f, 4.4f + 1.4f * voice),
                style = Stroke(width = 1.9f, cap = StrokeCap.Round),
            )
            if (voice > 0.05f) {
                val lift = 1.3f * voice
                drawLine(
                    color = Navy,
                    start = Offset(37.4f, 46.4f - lift),
                    end = Offset(44.6f, 45.8f - lift),
                    strokeWidth = 1.5f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = Navy,
                    start = Offset(55.4f, 45.8f - lift),
                    end = Offset(62.6f, 46.4f - lift),
                    strokeWidth = 1.5f,
                    cap = StrokeCap.Round,
                )
            }
            if (voice > 0.08f) {
                drawOval(
                    color = Navy,
                    topLeft = Offset(46.0f, 58.4f),
                    size = Size(8.0f, 1.6f + 3.4f * voice),
                )
            } else {
                mouthSmile(width = 4.4f, y = 60.0f, depth = 1.2f)
            }
        }

        MemmuMood.CORRECTING -> {
            if (blink) {
                closedEye(leftEye)
                closedEye(rightEye)
            } else {
                eyeDot(leftEye)
                eyeDot(rightEye)
            }
            // A flat, patient mouth: "not quite, look here".
            drawLine(
                color = Navy,
                start = Offset(47.4f, 59.6f),
                end = Offset(52.6f, 59.6f),
                strokeWidth = 1.9f,
                cap = StrokeCap.Round,
            )
        }

        MemmuMood.HAPPY -> {
            if (blink) {
                closedEye(leftEye)
                closedEye(rightEye)
            } else {
                eyeDot(leftEye)
                eyeDot(rightEye)
            }
            mouthSmile(width = 7.0f, y = 58.6f, depth = 2.6f)
        }
    }
}

private fun DrawScope.eyeDot(at: Offset) {
    drawCircle(color = Navy, radius = 2.5f, center = at)
}

private fun DrawScope.closedEye(at: Offset) {
    drawArc(
        color = Navy,
        startAngle = 20f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(at.x - 3.1f, at.y - 2.4f),
        size = Size(6.2f, 4.8f),
        style = Stroke(width = 1.9f, cap = StrokeCap.Round),
    )
}

/** `^` eyes: the shape a face makes when it cannot stop smiling. */
private fun DrawScope.joyfulEye(at: Offset) {
    drawArc(
        color = Navy,
        startAngle = 200f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(at.x - 3.3f, at.y - 1.8f),
        size = Size(6.6f, 5.2f),
        style = Stroke(width = 1.9f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.mouthSmile(width: Float, y: Float, depth: Float) {
    drawPath(
        Path().apply {
            moveTo(50f - width, y)
            quadraticTo(50f, y + depth * 2f, 50f + width, y)
        },
        color = Navy,
        style = Stroke(width = OUTLINE - 0.3f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.mouthFrown() {
    drawPath(
        Path().apply {
            moveTo(46.2f, 61.6f)
            quadraticTo(50f, 57.4f, 53.8f, 61.6f)
        },
        color = Navy,
        style = Stroke(width = OUTLINE - 0.3f, cap = StrokeCap.Round),
    )
}

// --- arms ----------------------------------------------------------------------

/**
 * One limb: a navy casing with a teal core.
 *
 * Stroking twice is how the sheet gets an outlined arm that still reads as part
 * of the body; filling a shape would need a separate path per pose and per
 * thickness, and the outline would not follow the curve.
 */
private fun DrawScope.limb(points: Path, shoulder: Offset, angleDegrees: Float = 0f, hand: Offset) {
    withTransform({ rotate(angleDegrees, shoulder) }) {
        drawPath(points, Navy, style = Stroke(width = 7.4f, cap = StrokeCap.Round))
        drawPath(points, Teal, style = Stroke(width = 4.4f, cap = StrokeCap.Round))
        drawCircle(color = Teal, radius = 4.5f, center = hand)
        drawCircle(color = Navy, radius = 4.5f, center = hand, style = Stroke(width = OUTLINE))
    }
}

private fun DrawScope.drawArms(mood: MemmuMood, tick: Float) {
    when (mood) {
        MemmuMood.HAPPY -> {
            // A hand lifted in greeting, held still. The old looping wave read
            // as a wind-up toy; the face and the blink carry the mood now.
            limb(
                points = Path().apply {
                    moveTo(27.5f, 58.5f)
                    cubicTo(22f, 51f, 18f, 44f, 16f, 37f)
                },
                shoulder = Offset(27.5f, 58.5f),
                hand = Offset(15.4f, 34.4f),
            )
            restingArm(right = true)
        }

        MemmuMood.CORRECTING -> {
            restingArm(right = false)
            // The pointing arm: out to the side, index finger extended, which is
            // what makes it read as "there" rather than "hello".
            limb(
                points = Path().apply {
                    moveTo(72.5f, 57.5f)
                    cubicTo(79f, 55f, 84.5f, 53f, 89f, 51.6f)
                },
                shoulder = Offset(72.5f, 57.5f),
                hand = Offset(91.2f, 51.2f),
            )
            drawLine(
                color = Teal,
                start = Offset(93.4f, 50.6f),
                end = Offset(98.6f, 49.4f),
                strokeWidth = 3.6f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Navy,
                start = Offset(93.4f, 50.6f),
                end = Offset(98.6f, 49.4f),
                strokeWidth = 1.5f,
                cap = StrokeCap.Round,
            )
        }

        MemmuMood.THINKING -> {
            restingArm(right = false)
            // Hand to the chin, the oldest gesture for "I am listening".
            limb(
                points = Path().apply {
                    moveTo(72f, 61f)
                    cubicTo(70f, 67f, 66f, 68.5f, 62f, 66.5f)
                },
                shoulder = Offset(72f, 61f),
                hand = Offset(60.6f, 65.8f),
            )
        }

        MemmuMood.CELEBRATING -> {
            val bounce = 4f * sin(tick * 2f * PI).toFloat()
            limb(
                points = Path().apply {
                    moveTo(27.5f, 56.5f)
                    cubicTo(21f, 48.5f, 18.5f, 43f, 17.5f, 37.5f)
                },
                shoulder = Offset(27.5f, 56.5f),
                angleDegrees = -bounce,
                hand = Offset(17.2f, 35.2f),
            )
            limb(
                points = Path().apply {
                    moveTo(72.5f, 56.5f)
                    cubicTo(79f, 48.5f, 81.5f, 43f, 82.5f, 37.5f)
                },
                shoulder = Offset(72.5f, 56.5f),
                angleDegrees = bounce,
                hand = Offset(82.8f, 35.2f),
            )
        }

        MemmuMood.SLEEPING -> {
            // Hands folded on the book, the way a tired reciter sits.
            foldedArm(left = true)
            foldedArm(left = false)
        }

        MemmuMood.SAD -> {
            limb(
                points = Path().apply {
                    moveTo(27.5f, 62.5f)
                    cubicTo(29.5f, 68f, 32f, 71f, 35.5f, 72.6f)
                },
                shoulder = Offset(27.5f, 62.5f),
                hand = Offset(37f, 73f),
            )
            limb(
                points = Path().apply {
                    moveTo(72.5f, 62.5f)
                    cubicTo(70.5f, 68f, 68f, 71f, 64.5f, 72.6f)
                },
                shoulder = Offset(72.5f, 62.5f),
                hand = Offset(63f, 73f),
            )
        }
    }
}

/** A small arm tucked against the body, used on the side that is not acting. */
private fun DrawScope.restingArm(right: Boolean) {
    val sign = if (right) 1f else -1f
    val path = Path().apply {
        moveTo(50f + sign * 22.5f, 62.5f)
        cubicTo(
            50f + sign * 24.5f, 67f,
            50f + sign * 23f, 70.5f,
            50f + sign * 20f, 72f,
        )
    }
    limb(
        points = path,
        shoulder = Offset(50f + sign * 22.5f, 62.5f),
        hand = Offset(50f + sign * 18.6f, 72.4f),
    )
}

private fun DrawScope.foldedArm(left: Boolean) {
    val sign = if (left) -1f else 1f
    val path = Path().apply {
        moveTo(50f + sign * 22.5f, 65.5f)
        cubicTo(50f + sign * 18.5f, 70f, 50f + sign * 13f, 70.5f, 50f + sign * 9f, 69f)
    }
    limb(
        points = path,
        shoulder = Offset(50f + sign * 22.5f, 65.5f),
        hand = Offset(50f + sign * 7.6f, 68.6f),
    )
}

// --- mood props ----------------------------------------------------------------

private fun DrawScope.drawConfetti(tick: Float) {
    // Fixed positions, so the same mood always looks the same. The tick only
    // spins and drops them a little.
    val pieces = listOf(
        floatArrayOf(15f, 26f, 3.6f),
        floatArrayOf(24f, 12f, 2.8f),
        floatArrayOf(77f, 14f, 3.2f),
        floatArrayOf(88f, 28f, 2.6f),
        floatArrayOf(10f, 46f, 2.2f),
        floatArrayOf(92f, 47f, 2.4f),
        floatArrayOf(33f, 7f, 2.2f),
        floatArrayOf(66f, 6f, 2.6f),
        floatArrayOf(6f, 66f, 2.0f),
        floatArrayOf(95f, 66f, 2.2f),
    )
    val palette = listOf(Cheer, Blush, Color(0xFF9FE3D8), Color(0xFFFFF3C4))
    pieces.forEachIndexed { index, piece ->
        val drift = (tick * 6f + index * 1.7f) % 6f
        drawRect(
            color = palette[index % palette.size],
            topLeft = Offset(piece[0] - piece[2] / 2f, piece[1] - piece[2] / 2f + drift),
            size = Size(piece[2], piece[2] * 1.6f),
        )
    }
}

private fun DrawScope.drawSparks(tick: Float) {
    // Four-point sparkles around the raised hands.
    val sparkles = listOf(
        Offset(24f, 22f),
        Offset(78f, 20f),
        Offset(50f, 12f),
    )
    sparkles.forEachIndexed { index, centre ->
        val grow = 1f + 0.25f * sin((tick * 2f + index * 0.33f) * 2f * PI).toFloat()
        val arm = 3.4f * grow
        val path = Path().apply {
            moveTo(centre.x, centre.y - arm)
            quadraticTo(centre.x + arm * 0.24f, centre.y - arm * 0.24f, centre.x + arm, centre.y)
            quadraticTo(centre.x + arm * 0.24f, centre.y + arm * 0.24f, centre.x, centre.y + arm)
            quadraticTo(centre.x - arm * 0.24f, centre.y + arm * 0.24f, centre.x - arm, centre.y)
            quadraticTo(centre.x - arm * 0.24f, centre.y - arm * 0.24f, centre.x, centre.y - arm)
            close()
        }
        drawPath(path, Cheer)
    }
}

private fun DrawScope.drawSleepZ(tick: Float) {
    // Three Z's climbing away, each a little larger and a little fainter.
    val base = Offset(74f, 30f)
    for (i in 0 until 3) {
        val drift = (tick + i * 0.33f) % 1f
        val size = 4.2f + i * 2.1f
        val x = base.x + i * 7.4f
        val y = base.y - i * 8.2f - drift * 4.5f
        val alpha = (1f - drift) * (0.85f - i * 0.18f)
        drawPath(
            Path().apply {
                moveTo(x, y)
                lineTo(x + size, y)
                lineTo(x, y + size)
                lineTo(x + size, y + size)
            },
            color = Navy.copy(alpha = alpha.coerceIn(0f, 1f)),
            style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private fun DrawScope.drawCorrectionMarks() {
    // Two gold exclamation marks beside the pointing finger.
    listOf(Offset(86.5f, 26f), Offset(93f, 33f)).forEachIndexed { index, at ->
        val tall = if (index == 0) 6.4f else 4.6f
        drawLine(
            color = Cheer,
            start = at,
            end = Offset(at.x, at.y + tall),
            strokeWidth = 2.4f,
            cap = StrokeCap.Round,
        )
        drawCircle(color = Cheer, radius = 1.35f, center = Offset(at.x, at.y + tall + 3f))
    }
}

private fun DrawScope.drawListeningWaves(tick: Float) {
    // ((( to the right of the head: the same convention a phone uses for sound.
    for (i in 0 until 3) {
        val radius = 5.4f + i * 4.6f
        val shimmer = 0.35f + 0.45f * (0.5f + 0.5f * sin((tick * 2f - i * 0.18f) * 2f * PI).toFloat())
        drawArc(
            color = Navy.copy(alpha = shimmer.coerceIn(0.1f, 0.9f)),
            startAngle = -58f,
            sweepAngle = 116f,
            useCenter = false,
            topLeft = Offset(74f - radius, 42f - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = 1.9f, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawThinkingHalo(tick: Float) {
    // The pulse the brief asks for while the microphone is open: a ring that
    // expands and fades, so the screen looks like it is listening.
    val expand = tick.coerceIn(0f, 1f)
    drawCircle(
        color = Teal.copy(alpha = 0.16f * (1f - expand)),
        radius = 34f + 22f * expand,
        center = Offset(50f, 52f),
    )
    drawCircle(
        color = Teal.copy(alpha = 0.10f),
        radius = 33f,
        center = Offset(50f, 52f),
        style = Stroke(width = 1.6f),
    )
}

private fun DrawScope.drawComfort() {
    // A small heart on the side the tear is not: the sheet's "it's okay".
    val c = Offset(87f, 64f)
    val path = Path().apply {
        moveTo(c.x, c.y + 4.6f)
        cubicTo(c.x - 6.4f, c.y - 0.4f, c.x - 4.2f, c.y - 6.2f, c.x, c.y - 2.6f)
        cubicTo(c.x + 4.2f, c.y - 6.2f, c.x + 6.4f, c.y - 0.4f, c.x, c.y + 4.6f)
        close()
    }
    drawPath(path, Blush.copy(alpha = 0.85f))
}
