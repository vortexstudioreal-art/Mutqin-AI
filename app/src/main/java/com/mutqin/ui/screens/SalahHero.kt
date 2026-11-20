package com.mutqin.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutqin.core.salah.OBLIGATORY_PRAYERS
import com.mutqin.core.salah.Prayer
import com.mutqin.core.salah.PrayerTimes
import com.mutqin.core.salah.PrayerWindow
import com.mutqin.core.salah.formatClock
import com.mutqin.core.salah.prayerWindow
import com.mutqin.core.salah.windowFor
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldBright
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.Primary
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// The compass plate is deliberately dark in both themes. A qibla card is held
// up against the sky, often in sunlight, and the needle reads best on a night
// ground; it is a fixed instrument, not a themed surface.
private val CompassGround = Color(0xFF0F1D18)
private val CompassRing = Color(0xFF2E4A40)
private val CompassRingFaint = Color(0xFF22362F)
private val CompassInk = Color(0xFFEAF2ED)
private val CompassMuted = Color(0xFF9DB2A9)

/**
 * The top of the Salah screen: the whole day as one arc, with the sun on it and
 * the Qibla as a small instrument underneath.
 *
 * The arc is the day from Fajr to Isha. Every obligatory prayer is a marker on
 * it, the window the learner is inside is drawn thicker in gold, and the sun is
 * where the clock actually is — so "how much of the day is left" is a shape, not
 * three numbers in a row. The compass used to take the whole top of the screen;
 * a full compass is only needed while turning, so it is now a small dial under
 * the arc with the Qibla marker fixed at twelve o'clock.
 */
@Composable
internal fun SalahArcHero(
    dateLabel: String,
    placeName: String,
    times: PrayerTimes,
    nowHour: Double,
    isToday: Boolean,
    bearing: Double,
    azimuth: Float,
    locating: Boolean,
    onPlaceClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = if (isToday) times.prayerWindow(nowHour) else null
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CompassGround)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = CompassMuted,
                )
                Text(
                    text = placeName,
                    style = MaterialTheme.typography.titleMedium,
                    color = CompassInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onPlaceClick)
                        .padding(vertical = 2.dp),
                )
            }
            Text(
                text = if (locating) "Locating…" else "Qibla",
                style = MaterialTheme.typography.labelSmall,
                color = Gold,
            )
        }

        DayArc(
            times = times,
            nowHour = nowHour,
            isToday = isToday,
            active = active,
        )

        if (active != null) {
            Text(
                text = "${active.prayer.label} · ${formatClock(active.start)} – " +
                    "${formatClock(active.end)} · " +
                    "${remainingLabel(active.remainingHours(nowHour))} left",
                style = MaterialTheme.typography.titleSmall,
                color = Gold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            MiniQiblaCompass(
                bearing = bearing,
                azimuth = azimuth,
                modifier = Modifier.size(92.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = qiblaInstruction(bearing, azimuth),
                    style = MaterialTheme.typography.titleSmall,
                    color = CompassInk,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "The Kaaba sits at the Qibla on the dial. Turn the phone " +
                        "until the gold needle reaches it.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CompassMuted,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
    }
}

/**
 * The day arc itself.
 *
 * The geometry is shared by the canvas and the labels: both map a clock hour to
 * the same point on the same circle, so a marker and its name cannot drift apart.
 * Before Fajr and after Isha the sun is parked at the end of the arc — the
 * honest place for a sun that is below the horizon, and better than hiding it
 * and making the card look broken.
 */
@Composable
private fun DayArc(
    times: PrayerTimes,
    nowHour: Double,
    isToday: Boolean,
    active: PrayerWindow?,
) {
    val spanStart = times.hours(Prayer.FAJR)
    val spanEnd = times.hours(Prayer.ISHA)
    val gold = Gold
    val goldBright = GoldBright
    if (spanStart == null || spanEnd == null || spanEnd <= spanStart) {
        Text(
            text = "The sun does not cross this horizon today, so there is no arc to draw.",
            style = MaterialTheme.typography.bodyMedium,
            color = CompassMuted,
            modifier = Modifier.padding(vertical = 24.dp),
        )
        return
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(214.dp),
    ) {
        val width = maxWidth
        val height = 214.dp
        val centerX = width / 2f
        val centerY = height - 52.dp
        val radius = width / 2f - 30.dp

        fun fraction(hour: Double): Float =
            ((hour - spanStart) / (spanEnd - spanStart)).toFloat().coerceIn(0f, 1f)

        fun angle(hour: Double): Float = 180f + fraction(hour) * 180f

        fun point(hour: Double, distance: Dp = radius): Pair<Dp, Dp> {
            val radians = Math.toRadians(angle(hour).toDouble())
            return (centerX + distance * cos(radians).toFloat()) to
                (centerY + distance * sin(radians).toFloat())
        }

        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height - 52.dp.toPx())
            val r = size.width / 2f - 30.dp.toPx()
            val arcTopLeft = Offset(center.x - r, center.y - r)
            val arcSize = Size(r * 2f, r * 2f)

            drawArc(
                color = CompassRingFaint,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            drawLine(
                color = CompassRingFaint,
                start = Offset(center.x - r, center.y),
                end = Offset(center.x + r, center.y),
                strokeWidth = 1.dp.toPx(),
            )

            // The open window is a thicker gold band, not a second dial.
            active?.let { window ->
                val start = angle(window.start)
                val end = angle(window.end)
                if (end > start) {
                    drawArc(
                        color = gold.copy(alpha = 0.55f),
                        startAngle = start,
                        sweepAngle = end - start,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }

            OBLIGATORY_PRAYERS.forEach { prayer ->
                val hour = times.hours(prayer) ?: return@forEach
                val radians = Math.toRadians(angle(hour).toDouble())
                val position = Offset(
                    center.x + r * cos(radians).toFloat(),
                    center.y + r * sin(radians).toFloat(),
                )
                val isActive = active?.prayer == prayer
                drawCircle(
                    color = if (isActive) goldBright else CompassRing,
                    radius = if (isActive) 5.dp.toPx() else 3.dp.toPx(),
                    center = position,
                )
                drawCircle(
                    color = if (isActive) gold else CompassRingFaint,
                    radius = if (isActive) 9.dp.toPx() else 6.dp.toPx(),
                    center = position,
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }

            if (isToday) {
                val hour = nowHour.coerceIn(spanStart, spanEnd)
                val radians = Math.toRadians(angle(hour).toDouble())
                val position = Offset(
                    center.x + r * cos(radians).toFloat(),
                    center.y + r * sin(radians).toFloat(),
                )
                drawCircle(
                    color = goldBright.copy(alpha = 0.22f),
                    radius = 14.dp.toPx(),
                    center = position,
                )
                drawCircle(color = goldBright, radius = 7.dp.toPx(), center = position)
                drawCircle(color = CompassGround, radius = 2.4.dp.toPx(), center = position)
            }
        }

        OBLIGATORY_PRAYERS.forEach { prayer ->
            val hour = times.hours(prayer) ?: return@forEach
            val (x, y) = point(hour)
            val labelWidth = 62.dp
            Column(
                modifier = Modifier
                    .offset(
                        x = (x - labelWidth / 2f).coerceIn(0.dp, width - labelWidth),
                        y = y + 7.dp,
                    )
                    .width(labelWidth),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = prayer.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active?.prayer == prayer) Gold else CompassMuted,
                    maxLines = 1,
                )
                Text(
                    text = formatClock(hour),
                    style = MaterialTheme.typography.labelSmall,
                    color = CompassMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * A small qibla dial for the space under the arc.
 *
 * The dial turns with the phone, and the **Kaaba is drawn on it** at the Qibla
 * bearing — so there is something to aim at rather than an abstract angle. The
 * gold needle at twelve o'clock is the phone's own heading: turn until the
 * needle sits on the Kaaba and the phone is facing the Qibla. The north tick
 * rotates with the same dial, so the learner can still read which way north is.
 */
@Composable
private fun MiniQiblaCompass(
    bearing: Double,
    azimuth: Float,
    modifier: Modifier = Modifier,
) {
    val gold = Gold
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            drawCircle(color = CompassGround, radius = radius)
            drawCircle(
                color = CompassRing,
                radius = radius - 1.dp.toPx(),
                style = Stroke(width = 2.dp.toPx()),
            )
            drawCircle(
                color = CompassRingFaint,
                radius = radius * 0.78f,
                style = Stroke(width = 1.dp.toPx()),
            )

            rotate(-azimuth) {
                for (degree in 0 until 360 step 30) {
                    rotate(degree.toFloat()) {
                        drawLine(
                            color = CompassRing,
                            start = Offset(center.x, center.y - radius * 0.86f),
                            end = Offset(center.x, center.y - radius * 0.95f),
                            strokeWidth = 1.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
                val north = Path().apply {
                    moveTo(center.x, center.y - radius * 0.68f)
                    lineTo(center.x - 4.dp.toPx(), center.y - radius * 0.79f)
                    lineTo(center.x + 4.dp.toPx(), center.y - radius * 0.79f)
                    close()
                }
                drawPath(north, CompassInk)

                // The Kaaba, pinned to the Qibla bearing on the turning dial.
                rotate(bearing.toFloat()) {
                    val cube = radius * 0.20f
                    val centre = Offset(center.x, center.y - radius * 0.70f)
                    val topLeft = Offset(centre.x - cube / 2f, centre.y - cube / 2f)
                    drawRect(
                        color = Color(0xFF0B1013),
                        topLeft = topLeft,
                        size = Size(cube, cube),
                    )
                    drawRect(
                        color = gold,
                        topLeft = Offset(topLeft.x, centre.y - cube * 0.12f),
                        size = Size(cube, cube * 0.26f),
                    )
                    drawRect(
                        color = CompassInk.copy(alpha = 0.45f),
                        topLeft = topLeft,
                        size = Size(cube, cube),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }

            // The phone's heading, fixed at twelve o'clock. Aligning this with
            // the Kaaba is the whole gesture.
            val tip = Offset(center.x, center.y - radius + 4.dp.toPx())
            drawLine(
                color = gold,
                start = tip,
                end = Offset(center.x, center.y - radius * 0.86f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            val needle = Path().apply {
                moveTo(center.x, tip.y + 1.dp.toPx())
                lineTo(center.x - 4.5.dp.toPx(), tip.y + 9.dp.toPx())
                lineTo(center.x + 4.5.dp.toPx(), tip.y + 9.dp.toPx())
                close()
            }
            drawPath(needle, gold)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${bearing.roundToInt()}°",
                style = MaterialTheme.typography.labelMedium,
                color = CompassInk,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = compassPoint(bearing),
                style = MaterialTheme.typography.labelSmall,
                color = Gold,
            )
        }
    }
}

/**
 * The middle card: what the clock says, the window that is open, and how long is
 * left in it.
 *
 * The arc above shows the shape of the day; this row is the same fact in words,
 * for the learner who wants the exact minute rather than a position on a curve.
 *
 * The card is never left with dashes in it. Between windows — after Isha, before
 * Fajr, or in the gap after a window closes — the **next** window is shown with
 * how long until it opens, because "nothing right now" is not an answer a learner
 * can act on. On a day that is not today there is no "current" anything, so the
 * day's own Fajr, span and Isha are shown instead.
 */
@Composable
internal fun SalahWindowCard(
    times: PrayerTimes,
    nowHour: Double,
    isToday: Boolean,
    modifier: Modifier = Modifier,
) {
    val active = if (isToday) times.prayerWindow(nowHour) else null
    val upcoming = if (isToday && active == null) {
        times.next(nowHour)?.let { times.windowFor(it) }
    } else {
        null
    }
    val shown = active ?: upcoming

    val fajr = times.hours(Prayer.FAJR)
    val isha = times.hours(Prayer.ISHA)
    val daySpan = if (fajr != null && isha != null) {
        "${formatClock(fajr)} – ${formatClock(isha)}"
    } else {
        "—"
    }

    val firstLabel = if (isToday) "Current Time" else "Fajr"
    val firstValue = if (isToday) {
        formatClock(nowHour)
    } else {
        fajr?.let(::formatClock) ?: "—"
    }

    val windowLabel = when {
        active != null -> "${active.prayer.label} Window"
        upcoming != null -> "${upcoming.prayer.label} Window"
        else -> "Window"
    }
    val windowValue = shown?.let { "${formatClock(it.start)} – ${formatClock(it.end)}" }
        ?: daySpan

    val tailLabel = when {
        !isToday -> "Isha"
        active != null -> "Time Left"
        upcoming != null -> "Opens In"
        else -> "Time Left"
    }
    val tailValue = when {
        !isToday -> isha?.let(::formatClock) ?: "—"
        active != null -> remainingLabel(active.remainingHours(nowHour))
        upcoming != null -> untilLabel(upcoming.start, nowHour)
        else -> "—"
    }

    AppCard(modifier = modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isToday) "Today" else "That day",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                Text(
                    text = if (isToday) formatClock(nowHour) else daySpan,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                WindowStat(
                    label = firstLabel,
                    value = firstValue,
                    modifier = Modifier.weight(1f),
                )
                WindowDivider()
                WindowStat(
                    label = windowLabel,
                    value = windowValue,
                    modifier = Modifier.weight(1.3f),
                )
                WindowDivider()
                WindowStat(
                    label = tailLabel,
                    value = tailValue,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun WindowStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = Primary,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSoft,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun WindowDivider() {
    Box(
        Modifier
            .width(1.dp)
            .height(34.dp)
            .background(InkFaint.copy(alpha = 0.25f)),
    )
}

/** "2h 25m" from a number of hours, rounded to the minute. */
private fun remainingLabel(hours: Double): String {
    val minutes = (hours * 60.0).roundToInt().coerceAtLeast(0)
    return when {
        minutes <= 1 -> "now"
        minutes < 60 -> "${minutes}m"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }
}

/** How long until a clock hour that may be on the far side of midnight. */
private fun untilLabel(start: Double, nowHour: Double): String {
    var delta = start - nowHour
    if (delta < 0) delta += 24.0
    return remainingLabel(delta)
}

/** The one live line: bearing, compass point, and the turn still required. */
private fun qiblaInstruction(bearing: Double, azimuth: Float): String {
    val point = compassPoint(bearing)
    val turn = relativeAngle(bearing, azimuth)
    val degrees = abs(turn).roundToInt()
    val instruction = when {
        degrees <= 4 -> "You are facing it"
        turn > 0 -> "Turn right $degrees°"
        else -> "Turn left $degrees°"
    }
    return "${bearing.roundToInt()}° $point · $instruction"
}

/** Signed shortest turn from the phone's top to the qibla, in −180..180. */
private fun relativeAngle(bearing: Double, azimuth: Float): Double {
    var delta = (bearing - azimuth) % 360.0
    if (delta > 180.0) delta -= 360.0
    if (delta < -180.0) delta += 360.0
    return delta
}

private val COMPASS_POINTS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

/** "NE" for a bearing of 45°. */
private fun compassPoint(bearing: Double): String {
    val index = (((bearing % 360.0 + 360.0) % 360.0) / 45.0).roundToInt() % 8
    return COMPASS_POINTS[index]
}
