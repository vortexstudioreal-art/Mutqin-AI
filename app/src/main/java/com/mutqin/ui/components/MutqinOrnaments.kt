package com.mutqin.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutqin.core.hadith.HadithGrade
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.CorrectGreenBg
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.WeakAmber
import com.mutqin.ui.theme.WeakAmberBg

/**
 * Ornaments and small state visuals shared by the Hadith and Duas screens.
 *
 * These exist because the content screens had drifted into "a themed card with
 * text in it", which is what every app looks like. The vocabulary here is the
 * app's own: an arch over a passage, a brass rule under a chapter, a medallion
 * for a count. Used consistently, the screens read as one printed collection
 * rather than as lists.
 */

/** A row of breathing bars: the "this is being read to you" mark. */
@Composable
fun ListeningWave(
    active: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Gold,
    bars: Int = 5,
    barWidth: Dp = 3.dp,
    height: Dp = 18.dp,
) {
    val transition = rememberInfiniteTransition(label = "listening")
    Row(
        modifier = modifier.height(height),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(barWidth),
    ) {
        repeat(bars) { index ->
            // Different durations per bar so the row never pulses as one block.
            val level by transition.animateFloat(
                initialValue = 0.22f,
                targetValue = if (active) 1f else 0.22f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 380 + index * 90),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar$index",
            )
            Box(
                Modifier
                    .width(barWidth)
                    .height(height * level)
                    .clip(RoundedCornerShape(50))
                    .background(if (active) color else color.copy(alpha = 0.35f)),
            )
        }
    }
}

/** True when the device voice is mid-sentence, for a listening mark beside it. */
@Composable
fun SpeakingDots(active: Boolean, color: Color = Primary) {
    ListeningWave(active = active, color = color, bars = 4, height = 14.dp)
}

/**
 * The authenticity badge.
 *
 * Colour is the glance, the word is the claim: a learner should not have to
 * memorise a colour key to know whether a report is agreed upon.
 */
@Composable
fun GradeBadge(grade: HadithGrade, modifier: Modifier = Modifier) {
    val (fg, bg) = when (grade) {
        HadithGrade.SAHIH -> CorrectGreen to CorrectGreenBg
        HadithGrade.HASAN -> GoldDeep to GoldWash
        HadithGrade.DAIF -> WeakAmber to WeakAmberBg
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(fg),
        )
        Text(
            text = "${grade.label.uppercase()} · ${grade.plain.uppercase()}",
            style = MaterialTheme.typography.labelSmall,
            color = fg,
        )
    }
}

/** The brass hairline that separates a chapter from its entries. */
@Composable
fun GoldRule(modifier: Modifier = Modifier, width: Dp = 44.dp) {
    Box(
        modifier
            .width(width)
            .height(1.dp)
            .background(Gold.copy(alpha = 0.65f)),
    )
}

/** A centred rule with a diamond at its middle: a chapter break, not a divider. */
@Composable
fun OrnamentRule(modifier: Modifier = Modifier) {
    // Read the theme colours here: the draw lambda below is not composable.
    val line = Gold.copy(alpha = 0.55f)
    val diamond = Gold
    Canvas(
        modifier
            .height(10.dp),
    ) {
        val mid = size.width / 2f
        val y = size.height / 2f
        drawLine(
            color = line,
            start = Offset(0f, y),
            end = Offset(mid - 14.dp.toPx(), y),
            strokeWidth = 1.dp.toPx(),
        )
        drawLine(
            color = line,
            start = Offset(mid + 14.dp.toPx(), y),
            end = Offset(size.width, y),
            strokeWidth = 1.dp.toPx(),
        )
        val d = 4.dp.toPx()
        drawPath(
            Path().apply {
                moveTo(mid, y - d)
                lineTo(mid + d, y)
                lineTo(mid, y + d)
                lineTo(mid - d, y)
                close()
            },
            color = diamond,
        )
    }
}

/**
 * The arch that sits over a passage.
 *
 * Drawn rather than shipped as a drawable so it follows the theme's brass and
 * stays crisp at every density.
 */
@Composable
fun MihrabArch(
    modifier: Modifier = Modifier,
    color: Color = Gold.copy(alpha = 0.5f),
    strokeWidth: Dp = 1.dp,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val springing = h * 0.55f
        val inset = strokeWidth.toPx() / 2f
        val path = Path().apply {
            moveTo(inset, h)
            lineTo(inset, springing)
            // Two shoulders and a pointed crown: the mihrab silhouette.
            cubicTo(
                inset, springing * 0.35f,
                w * 0.28f, inset,
                w / 2f, inset,
            )
            cubicTo(
                w * 0.72f, inset,
                w - inset, springing * 0.35f,
                w - inset, springing,
            )
            lineTo(w - inset, h)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round),
        )
    }
}

/**
 * Two brass corner brackets, pinned to the top-left of whatever they decorate.
 * A full border reads as a form control; corners read as a printed frame.
 */
@Composable
fun CornerFlourish(
    modifier: Modifier = Modifier,
    color: Color = Gold.copy(alpha = 0.55f),
    arm: Dp = 18.dp,
) {
    Canvas(modifier.size(arm)) {
        val stroke = 1.dp.toPx()
        val len = arm.toPx()
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(len, 0f),
            strokeWidth = stroke,
        )
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(0f, len),
            strokeWidth = stroke,
        )
    }
}

/** A small brass medallion holding a number: chapter counts, ayah counts. */
@Composable
fun BrassMedallion(
    text: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 34.dp,
) {
    Box(
        modifier
            .size(diameter)
            .clip(CircleShape)
            .background(GoldWash)
            .border(1.dp, Gold.copy(alpha = 0.7f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = GoldDeep,
        )
    }
}

/** The Arabic band a supplication sits on: a wash, a rule, and breathing room. */
@Composable
fun ArabicBand(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(GoldWash.copy(alpha = 0.75f))
            .border(1.dp, Gold.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) { content() }
}

/** A quiet caption used under a badge or a source line. */
@Composable
fun FinePrint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = InkSoft,
        modifier = modifier,
    )
}

