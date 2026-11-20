package com.mutqin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.mutqin.audio.AudioStoreHolder
import com.mutqin.audio.PlayingAyah
import com.mutqin.audio.rememberAudioPlayer
import com.mutqin.core.quran.MushafViewMode
import com.mutqin.core.quran.QuranPages
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.DraggableMicButton
import com.mutqin.ui.components.MemmuMascot
import com.mutqin.ui.components.MemmuMood
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.WeakAmber
import com.mutqin.ui.theme.WrongRed

/**
 * **Revision**: the same mushaf page as Recite, with the Ustadh listening.
 *
 * The layout was the complaint: Revision used to be a stack of per-ayah cards
 * while Recite was a printed page, so the two halves of the Quran tab looked
 * like different apps. Now both open on the same full-screen surface. The grade
 * still belongs to the word — wrong words turn red, weak ones amber, correct
 * ones green — and the page follows the ayah being recited.
 *
 * The mic stays. Reading from memory is the point; the qari bar underneath is
 * for hearing the passage before or after, not during, the sitting.
 */
@Composable
fun RevisionScreen(
    surahId: Int,
    onBack: () -> Unit,
) {
    val surahs = remember { bundledSurahs }
    var currentId by rememberSaveable { mutableIntStateOf(surahId) }
    val surah = remember(currentId) {
        surahs.firstOrNull { it.id == currentId } ?: surahs.first()
    }

    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val audioStore = remember(context) { AudioStoreHolder.get(context) }
    val player = rememberAudioPlayer()
    val reciter = rememberSurahReciter(surah)
    val state by reciter.vm.state.collectAsStateWithLifecycle()

    val colors = ayahTextColors()
    val pages = remember(surah) { surah.mushafPages() }
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val safeIndex = pageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val page = pages.getOrNull(safeIndex)

    val playingIdx = player.playingVerseIdx
    val qariWord by remember(surah) {
        derivedStateOf {
            val idx = player.playingVerseIdx
            if (idx < 0) {
                -1
            } else {
                val count = surah.wordsOf(idx).size.coerceAtLeast(1)
                (player.progress * count).toInt().coerceIn(0, count - 1)
            }
        }
    }

    val audioRevision = audioStore.revision

    val download = audioStore.downloads[surah.id]
    val complete = remember(audioRevision, surah) { audioStore.isComplete(surah) }

    var loop by rememberSaveable(currentId) { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var sheetVerse by remember { mutableStateOf<Int?>(null) }

    fun playPage(from: Int? = null) {
        val indices = page?.verseIndices.orEmpty()
        val queue = if (from == null) indices else indices.dropWhile { it != from }
        if (queue.isNotEmpty()) {
            player.playRange(surah, queue, repeatCountPasses = if (loop) 0 else 1)
        }
    }

    // Follow the reciter onto the right page. Manual page turns are untouched:
    // this only moves while the mic is open, which is exactly when the learner
    // should not have to swipe to keep up with their own voice.
    LaunchedEffect(state.currentVerseIdx, state.isReciting, pages) {
        if (!state.isReciting) return@LaunchedEffect
        val target = pages.indexOfFirst { state.currentVerseIdx in it.verseIndices }
        if (target >= 0 && target != safeIndex) pageIndex = target
    }

    LaunchedEffect(currentId, safeIndex) {
        if (player.playing != null) player.stop()
    }

    val previous = surahs.firstOrNull { it.id == currentId - 1 }
    val next = surahs.firstOrNull { it.id == currentId + 1 }

    // Turning past the end of a surah continues into the next one. The page
    // chevrons only cover the pages of the open surah; without this the last
    // page of Al-Falaq has no way forward to An-Nas except the surah list.
    val pageSwipe = Modifier.pageSwipe(
        onNextPage = {
            if (safeIndex < pages.lastIndex) {
                pageIndex = safeIndex + 1
            } else {
                next?.let { target ->
                    currentId = target.id
                    pageIndex = 0
                }
            }
        },
        onPreviousPage = {
            if (safeIndex > 0) {
                pageIndex = safeIndex - 1
            } else {
                previous?.let { target ->
                    currentId = target.id
                    pageIndex = target.mushafPages().lastIndex
                }
            }
        },
    )

    val micGate = rememberMicGate(
        onGranted = { reciter.vm.toggle() },
        onDenied = { reciter.vm.reportPermissionDenied() },
    )

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream),
    ) {
        RevisionStatus(
            noEngine = !reciter.available,
            warning = reciter.warning,
            error = state.error,
            mistakes = state.mistakes,
            voiceMissing = state.ustadhVoiceMissing,
        )

        Box(Modifier.weight(1f)) {
            if (store.viewMode == MushafViewMode.MUSHAF) {
                Column(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .then(pageSwipe),
                    ) {
                        if (page != null) {
                            MushafPageView(
                                surah = surah,
                                page = page,
                                statuses = state.wordStatuses,
                                currentVerseIdx = if (state.isReciting) state.currentVerseIdx else -1,
                                breathOn = true,
                                colors = colors,
                                tajweed = store.tajweed,
                                playingIdx = playingIdx,
                                qariWord = qariWord,
                                onTapAyah = { sheetVerse = it },
                                onDoubleTapAyah = { playPage(from = it) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        DraggableMicButton(
                            isListening = state.isReciting,
                            isPaused = state.isPaused,
                            isUstadhSpeaking = state.ustadhSpeaking,
                            enabled = true,
                            onStartStop = {
                                if (state.ustadhSpeaking) reciter.vm.skipUstadh() else micGate()
                            },
                            onPause = reciter.vm::pauseReciting,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 10.dp, bottom = 4.dp),
                        )
                    }
                    PageTurnBar(
                        pageNumber = safeIndex + 1,
                        pageCount = pages.size,
                        onPrevious = { if (safeIndex > 0) pageIndex = safeIndex - 1 },
                        onNext = { if (safeIndex < pages.lastIndex) pageIndex = safeIndex + 1 },
                        nextSurahName = next?.name,
                        onNextSurah = next?.let {
                            {
                                currentId = it.id
                                pageIndex = 0
                            }
                        },
                    )
                }
            } else {
                Box(Modifier.fillMaxSize()) {
                    RevisionAyahList(
                        surah = surah,
                        verses = remember(surah) { surah.ayahIndices() },
                        page = state,
                        colors = colors,
                        playingIdx = playingIdx,
                        qariWord = qariWord,
                        player = player,
                        audioStore = audioStore,
                        store = store,
                    )
                    DraggableMicButton(
                        isListening = state.isReciting,
                        isPaused = state.isPaused,
                        isUstadhSpeaking = state.ustadhSpeaking,
                        enabled = true,
                        onStartStop = {
                            if (state.ustadhSpeaking) reciter.vm.skipUstadh() else micGate()
                        },
                        onPause = reciter.vm::pauseReciting,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 8.dp),
                    )
                }
            }

            ReaderExit(
                onBack = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 2.dp, start = 2.dp),
            )
        }

        QariBar(
            player = player,
            surah = surah,
            complete = complete,
            download = download,
            onDownload = { audioStore.download(surah) },
            loop = loop,
            onToggleLoop = {
                loop = !loop
                player.changeRepeatCount(if (loop) 0 else 1)
            },
            onPlayPage = {
                when {
                    player.isPaused -> player.resume()
                    player.playing != null -> player.pause()
                    else -> playPage()
                }
            },
            onMore = { showMore = true },
        )
    }

    if (showMore) {
        ReciterMoreSheet(
            player = player,
            loop = loop,
            onToggleLoop = {
                loop = !loop
                player.changeRepeatCount(if (loop) 0 else 1)
            },
            viewMode = store.viewMode,
            onViewMode = store::changeViewMode,
            showDownload = !complete,
            downloading = download?.running == true,
            onDownload = { audioStore.download(surah) },
            onDismiss = { showMore = false },
        )
    }

    sheetVerse?.let { idx ->
        val ayah = surah.realAyahOf(idx)
        AyahActionsSheet(
            surah = surah,
            verseIdx = idx,
            bookmarked = store.isBookmarked(surah.id, ayah),
            playing = player.playing == PlayingAyah(surah.id, ayah) && !player.isPaused,
            audioReady = audioStore.isDownloaded(surah, idx),
            onToggleBookmark = { store.toggleBookmark(surah.id, ayah) },
            onPlay = {
                val isThis = player.playing == PlayingAyah(surah.id, ayah)
                when {
                    isThis && !player.isPaused -> player.pause()
                    isThis && player.isPaused -> player.resume()
                    else -> player.playRange(
                        surah,
                        listOf(idx),
                        repeatCountPasses = if (loop) 0 else 1,
                    )
                }
            },
            onDownload = { audioStore.download(surah) },
            onDismiss = { sheetVerse = null },
        )
    }
}

/** One line of truth about the sitting, in priority order. */
@Composable
private fun RevisionStatus(
    noEngine: Boolean,
    warning: String?,
    error: String?,
    mistakes: Set<Int>,
    voiceMissing: Boolean,
) {
    val (text, tone) = when {
        error != null -> error to WrongRed
        noEngine -> "No Arabic speech engine is ready. More → Speech Engine." to WeakAmber
        warning != null -> warning to WeakAmber
        mistakes.isNotEmpty() -> {
            val ayahs = mistakes.sorted().joinToString(", ")
            "The Ustadh marked ayah $ayahs for revision." to WeakAmber
        }
        voiceMissing -> "The Ustadh's English voice is not installed; corrections show as word colours." to InkSoft
        else -> return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tone.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A marked ayah gets the pointing MEMMU, because the note is about a
        // word and the mascot has to point at it rather than at the learner. A
        // missing engine or a hard error gets the sympathetic face: neither is
        // the learner's mistake.
        if (mistakes.isNotEmpty() || error != null) {
            MemmuMascot(
                mood = if (mistakes.isNotEmpty()) MemmuMood.CORRECTING else MemmuMood.SAD,
                size = 34.dp,
                animate = false,
                contentDescription = null,
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tone,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The list fallback, with the same grades the printed page shows. */
@Composable
private fun RevisionAyahList(
    surah: com.mutqin.core.quran.Surah,
    verses: List<Int>,
    page: com.mutqin.ui.recite.RecitationUiState,
    colors: AyahTextColors,
    playingIdx: Int,
    qariWord: Int,
    player: com.mutqin.audio.QuranAudioPlayer,
    audioStore: com.mutqin.audio.AudioStore,
    store: com.mutqin.data.StoreState,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 46.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(
            verses,
            key = { _, idx -> surah.verses[idx].number },
        ) { _, idx ->
            AyahCard(
                surah = surah,
                verseIdx = idx,
                text = buildAyahText(
                    surah = surah,
                    verseIdx = idx,
                    statuses = page.wordStatuses.getOrNull(idx),
                    currentVerseIdx = if (page.isReciting) page.currentVerseIdx else -1,
                    breathOn = true,
                    colors = colors,
                    tajweed = store.tajweed,
                    qariWordIdx = if (idx == playingIdx) qariWord else -1,
                ),
                player = player,
                isBookmarked = store.isBookmarked(surah.id, surah.realAyahOf(idx)),
                onToggleBookmark = { store.toggleBookmark(surah.id, surah.realAyahOf(idx)) },
                audioReady = audioStore.isDownloaded(surah, idx),
                onDownload = { audioStore.download(surah) },
            )
        }
    }
}

/**
 * **Revision** starts at the table of contents.
 *
 * The list is searchable for the same reason the Recite list is: finding a surah
 * is the whole task here.
 */
@Composable
fun RevisionSurahListScreen(
    onOpenSurah: (Int) -> Unit,
    onBack: () -> Unit,
) {
    PageScaffold(
        title = "Revision",
        subtitle = "Choose a surah for the Ustadh to hear",
        headerAccessory = { BackButton(onBack) },
    ) {
        ReciteSurahList(
            onOpenSurah = onOpenSurah,
            placeholder = "Search the surah you want to revise",
        )
    }
}
