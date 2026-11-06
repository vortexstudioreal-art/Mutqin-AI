package com.itqan.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itqan.audio.PlayingAyah
import com.itqan.audio.rememberAudioPlayer
import com.itqan.core.quran.MushafViewMode
import com.itqan.core.quran.bundledSurahs
import com.itqan.data.StoreHolder
import com.itqan.ui.components.PageScaffold
import com.itqan.ui.theme.Gold
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.PrimarySoft

/**
 * **Recite**: read the mushaf and listen.
 *
 * No microphone and no grading — reciting from memory is the Memorize flow's
 * job. Mixing them is what made the original build feel like it was doing
 * neither.
 *
 * Presentation is deliberately fixed: one vertical column of ayat, no page
 * turning, no font-size controls, no reading-settings sheet. The brief asked for
 * a plain mushaf page and that is the whole point — a reader who has to configure
 * the page before reading it is not reading.
 *
 * The one preference that does apply is the mushaf style chosen in More → Quran
 * Settings. Both of its modes are vertical: [MushafViewMode.LIST] gives each ayah
 * its own card and controls, [MushafViewMode.MUSHAF] runs the surah together on
 * one page the way a printed copy reads. Neither ever scrolls sideways.
 *
 * Tapping an ayah plays it. The reciter is fixed to Mishary Alafasy, whose
 * everyayah.com recordings are what [com.itqan.core.quran.QuranAudio] addresses.
 */
@Composable
fun QuranReadScreen(
    surahId: Int,
    onBack: () -> Unit,
) {
    val surahs = remember { bundledSurahs }
    val surah = remember(surahId) { surahs.firstOrNull { it.id == surahId } ?: surahs.first() }

    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val audioPlayer = rememberAudioPlayer()

    val colors = ayahTextColors()
    val ayahTexts = remember(surah, colors) {
        surah.verses.indices.map { verseIdx ->
            buildAyahText(
                surah = surah,
                verseIdx = verseIdx,
                statuses = null,
                currentVerseIdx = -1,
                breathOn = true,
                colors = colors,
                tajweed = false,
            )
        }
    }

    PageScaffold(
        title = surah.name,
        subtitle = when (store.viewMode) {
            MushafViewMode.LIST -> "Recite · Mishary Alafasy"
            MushafViewMode.MUSHAF -> "Recite · Continuously"
        },
        headerAccessory = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Primary,
                )
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SurahHeaderCard(surah) }

            // Above the ayat, not among them — it is not an ayah, and
            // verses[0] holds the only copy of it.
            item { BismillahHeader(surah) }

            if (store.viewMode == MushafViewMode.MUSHAF) {
                item {
                    ContinuousPage(
                        surah = surah,
                        texts = ayahTexts,
                        player = audioPlayer,
                        isBookmarked = { ayah -> store.isBookmarked(surah.id, ayah) },
                        onToggleBookmark = { ayah -> store.toggleBookmark(surah.id, ayah) },
                    )
                }
            } else {
                itemsIndexed(
                    surah.ayahIndices(),
                    key = { _, idx -> surah.verses[idx].number },
                ) { _, verseIdx ->
                    val ayah = surah.realAyahOf(verseIdx)
                    AyahCard(
                        surah = surah,
                        verseIdx = verseIdx,
                        text = ayahTexts[verseIdx],
                        player = audioPlayer,
                        isBookmarked = store.isBookmarked(surah.id, ayah),
                        onToggleBookmark = { store.toggleBookmark(surah.id, ayah) },
                    )
                }
            }
        }
    }
}

/**
 * The whole surah on one page, plus controls for whichever ayah was tapped.
 *
 * Only the touched ayah gets a control strip. Putting a play and bookmark button
 * under every ayah is what turns a mushaf back into a list, which defeats the
 * reason for choosing this mode.
 */
@Composable
private fun ContinuousPage(
    surah: com.itqan.core.quran.Surah,
    texts: List<androidx.compose.ui.text.AnnotatedString>,
    player: com.itqan.audio.QuranAudioPlayer,
    isBookmarked: (Int) -> Boolean,
    onToggleBookmark: (Int) -> Unit,
) {
    var focused by remember(surah.id) { mutableStateOf<Int?>(null) }
    val markers = remember(surah) { ayahInlineContent(surah) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            surah.ayahIndices().forEach { verseIdx ->
                val ayah = surah.realAyahOf(verseIdx)
                val playing = player.playing == PlayingAyah(surah.id, ayah)
                Column {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (playing) PrimarySoft else Color.Transparent)
                                .clickable {
                                    focused = verseIdx
                                    player.toggle(surah, verseIdx)
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        ) {
                            AyahText(
                                text = texts[verseIdx],
                                inlineContent = markers,
                            )
                        }
                    }

                    if (focused == verseIdx) {
                        AyahActionStrip(
                            ayah = ayah,
                            playing = playing,
                            bookmarked = isBookmarked(ayah),
                            onPlay = { player.toggle(surah, verseIdx) },
                            onBookmark = { onToggleBookmark(ayah) },
                        )
                    }
                }
            }
        }
    }
}

/** Play state and the bookmark toggle for the one ayah the reader touched. */
@Composable
private fun AyahActionStrip(
    ayah: Int,
    playing: Boolean,
    bookmarked: Boolean,
    onPlay: () -> Unit,
    onBookmark: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Text(
            text = "Ayah $ayah",
            style = MaterialTheme.typography.labelSmall,
            color = Gold,
        )
        Spacer(Modifier.width(6.dp))
        IconButton(onClick = onPlay, modifier = Modifier.size(30.dp)) {
            Icon(
                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Stop ayah $ayah" else "Play ayah $ayah",
                tint = Primary,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onBookmark, modifier = Modifier.size(30.dp)) {
            Icon(
                imageVector = if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription = if (bookmarked) {
                    "Remove ayah $ayah from revision"
                } else {
                    "Mark ayah $ayah for revision"
                },
                tint = if (bookmarked) Primary else InkSoft,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
