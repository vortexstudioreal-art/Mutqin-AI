package com.mutqin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutqin.audio.AudioStore
import com.mutqin.audio.QuranAudioPlayer
import com.mutqin.core.goal.QuranGoal
import com.mutqin.core.quran.MushafViewMode
import com.mutqin.core.quran.QuranTextSize
import com.mutqin.core.quran.QuranTransliteration
import com.mutqin.core.quran.Surah
import com.mutqin.ui.components.ListeningWave
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft

/**
 * The way out of a reading screen, and nothing else.
 *
 * The reader used to open under a two-row header: a back arrow, a view switch, a
 * download button, then pills naming the surah and the juz. On a phone that spent
 * a tenth of the screen on chrome the page already states in print — the running
 * head inside the plate names the surah and the juz, the way the Madinah edition
 * does. The learner asked for the Quran to be full screen while reading, so the
 * header is gone and this one floating control is what remains: a paper disc that
 * sits in the margin and does not push the page down.
 *
 * Everything the header carried still exists — the view switch and the download
 * moved into the reciter sheet behind the "more" button in [QariBar].
 */
@Composable
internal fun ReaderExit(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(6.dp)
            .size(38.dp)
            .clip(CircleShape)
            .background(Cream.copy(alpha = 0.82f))
            .border(0.8.dp, Gold.copy(alpha = 0.55f), CircleShape)
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Leave the page",
            tint = Primary,
            modifier = Modifier.size(19.dp),
        )
    }
}

/**
 * The goal strip above the page: what is being recited, how far it has come,
 * and the one control that starts listening.
 *
 * The mic is the only affordance here. Everything else is status, because a
 * reader opened from a goal is already committed to that goal; offering to edit
 * it or choose another would be a second decision in the middle of a recitation.
 */
@Composable
internal fun GoalRecitationBar(
    goal: QuranGoal,
    isReciting: Boolean,
    available: Boolean,
    warning: String?,
    onMic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = goal.progress()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (goal.isComplete) GoldWash else PrimarySoft)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (goal.isComplete) {
                        "Goal complete \u00b7 +10 Ajr"
                    } else {
                        "${goal.type.label} \u00b7 ${goal.range.label()}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (goal.isComplete) GoldDeep else Primary,
                    maxLines = 1,
                )
                Text(
                    text = if (goal.isComplete) {
                        "Every ayah in this range is covered."
                    } else {
                        "${progress.covered} of ${progress.total} ayat \u00b7 " +
                            if (isReciting) "Listening\u2026" else "Tap the mic and recite"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                    maxLines = 1,
                )
            }
            if (!goal.isComplete) {
                IconButton(onClick = onMic, enabled = available) {
                    Icon(
                        imageVector = if (isReciting) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = if (isReciting) {
                            "Stop reciting"
                        } else {
                            "Recite for this goal"
                        },
                        tint = when {
                            !available -> InkFaint
                            isReciting -> GoldDeep
                            else -> Primary
                        },
                    )
                }
            }
        }
        if (warning != null && !goal.isComplete) {
            Text(
                text = warning,
                style = MaterialTheme.typography.labelSmall,
                color = GoldDeep,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** "Mushaf | List" — the style, not the printed edition. */
@Composable
internal fun ViewModeSwitch(
    mode: MushafViewMode,
    onChange: (MushafViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(PrimarySoft)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MushafViewMode.entries.forEach { option ->
            val selected = option == mode
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) Primary else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { if (!selected) onChange(option) }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) OnPrimary else Primary,
                )
            }
        }
    }
}

/**
 * The reciter bar under the page: monogram, play/pause, loop, more.
 *
 * One row and one progress hairline. The old bar was a card with a download
 * prompt, a speed row and a stop button stacked under the Quran; it took a third
 * of the screen on a phone. Speed and stop moved into the "more" sheet, which is
 * where a control used once per sitting belongs.
 */
@Composable
internal fun QariBar(
    player: QuranAudioPlayer,
    surah: Surah,
    complete: Boolean,
    download: AudioStore.DownloadState?,
    onDownload: () -> Unit,
    loop: Boolean,
    onToggleLoop: () -> Unit,
    onPlayPage: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playing = player.playing

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Cream)
            .padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 4.dp),
    ) {
        if (!complete) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Recitation for ${surah.name}",
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                    )
                    Text(
                        text = if (download?.running == true) {
                            "${download.done} of ${download.total} ayat downloaded"
                        } else {
                            "Mishary Alafasy · one download, then offline"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                    )
                }
                TextButton(onClick = onDownload, enabled = download?.running != true) {
                    Text(if (download?.running == true) "Downloading…" else "Download")
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The reciter mark carries the sound when it is playing: the same
                // breathing bars the hadith and dua entries use, so "audio is
                // running" is one visual across the app rather than three.
                ReciterAvatar()
                if (playing != null && !player.isPaused) {
                    Spacer(Modifier.width(6.dp))
                    ListeningWave(
                        active = true,
                        color = Gold,
                        bars = 3,
                        barWidth = 2.dp,
                        height = 22.dp,
                    )
                    Spacer(Modifier.width(2.dp))
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Mishary Alafasy",
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                        maxLines = 1,
                    )
                    Text(
                        text = when {
                            player.isPaused -> "Paused · Ayah ${playing?.ayah}"
                            playing != null -> buildString {
                                append("Ayah ${playing.ayah}")
                                when {
                                    player.repeatCount == 0 -> append(" · looping")
                                    player.repeatCount > 1 -> append(
                                        " · pass ${player.completedPasses + 1} of ${player.repeatCount}",
                                    )
                                }
                            }
                            else -> "Tap play to hear this page"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (playing != null) GoldDeep else InkFaint,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = onPlayPage) {
                    Icon(
                        imageVector = if (playing != null && !player.isPaused) {
                            Icons.Filled.Pause
                        } else {
                            Icons.Filled.PlayArrow
                        },
                        contentDescription = when {
                            player.isPaused -> "Resume"
                            playing != null -> "Pause"
                            else -> "Play this page"
                        },
                        tint = Primary,
                    )
                }
                IconButton(onClick = onToggleLoop) {
                    Icon(
                        Icons.Filled.Repeat,
                        contentDescription = if (loop) "Loop is on" else "Loop this page",
                        tint = if (loop) GoldDeep else InkFaint,
                    )
                }
                IconButton(onClick = onMore) {
                    Icon(
                        Icons.Filled.MoreHoriz,
                        contentDescription = "More reciter controls",
                        tint = InkSoft,
                    )
                }
            }

            // A hairline, not a seek bar. It answers "is the voice moving" at a
            // glance without inviting a drag on a 4dp target. The tick at the
            // head of the fill is what makes the movement legible at this
            // thickness — a bare bar reads as a divider.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(InkFaint.copy(alpha = 0.16f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(player.progress.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(if (playing != null) Gold else InkFaint.copy(alpha = 0.3f)),
                )
            }
            if (playing != null && !player.isPaused) {
                Text(
                    text = "LISTENING · ${(player.progress * 100).toInt().coerceIn(0, 100)}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldDeep.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }

        player.error?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** The reciter, as a drawn brass medallion rather than an unlicensed photo. */
@Composable
internal fun ReciterAvatar(size: Dp = 36.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(PrimarySoft)
            .border(1.dp, Gold.copy(alpha = 0.65f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "MA",
            style = MaterialTheme.typography.labelMedium,
            color = Primary,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * Turn the page with a horizontal swipe.
 *
 * A printed mushaf is turned, not scrolled, so the gesture is the primary way
 * through the Quran and the chevrons are the discoverable fallback. The drag
 * threshold is 90 px: lower and a finger resting on the page during recitation
 * turns it; higher and the gesture feels unresponsive on a thick phone.
 *
 * ## The direction is the opposite of a phone app, on purpose
 *
 * In an Arabic book the next page is to the **left** of the current one, so the
 * left leaf is flipped rightwards. Dragging right therefore advances. The old
 * mapping was copied from a left-to-right app and landed the learner on the
 * page that should have been on the right — the exact inversion this fixes.
 *
 * The callbacks are wrapped in [rememberUpdatedState] because the pointer loop
 * is installed once. Keying it on the lambdas would restart the detector on
 * every recomposition — including mid-drag, when the qari highlight updates.
 */
@Composable
internal fun Modifier.pageSwipe(
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
): Modifier {
    val next by rememberUpdatedState(onNextPage)
    val previous by rememberUpdatedState(onPreviousPage)
    return pointerInput(Unit) {
        var drag = 0f
        detectHorizontalDragGestures(
            onDragEnd = {
                // Rightward drag = flip the left leaf = forward, in RTL.
                if (drag > 90f) next() else if (drag < -90f) previous()
                drag = 0f
            },
            onHorizontalDrag = { _, amount -> drag += amount },
        )
    }
}

/** Page turns, with the folio always visible so a turn has feedback. */
@Composable
internal fun PageTurnBar(
    pageNumber: Int,
    pageCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    /** The printed mushaf folio, shown instead of the within-surah counter. */
    folio: Int? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onPrevious, enabled = pageNumber > 1) {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = "Previous page",
                tint = if (pageNumber > 1) Primary else InkFaint.copy(alpha = 0.4f),
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(PrimarySoft)
                .padding(horizontal = 12.dp, vertical = 3.dp),
        ) {
            Text(
                text = if (folio != null) {
                    "Page $folio \u00b7 $pageNumber of $pageCount"
                } else {
                    "Page $pageNumber of $pageCount"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
            )
        }
        IconButton(onClick = onNext, enabled = pageNumber < pageCount) {
            Icon(
                Icons.Filled.ChevronLeft,
                contentDescription = "Next page",
                tint = if (pageNumber < pageCount) Primary else InkFaint.copy(alpha = 0.4f),
            )
        }
    }
}

/**
 * Speed, stop, the page view, and a plain statement of what the reciter is.
 *
 * The Mushaf/List switch and the surah download used to live in the reader's
 * header. When the header went, they came here rather than disappearing: this
 * sheet is already the reader's one "everything else" surface, and a learner who
 * wants the list view should not have to leave the page to find it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReciterMoreSheet(
    player: QuranAudioPlayer,
    loop: Boolean,
    onToggleLoop: () -> Unit,
    viewMode: MushafViewMode,
    onViewMode: (MushafViewMode) -> Unit,
    textSize: QuranTextSize,
    onTextSize: (QuranTextSize) -> Unit,
    showDownload: Boolean,
    downloading: Boolean,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Cream,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReciterAvatar(size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Mishary Alafasy",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = "Offline recitation, downloaded to this device",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                    )
                }
            }

            Text(
                text = "Page",
                style = MaterialTheme.typography.labelMedium,
                color = InkFaint,
                modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewModeSwitch(mode = viewMode, onChange = onViewMode)
                if (showDownload) {
                    if (downloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Primary,
                        )
                    } else {
                        IconButton(onClick = onDownload) {
                            Icon(
                                Icons.Filled.CloudDownload,
                                contentDescription = "Download this surah's recitation",
                                tint = Primary,
                            )
                        }
                    }
                }
            }

            Text(
                text = "Text size",
                style = MaterialTheme.typography.labelMedium,
                color = InkFaint,
                modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    QuranTextSize.SMALL,
                    QuranTextSize.NORMAL,
                    QuranTextSize.LARGE,
                ).forEach { size ->
                    val selected = textSize == size
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) Primary else PrimarySoft)
                            .clickable { onTextSize(size) }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = size.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) OnPrimary else Primary,
                        )
                    }
                }
            }

            Text(
                text = "Speed",
                style = MaterialTheme.typography.labelMedium,
                color = InkFaint,
                modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.75f, 1f, 1.25f).forEach { rate ->
                    val selected = player.speed == rate
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) Primary else PrimarySoft)
                            .clickable { player.changeSpeed(rate) }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "${(rate * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) OnPrimary else Primary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PrimarySoft.copy(alpha = 0.6f))
                    .clickable { onToggleLoop() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Repeat,
                    contentDescription = null,
                    tint = if (loop) GoldDeep else InkSoft,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Loop this page",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink,
                    )
                    Text(
                        text = if (loop) "On — stops only when you stop it" else "Off — one pass",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                    )
                }
            }

            TextButton(
                onClick = { player.stop(); onDismiss() },
                modifier = Modifier.padding(top = 10.dp),
            ) {
                Icon(Icons.Filled.Stop, contentDescription = null, tint = InkSoft, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Stop the reciter", color = InkSoft)
            }
        }
    }
}

/**
 * What a tap on an ayah offers: bookmark, tafsir, transliteration.
 *
 * The transliteration is labelled approximate because it is a rule-based
 * reading, not a tajweed authority. Tafsir is shown as an honest "not bundled"
 * note: inventing a gloss would be worse than saying nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AyahActionsSheet(
    surah: Surah,
    verseIdx: Int,
    bookmarked: Boolean,
    playing: Boolean,
    audioReady: Boolean,
    onToggleBookmark: () -> Unit,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onAddToAzkar: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val verse = surah.verses[verseIdx]
    val transliteration = remember(surah, verseIdx) {
        QuranTransliteration.of(verse.text)
    }
    val markers = remember(surah) { ayahInlineContent(surah) }
    var showTafsir by remember(verseIdx) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Cream,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 30.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = surah.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = "Ayah ${surah.realAyahOf(verseIdx)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldDeep,
                    )
                }
                IconButton(onClick = onToggleBookmark) {
                    Icon(
                        imageVector = if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark this ayah",
                        tint = if (bookmarked) GoldDeep else InkSoft,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream)
                    .border(1.dp, Gold.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                    .padding(14.dp),
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides
                        androidx.compose.ui.unit.LayoutDirection.Rtl,
                ) {
                    AyahText(
                        text = buildAyahText(
                            surah = surah,
                            verseIdx = verseIdx,
                            statuses = null,
                            currentVerseIdx = -1,
                            breathOn = true,
                            colors = ayahTextColors(),
                        ),
                        inlineContent = markers,
                    )
                }
            }

            Text(
                text = "Transliteration · approximate",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                modifier = Modifier.padding(top = 16.dp),
            )
            Text(
                text = transliteration,
                style = MaterialTheme.typography.bodyLarge,
                color = InkSoft,
                modifier = Modifier.padding(top = 4.dp),
            )

            Row(
                modifier = Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = { showTafsir = !showTafsir }) {
                    Text(if (showTafsir) "Hide tafsir" else "Tafsir", color = Primary)
                }
                TextButton(onClick = onAddToAzkar) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkAdd,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Add to Bookmark", color = Primary)
                }
                TextButton(
                    onClick = {
                        if (audioReady) onPlay() else onDownload()
                    },
                ) {
                    Icon(
                        imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            !audioReady -> "Download this surah"
                            playing -> "Pause"
                            else -> "Play this ayah"
                        },
                        color = Primary,
                    )
                }
            }

            if (showTafsir) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GoldWash)
                        .padding(14.dp),
                ) {
                    Text(
                        text = "Tafsir is not bundled with Mutqin yet. The app will not " +
                            "invent a commentary: this space stays empty until a checked, " +
                            "offline tafsir is added.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (bookmarked) CorrectGreen.copy(alpha = 0.10f)
                        else PrimarySoft.copy(alpha = 0.55f),
                    )
                    .clickable { onToggleBookmark() }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = null,
                    tint = if (bookmarked) CorrectGreen else Primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (bookmarked) "Bookmarked" else "Bookmark this ayah",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (bookmarked) CorrectGreen else Ink,
                )
            }
        }
    }
}
