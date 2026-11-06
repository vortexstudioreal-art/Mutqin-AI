package com.itqan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itqan.audio.rememberAudioPlayer
import com.itqan.core.quran.bundledSurahs
import com.itqan.data.StoreHolder
import com.itqan.ui.components.AppCard
import com.itqan.ui.components.DraggableMicButton
import com.itqan.ui.components.PageScaffold
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.WeakAmber
import com.itqan.ui.theme.WrongRed

/**
 * **Revision**: read the Quran straight through while the Ustadh listens.
 *
 * This is the flow for someone who already knows the words: no hiding, no
 * stages, no lesson plan. The mic grades what is recited as it goes, the words
 * that were missed turn red, and the Ustadh speaks the correction. It opens at
 * Al-Fatiha because that is where a reading of the Quran begins, and moves on
 * surah by surah from there.
 *
 * Unlike Recite, this screen does not use the mushaf-style preference: a
 * revision sitting is one ayah per card, because the grade belongs to the ayah
 * and needs room to be seen.
 */
@Composable
fun RevisionScreen(onBack: () -> Unit) {
    val surahs = remember { bundledSurahs }
    var surahId by rememberSaveable { mutableIntStateOf(1) }
    val surah = remember(surahId) {
        surahs.firstOrNull { it.id == surahId } ?: surahs.first()
    }

    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val player = rememberAudioPlayer()
    val reciter = rememberSurahReciter(surah)
    val state by reciter.vm.state.collectAsStateWithLifecycle()

    val colors = ayahTextColors()
    val ayat = remember(surah) { surah.ayahIndices() }
    val listState = rememberLazyListState()

    val texts = remember(surah, state.wordStatuses, state.currentVerseIdx, state.isReciting, colors) {
        ayat.associateWith { idx ->
            buildAyahText(
                surah = surah,
                verseIdx = idx,
                statuses = state.wordStatuses.getOrNull(idx),
                currentVerseIdx = if (state.isReciting) state.currentVerseIdx else -1,
                breathOn = true,
                colors = colors,
            )
        }
    }

    val micGate = rememberMicGate(
        onGranted = { reciter.vm.toggle() },
        onDenied = { reciter.vm.reportPermissionDenied() },
    )

    // A new surah starts at its first ayah, not wherever the last one was scrolled.
    LaunchedEffect(surahId) { listState.scrollToItem(0) }

    val error = state.error
    val subtitle = if (state.isReciting) {
        "Revision \u00b7 Ayah ${surah.realAyahOf(state.currentVerseIdx)}"
    } else {
        "Revision \u00b7 Ustadh listens"
    }

    Box(Modifier.fillMaxSize()) {
        PageScaffold(
            title = surah.name,
            subtitle = subtitle,
            headerAccessory = { BackButton(onBack) },
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = LIST_BOTTOM_PADDING),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { SurahHeaderCard(surah) }
                item { BismillahHeader(surah) }

                if (!reciter.available) {
                    item {
                        NoteCard(
                            text = "No Arabic speech engine is ready. Open More \u2192 Speech Engine " +
                                "to download one; until then the mic cannot grade your recitation.",
                            tone = WeakAmber,
                        )
                    }
                } else if (reciter.warning != null) {
                    item { NoteCard(text = reciter.warning!!, tone = WeakAmber) }
                }

                if (error != null) {
                    item { NoteCard(text = error, tone = WrongRed) }
                }

                if (state.mistakes.isNotEmpty()) {
                    val ayahs = state.mistakes.sorted().joinToString(", ") { it.toString() }
                    item {
                        NoteCard(
                            text = "The Ustadh marked ayah $ayahs for revision.",
                            tone = WeakAmber,
                        )
                    }
                }

                if (state.ustadhVoiceMissing) {
                    item {
                        NoteCard(
                            text = "The Ustadh's English voice is not installed, so corrections " +
                                "appear as word colours only.",
                            tone = InkSoft,
                        )
                    }
                }

                itemsIndexed(
                    ayat,
                    key = { _, idx -> surah.verses[idx].number },
                ) { _, idx ->
                    AyahCard(
                        surah = surah,
                        verseIdx = idx,
                        text = texts.getValue(idx),
                        player = player,
                        isBookmarked = store.isBookmarked(surah.id, surah.realAyahOf(idx)),
                        onToggleBookmark = { store.toggleBookmark(surah.id, surah.realAyahOf(idx)) },
                    )
                }

                if (surahId < surahs.size) {
                    val next = surahs.first { it.id == surahId + 1 }
                    item {
                        NextSurahCard(name = next.name) { surahId += 1 }
                    }
                }
            }
        }

        DraggableMicButton(
            isListening = state.isReciting,
            isPaused = state.isPaused,
            isUstadhSpeaking = state.ustadhSpeaking,
            // Deliberately always enabled: if the engine cannot run, the tap
            // must explain that rather than sit there looking broken.
            enabled = true,
            onStartStop = {
                if (state.ustadhSpeaking) reciter.vm.skipUstadh() else micGate()
            },
            onPause = reciter.vm::pauseReciting,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = NAV_BAR_CLEARANCE),
        )
    }
}

/** A quiet inline remark: engine state, mistakes, or a missing voice. */
@Composable
private fun NoteCard(text: String, tone: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tone.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = tone,
        )
    }
}

/** The way out of Al-Fatiha: carry the sitting into the next surah. */
@Composable
private fun NextSurahCard(name: String, onNext: () -> Unit) {
    AppCard(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Continue to $name",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                Text(
                    text = "Carry on reading",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            }
            Text(
                text = "Next",
                style = MaterialTheme.typography.bodyMedium,
                color = Primary,
            )
        }
    }
}
