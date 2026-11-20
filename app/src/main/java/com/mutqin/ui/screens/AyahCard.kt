package com.mutqin.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mutqin.audio.PlayingAyah
import com.mutqin.audio.QuranAudioPlayer
import com.mutqin.core.quran.Surah
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.MutedInk
import com.mutqin.ui.theme.OutlineWarm

/**
 * One ayah as a card: the text, its number, and the actions that ayah can do.
 *
 * Borrowed from the reference Quran apps, with one change that matters for a
 * memorisation app: the bookmark is not decoration. It is "mark this for
 * revision", which is the same thing the Ustadh asks for out loud, and it
 * persists between runs.
 */
@Composable
internal fun AyahCard(
    surah: Surah,
    verseIdx: Int,
    text: androidx.compose.ui.text.AnnotatedString,
    player: QuranAudioPlayer,
    isBookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Whether this ayah's audio is already on disk.
     *
     * The play button is only honest when the file exists: tapping play on a
     * missing file would refuse with an explanation, which is a worse experience
     * than offering the download that fixes it.
     */
    audioReady: Boolean = true,
    onDownload: (() -> Unit)? = null,
) {
    val isBismillah = surah.isBismillah(verseIdx)
    val ayah = surah.realAyahOf(verseIdx)
    val playing = player.playing == PlayingAyah(surah.id, ayah)
    val loading = player.isLoading && playing

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                // Ayah number, brass ring with Arabic-Indic digits so it reads
                // as part of the same ornament system as the U+06DD marker in
                // the text rather than a stray Latin "1" in a grey circle.
                if (!isBismillah) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .border(1.dp, Gold, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = toArabicDigits(ayah),
                            style = MaterialTheme.typography.labelMedium,
                            color = Gold,
                        )
                    }
                }
                Text(
                    text = if (isBismillah) "Bismillah" else "Ayah ${toArabicDigits(ayah)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedInk,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            val markers = remember(surah) { ayahInlineContent(surah) }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                AyahText(
                    text = text,
                    inlineContent = markers,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
            }

            if (!isBismillah) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            if (audioReady || onDownload == null) {
                                player.toggle(surah, verseIdx)
                            } else {
                                onDownload()
                            }
                        },
                    ) {
                        when {
                            loading -> CircularProgressIndicator(
                                Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            !audioReady -> Icon(
                                imageVector = Icons.Filled.CloudDownload,
                                contentDescription = "Download the recitation for this surah",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            else -> Icon(
                                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playing) "Stop" else "Play ayah $ayah",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(onClick = onToggleBookmark) {
                        Icon(
                            imageVector = if (isBookmarked) {
                                Icons.Filled.Bookmark
                            } else {
                                Icons.Filled.BookmarkBorder
                            },
                            contentDescription = if (isBookmarked) {
                                "Remove ayah $ayah from revision"
                            } else {
                                "Mark ayah $ayah for revision"
                            },
                            tint = if (isBookmarked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MutedInk
                            },
                        )
                    }
                }
            }
        }
    }
}