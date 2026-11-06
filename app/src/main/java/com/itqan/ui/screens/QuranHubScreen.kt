package com.itqan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.itqan.core.quran.Surah
import com.itqan.core.quran.bundledSurahs
import com.itqan.ui.components.AppCard
import com.itqan.ui.components.PageScaffold
import com.itqan.ui.components.PillShape
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkFaint
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.PrimarySoft

/**
 * The Quran tab is a chooser, not a mode switch.
 *
 * Recite and Memorize were the only two modes when this screen was a segmented
 * toggle, but they are not the only two things the Quran section does. A
 * vertical list of destinations grows by one row per mode without redesigning
 * the tab, and each mode gets the whole screen instead of sharing it with a
 * control strip.
 */
@Composable
fun QuranHubScreen(
    onOpenRecite: () -> Unit,
    onOpenMemorize: () -> Unit,
    onOpenRevision: () -> Unit,
) {
    PageScaffold(title = "Quran", subtitle = "Recite \u00b7 Memorize \u00b7 Revise") {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 16.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ModeCard(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = "Recite",
                    body = "Read and listen to all 114 surahs.",
                    onClick = onOpenRecite,
                )
            }
            item {
                ModeCard(
                    icon = Icons.Filled.Star,
                    title = "Memorize",
                    body = "Your hifz dashboard and daily lessons.",
                    onClick = onOpenMemorize,
                )
            }
            item {
                ModeCard(
                    icon = Icons.Filled.RecordVoiceOver,
                    title = "Revision",
                    body = "Read from Al-Fatiha while the Ustadh corrects you.",
                    onClick = onOpenRevision,
                )
            }
        }
    }
}

/** One destination: icon, name, what it is for, and a chevron. */
@Composable
private fun ModeCard(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
) {
    AppCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(PrimarySoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = InkFaint,
            )
        }
    }
}

/** The 114-surah table of contents, for reading. */
@Composable
fun ReciteScreen(
    onOpenSurah: (Int) -> Unit,
    onBack: () -> Unit,
) {
    PageScaffold(
        title = "Recite",
        subtitle = "All 114 surahs",
        headerAccessory = { BackButton(onBack) },
    ) {
        ReciteSurahList(onOpenSurah = onOpenSurah)
    }
}

/** The Memorize dashboard, as its own screen rather than half of the Quran tab. */
@Composable
fun MemorizeScreen(
    onStartSurah: (Int) -> Unit,
    onBack: () -> Unit,
) {
    PageScaffold(
        title = "Memorize",
        subtitle = "Your hifz dashboard",
        headerAccessory = { BackButton(onBack) },
    ) {
        MemorizeDashboard(onStartSurah = onStartSurah)
    }
}

@Composable
internal fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            tint = Primary,
        )
    }
}

/**
 * All 114 surahs, for reading.
 *
 * Number, Arabic name, transliterated name and juz — the four things needed to
 * find a surah. The Arabic name is the one a learner actually recognises, so it
 * carries the visual weight.
 */
@Composable
private fun ReciteSurahList(onOpenSurah: (Int) -> Unit) {
    val surahs = remember { bundledSurahs }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(surahs, key = { it.id }) { surah ->
            SurahListRow(
                surah = surah,
                onClick = { onOpenSurah(surah.id) },
            )
        }
    }
}

/**
 * One row in a surah list: number, names, juz, and whatever the caller puts on
 * the right.
 */
@Composable
internal fun SurahListRow(
    surah: Surah,
    onClick: (() -> Unit)?,
    trailing: @Composable (() -> Unit) = {},
) {
    AppCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(PillShape)
                    .background(PrimarySoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${surah.id}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = surah.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                Text(
                    text = "Juz ${surah.juz} \u00b7 ${surah.ayahCount} verses",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = surah.nameArabic,
                    style = MaterialTheme.typography.titleMedium,
                    color = Primary,
                )
            }
            trailing()
        }
    }
}
