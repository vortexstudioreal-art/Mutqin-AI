package com.mutqin.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutqin.ui.theme.Card
import com.mutqin.ui.theme.CreamDeep
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.OutlineWarm
import com.mutqin.ui.theme.PrimarySoft
import androidx.compose.foundation.layout.height

/**
 * The shared building blocks every screen is assembled from.
 *
 * These exist so that "consistent" is a property of the code rather than a thing
 * each screen has to remember. A new screen picks these up and automatically
 * matches the rest of the app.
 */

val CardShape = RoundedCornerShape(18.dp)
val PillShape = RoundedCornerShape(50)

/**
 * The screen title: a gold uppercase serif heading with a small, wide-tracked
 * subtitle directly beneath it. The same pairing appears on every screen in the
 * app, so the eye learns it once.
 */
@Composable
fun SectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    accessory: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.headlineMedium,
                color = Primary,
                textAlign = TextAlign.Start,
            )
            Text(
                text = subtitle.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
            )
        }
        accessory?.invoke()
    }
}

/** Standard content card. Slightly lighter than the page, no heavy shadow. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    container: Color = Card,
    content: @Composable () -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = container)
    val shape = CardShape
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors) {
            Box(Modifier.padding(18.dp)) { content() }
        }
    } else {
        Card(modifier = modifier, shape = shape, colors = colors) {
            Box(Modifier.padding(18.dp)) { content() }
        }
    }
}

/** A tappable list row: leading content, title, optional trailing. */
@Composable
fun AppRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    AppCard(modifier = modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            leading?.let {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { it() }
                Box(Modifier.size(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Ink)
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                }
            }
            trailing?.invoke()
        }
    }
}

/** A pill that reads as selected or not. Used for filters and surah chips. */
@Composable
fun AppChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) Primary else Color.Transparent
    val fg = if (selected) OnPrimary else InkSoft
    Box(
        modifier = modifier
            .clip(PillShape)
            .background(bg)
            .then(if (selected) Modifier else Modifier.border(1.dp, OutlineWarm, PillShape))
            // The whole pill is the target, not just the text inside it.
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = fg,
        )
    }
}
/**
 * Circular progress indicator with a gold arc, used for Hifz progress.
 *
 * Drawn with a Canvas rather than pulled in as a dependency: it is twenty lines
 * and gives exactly the weight and cap the design calls for.
 */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    strokeWidth: Dp = 6.dp,
    trackColor: Color = CreamDeep,
    progressColor: Color = Primary,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = progressColor,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * A thin horizontal progress bar, for per-surah progress.
 *
 * Pass [progressBrush] instead of [progressColor] when the fill should run
 * across two colours — the Hifz hero card fades teal into gold.
 */
@Composable
fun ProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    trackColor: Color = CreamDeep,
    progressColor: Color = Primary,
    progressBrush: Brush? = null,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(trackColor),
    ) {
        val fill = Modifier
            .fillMaxWidth(progress.coerceIn(0f, 1f))
            .height(height)
            .clip(RoundedCornerShape(50))
        if (progressBrush != null) {
            Box(fill.background(progressBrush))
        } else {
            Box(fill.background(progressColor))
        }
    }
}

/**
 * A two-or-more way switch, drawn as a sliding pill.
 *
 * Used by the Quran tab for Recite | Memorize. Material's `SegmentedButton` is
 * heavier than this needs to be, and its outlined style fights the parchment
 * ground; a filled pill inside a tinted track reads as one control rather than
 * two adjacent buttons.
 */
@Composable
fun SegmentedToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(PillShape)
            .background(PrimarySoft)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(PillShape)
                    .background(if (selected) Primary else Color.Transparent)
                    .clickable(onClick = { onSelect(index) })
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) OnPrimary else InkSoft,
                )
            }
        }
    }
}
