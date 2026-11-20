package com.mutqin.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.core.hifz.memorisedAyahsBySurah
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.PillShape
import com.mutqin.ui.components.ProgressBar
import com.mutqin.ui.components.ProgressRing
import com.mutqin.ui.theme.CardAlt
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OutlineWarm
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import kotlin.math.cos
import kotlin.math.sin

/** How far a surah has got, as the dashboard needs to show it. */
private enum class SurahStatus { DONE, IN_PROGRESS, NOT_STARTED }

/**
 * The Memorize dashboard.
 *
 * Not a second surah list. Reading wants a table of contents; memorising wants
 * "how far have I got and what do I do next", so this leads with overall progress
 * and then marks every surah with its own state — Done, a percentage, or Start.
 *
 * Progress is *coverage*: the share of a surah's ayat appeared in at least one
 * completed session. See `memorisedAyahsBySurah`.
 */
@Composable
fun MemorizeDashboard(onStartSurah: (Int) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val surahs = remember { bundledSurahs }
    val plan = remember(store.planRevision) { store.planFor(surahs) }

    val covered = remember(plan) { memorisedAyahsBySurah(plan.sessions) }

    var query by remember { mutableStateOf("") }

    val visible = remember(query, covered) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            surahs
        } else {
            surahs.filter { surah ->
                surah.name.lowercase().contains(q) ||
                    surah.nameArabic.contains(query.trim()) ||
                    surah.id.toString() == q
            }
        }
    }

    val completedSurahs = remember(covered) {
        surahs.count { surah -> (covered[surah.id]?.size ?: 0) >= surah.ayahCount }
    }
    val overall = completedSurahs.toFloat() / surahs.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { HifzProgressCard(completedSurahs = completedSurahs, totalSurahs = surahs.size, overall = overall) }

        item { SearchField(query = query, onQueryChange = { query = it }) }

        item { SurahListHeading(count = visible.size) }

        if (visible.isEmpty()) {
            item {
                Text(
                    text = "No surah matches \u201c$query\u201d.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        items(visible, key = { it.id }) { surah ->
            val memorised = covered[surah.id]?.size ?: 0
            val status = when {
                memorised >= surah.ayahCount -> SurahStatus.DONE
                memorised > 0 -> SurahStatus.IN_PROGRESS
                else -> SurahStatus.NOT_STARTED
            }
            HifzSurahRow(
                surah = surah,
                status = status,
                fraction = memorised.toFloat() / surah.ayahCount,
                percent = (memorised * 100) / surah.ayahCount,
                onClick = { onStartSurah(surah.id) },
            )
        }
    }
}

/**
 * The hero card: how much of the Quran is memorised, as a bar and a ring.
 *
 * Two encodings of one number on purpose — the bar is read at a glance while
 * scrolling, the ring is the thing the eye lands on first. The fill runs teal to
 * gold so it belongs to both halves of the palette rather than picking a side.
 */
@Composable
private fun HifzProgressCard(completedSurahs: Int, totalSurahs: Int, overall: Float) {
    val percent = (overall * 100).toInt()
    val gradient = Brush.horizontalGradient(listOf(Primary, Gold))
    val track = OutlineWarm

    AppCard(container = PrimarySoft) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Hifz Progress",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$completedSurahs of $totalSurahs Surahs Memorized",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
                Spacer(Modifier.height(14.dp))
                ProgressBar(
                    progress = overall,
                    height = 8.dp,
                    trackColor = track,
                    progressBrush = gradient,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "$percent% Complete",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                    Spacer(Modifier.weight(1f))
                    PercentChip(percent)
                }
            }
            Spacer(Modifier.width(16.dp))
            Box(contentAlignment = Alignment.Center) {
                ProgressRing(
                    progress = overall,
                    size = 76.dp,
                    strokeWidth = 8.dp,
                    trackColor = track,
                    progressColor = Gold,
                )
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Ink,
                )
            }
        }
    }
}

@Composable
private fun PercentChip(percent: Int) {
    Box(
        modifier = Modifier
            .clip(PillShape)
            .background(GoldWash)
            .border(1.dp, Gold, PillShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$percent%",
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Gold,
        )
    }
}

/** A pill-shaped search field, so it reads as a control rather than a form. */
@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = {
            Text(
                text = "Search surah name or number",
                style = MaterialTheme.typography.bodyMedium,
                color = InkFaint,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = InkFaint,
                modifier = Modifier.size(20.dp),
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        shape = PillShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = CardAlt,
            unfocusedContainerColor = CardAlt,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = Ink,
            unfocusedTextColor = Ink,
            cursorColor = Primary,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
}

@Composable
private fun SurahListHeading(count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 14.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                text = "Surahs",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
            )
            Text(
                text = "$count shown",
                style = MaterialTheme.typography.bodyMedium,
                color = InkFaint,
            )
        }
        FreePill()
    }
}

/** "All Free ✓" — gold, because it is a claim worth noticing, not a status. */
@Composable
private fun FreePill() {
    Row(
        modifier = Modifier
            .clip(PillShape)
            .background(GoldWash)
            .border(1.dp, Gold, PillShape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "All Free",
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Gold,
        )
        Text(
            text = " \u2713",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = Gold,
        )
    }
}

/**
 * One surah: an eight-point star, the name, and its state on the right.
 *
 * The star is the same shape in all three states, filled or outlined, so a list
 * of them reads as a row of medals rather than three different icons.
 */
@Composable
private fun HifzSurahRow(
    surah: Surah,
    status: SurahStatus,
    fraction: Float,
    percent: Int,
    onClick: () -> Unit,
) {
    val number = surah.id.toString().padStart(2, '0')
    val progressColor = Primary
    val trackColor = OutlineWarm
    val subtitle = buildString {
        append("${surah.ayahCount} Verses \u00b7 Juz ${surah.juz}")
        if (status == SurahStatus.DONE) append(" \u00b7 Completed")
    }

    AppCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SurahStar(status = status)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "$number. ${surah.name}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            SurahAction(
                status = status,
                fraction = fraction,
                percent = percent,
                onClick = onClick,
                progressColor = progressColor,
                trackColor = trackColor,
            )
        }
    }
}

@Composable
private fun SurahAction(
    status: SurahStatus,
    fraction: Float,
    percent: Int,
    onClick: () -> Unit,
    progressColor: Color,
    trackColor: Color,
) {
    when (status) {
        SurahStatus.DONE -> Text(
            text = "\u2713 Done",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = CorrectGreen,
        )

        SurahStatus.IN_PROGRESS -> Column(
            modifier = Modifier.width(64.dp),
            horizontalAlignment = Alignment.End,
        ) {
            ProgressBar(
                progress = fraction,
                height = 5.dp,
                trackColor = trackColor,
                progressColor = progressColor,
            )
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = InkSoft,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        SurahStatus.NOT_STARTED -> Box(
            modifier = Modifier
                .clip(PillShape)
                .border(1.dp, progressColor, PillShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Start",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = progressColor,
            )
        }
    }
}

/** The rub-el-hizb-style star: filled on completion, outlined before it. */
@Composable
private fun SurahStar(status: SurahStatus) {
    val primary = Primary
    val gold = Gold
    val soft = PrimarySoft
    val line = OutlineWarm

    Canvas(Modifier.size(40.dp)) {
        val path = starPath(size.width, size.height)
        when (status) {
            SurahStatus.DONE -> drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colors = listOf(primary, gold),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )

            SurahStatus.IN_PROGRESS -> {
                drawPath(path = path, color = soft)
                drawPath(path = path, color = primary, style = Stroke(width = 1.6.dp.toPx()))
            }

            SurahStatus.NOT_STARTED -> drawPath(
                path = path,
                color = line,
                style = Stroke(width = 1.6.dp.toPx()),
            )
        }
    }
}

/** A sixteen-vertex (eight-point) star inscribed in the drawing area. */
private fun starPath(width: Float, height: Float): Path {
    val cx = width / 2f
    val cy = height / 2f
    val outer = minOf(width, height) / 2f
    val inner = outer * 0.62f
    val path = Path()

    repeat(16) { i ->
        val angle = (-Math.PI / 2.0) + i * (Math.PI / 8.0)
        val radius = if (i % 2 == 0) outer else inner
        val x = cx + (radius * cos(angle)).toFloat()
        val y = cy + (radius * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}
