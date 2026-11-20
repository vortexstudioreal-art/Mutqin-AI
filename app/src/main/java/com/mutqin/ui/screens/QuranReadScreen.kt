package com.mutqin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mutqin.audio.AudioStore
import com.mutqin.audio.AudioStoreHolder
import com.mutqin.audio.PlayingAyah
import com.mutqin.audio.QuranAudioPlayer
import com.mutqin.audio.rememberAudioPlayer
import com.mutqin.core.goal.QuranGoal
import com.mutqin.core.quran.MushafViewMode
import com.mutqin.core.quran.QuranPages
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.recite.WordStatus
import com.mutqin.data.StoreHolder
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.Primary

/**
 * One printed page of a surah: its number and the ayat it carries.
 *
 * The grouping comes from [QuranPages], so these are the real page breaks of the
 * Madani print, not "ten ayat to a screen".
 */
internal data class MushafPage(val number: Int, val verseIndices: List<Int>)

/** Split a surah onto its printed pages. */
internal fun Surah.mushafPages(): List<MushafPage> =
    verses.indices
        .filterNot { isBismillah(it) }
        .groupBy { QuranPages.pageOf(id, realAyahOf(it)) }
        .map { (page, indices) -> MushafPage(page, indices) }
        .sortedBy { it.number }

/**
 * **Recite**: the mushaf, full screen.
 *
 * No microphone and no grading — reciting from memory is Memorize's job. The
 * page is the page: continuous RTL text inside a printed frame, with the surah's
 * name in the running head and the folio at the foot. Mushaf is the default; the
 * List switch is for learners who want one ayah per card, and it is the only
 * mode that gives up the printed page.
 *
 * A tap opens the ayah sheet (bookmark, tafsir, transliteration). A double tap
 * moves the qari to that ayah. The reciter bar under the page is one row, because
 * a page of Quran deserves the height more than a console does.
 */
@Composable
fun QuranReadScreen(
    surahId: Int,
    goalId: String? = null,
    onBack: () -> Unit,
) {
    val surahs = remember { bundledSurahs }
    // Swiping past the last page of a surah opens the next one, so the screen
    // owns the current surah rather than treating the route argument as fixed.
    // The route still decides where the reader enters.
    var currentId by rememberSaveable { mutableIntStateOf(surahId) }
    val surah = remember(currentId) {
        surahs.firstOrNull { it.id == currentId } ?: surahs.first()
    }

    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val audioStore = remember(context) { AudioStoreHolder.get(context) }
    val player = rememberAudioPlayer()

    // A goal keeps the reader honest: the banner knows the range, the mic knows
    // the text, and progress is written only for ayat the aligner actually
    // heard. Opening the reader without a goal leaves it silent, as before.
    val goal: QuranGoal? = remember(goalId, store.goalRevision) {
        goalId?.let { store.goalById(it) }
    }
    val goalReciter = if (goal != null) rememberSurahReciter(surah) else null
    val goalState = goalReciter?.let { reciter ->
        val state by reciter.vm.state.collectAsStateWithLifecycle()
        state
    }

    val colors = ayahTextColors()

    val pages = remember(surah) { surah.mushafPages() }
    val goalFirstAyah = remember(goal) { goal?.ayat()?.firstOrNull() }
    val entryPage = remember(pages, surah, goalFirstAyah) {
        if (goalFirstAyah == null || goalFirstAyah.first != surah.id) {
            0
        } else {
            pages.indexOfFirst { page ->
                page.verseIndices.any { surah.realAyahOf(it) == goalFirstAyah.second }
            }.coerceAtLeast(0)
        }
    }
    var pageIndex by rememberSaveable(goalId) { mutableIntStateOf(entryPage) }
    val safeIndex = pageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val page = pages.getOrNull(safeIndex)

    val previousSurah = remember(currentId) { surahs.firstOrNull { it.id == currentId - 1 } }
    val nextSurah = remember(currentId) { surahs.firstOrNull { it.id == currentId + 1 } }

    /**
     * Write the ayat the aligner finished before the session is thrown away.
     *
     * A word marked CORRECT or WEAK is a word the recogniser heard; an ayah is
     * credited only when every one of its words reached one of those states.
     * `recordGoalRecitation` intersects with the goal's own range, so reciting
     * an ayah just outside the goal cannot inflate its progress.
     */
    fun finishGoalPass() {
        val reciter = goalReciter ?: return
        val statuses = reciter.vm.state.value.wordStatuses
        statuses.forEachIndexed { verseIdx, words ->
            if (words.isEmpty()) return@forEachIndexed
            val heard = words.all { it == WordStatus.CORRECT || it == WordStatus.WEAK }
            if (!heard) return@forEachIndexed
            val ayah = surah.realAyahOf(verseIdx)
            store.recordGoalRecitation(surah.id, ayah, ayah)
        }
    }

    fun openSurah(target: Surah, atPage: Int) {
        finishGoalPass()
        goalReciter?.vm?.pauseReciting()
        currentId = target.id
        pageIndex = atPage.coerceAtLeast(0)
    }

    val micGate = rememberMicGate(
        onGranted = { goalReciter?.vm?.toggle() },
        onDenied = { goalReciter?.vm?.reportPermissionDenied() },
    )

    // The pass is written when the mic closes, not while it is open: a word can
    // be revised by the decoder, and crediting every intermediate state would
    // let a hesitation mark an ayah that the learner then recited correctly.
    LaunchedEffect(goalState?.isReciting) {
        if (goalState?.isReciting == false) finishGoalPass()
    }

    // Leaving the screen must close the microphone. A recogniser still listening
    // behind a popped screen is a privacy bug, not a stale view.
    androidx.compose.runtime.DisposableEffect(goalReciter) {
        onDispose { runCatching { goalReciter?.vm?.pauseReciting() } }
    }

    // A page turn is also a surah turn at the ends of a surah: the Madinah print
    // is one book, not 114 separate ones, and stopping at "end of Al-Baqarah"
    // with no way forward is the bug this fixes.
    val pageSwipe = Modifier.pageSwipe(
        onNextPage = {
            if (safeIndex < pages.lastIndex) {
                pageIndex = safeIndex + 1
            } else {
                nextSurah?.let { openSurah(it, 0) }
            }
        },
        onPreviousPage = {
            if (safeIndex > 0) {
                pageIndex = safeIndex - 1
            } else {
                previousSurah?.let { openSurah(it, it.mushafPages().lastIndex) }
            }
        },
    )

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

    // Audio changes as files arrive, so the page re-renders with the qari
    // highlight and the download state.
    val audioRevision = audioStore.revision

    // List mode is a surah, not a page: stopping at the first page break would
    // strand Al-Baqarah at ayah 5 with no way on.
    val listIndices = remember(surah) { surah.ayahIndices() }

    val download = audioStore.downloads[surah.id]
    val complete = remember(audioRevision, surah) { audioStore.isComplete(surah) }

    var loop by rememberSaveable(surahId) { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var sheetVerse by remember { mutableStateOf<Int?>(null) }

    fun playPage(from: Int? = null) {
        val indices = page?.verseIndices.orEmpty()
        val queue = if (from == null) indices else indices.dropWhile { it != from }
        if (queue.isNotEmpty()) {
            player.playRange(surah, queue, repeatCountPasses = if (loop) 0 else 1)
        }
    }

    // A page turn stops the reciter: continuing the old page's audio over a new
    // page is how a reader ends up following the wrong line.
    LaunchedEffect(currentId, safeIndex) {
        if (player.playing != null) player.stop()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream),
    ) {
        if (goal != null) {
            GoalRecitationBar(
                goal = goal,
                isReciting = goalState?.isReciting == true,
                available = goalReciter?.available == true,
                warning = goalReciter?.warning ?: goalState?.error,
                onMic = micGate,
            )
        }

        val followedVerseIdx = if (goalState?.isReciting == true) goalState.currentVerseIdx else -1
        val followedWords = remember(goalState?.wordStatuses, followedVerseIdx) {
            if (followedVerseIdx < 0) {
                emptySet()
            } else {
                goalState?.wordStatuses?.getOrNull(followedVerseIdx)
                    ?.mapIndexedNotNull { wordIdx, status ->
                        if (status != WordStatus.DEFAULT) wordIdx else null
                    }
                    ?.toSet()
                    .orEmpty()
            }
        }

        // The page owns the screen. No header and no title row: the printed
        // running head inside the plate already names the surah and the juz, and
        // the floating disc below is the only chrome the reader needs.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (store.viewMode == MushafViewMode.LIST) {
                AyahList(
                    surah = surah,
                    verseIndices = listIndices,
                    colors = colors,
                    audioStore = audioStore,
                    player = player,
                    onToggleBookmark = { ayah -> store.toggleBookmark(surah.id, ayah) },
                    isBookmarked = { ayah -> store.isBookmarked(surah.id, ayah) },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .then(pageSwipe),
                    ) {
                        if (page != null) {
                            MushafPageView(
                                surah = surah,
                                page = page,
                                statuses = null,
                                currentVerseIdx = if (goalState?.isReciting == true) {
                                    goalState.currentVerseIdx
                                } else {
                                    -1
                                },
                                breathOn = goal == null || goalState?.isReciting == true,
                                colors = colors,
                                tajweed = store.tajweed,
                                playingIdx = playingIdx,
                                qariWord = qariWord,
                                onTapAyah = { sheetVerse = it },
                                onDoubleTapAyah = { playPage(from = it) },
                                followedVerseIdx = followedVerseIdx,
                                followedWords = followedWords,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    PageTurnBar(
                        pageNumber = safeIndex + 1,
                        pageCount = pages.size,
                        onPrevious = { if (safeIndex > 0) pageIndex = safeIndex - 1 },
                        onNext = { if (safeIndex < pages.lastIndex) pageIndex = safeIndex + 1 },
                        nextSurahName = nextSurah?.name,
                        onNextSurah = nextSurah?.let { target -> { openSurah(target, 0) } },
                    )
                }
            }

            ReaderExit(
                onBack = {
                    finishGoalPass()
                    goalReciter?.vm?.pauseReciting()
                    onBack()
                },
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
                    else -> {
                        player.playRange(
                            surah,
                            listOf(idx),
                            repeatCountPasses = if (loop) 0 else 1,
                        )
                    }
                }
            },
            onDownload = { audioStore.download(surah) },
            onDismiss = { sheetVerse = null },
        )
    }
}

/** The stacked list: one card per ayah, each with its own play and bookmark. */
@Composable
private fun AyahList(
    surah: Surah,
    verseIndices: List<Int>,
    colors: AyahTextColors,
    audioStore: AudioStore,
    player: QuranAudioPlayer,
    isBookmarked: (Int) -> Boolean,
    onToggleBookmark: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playingIdx = player.playingVerseIdx
    val qariWord by remember(surah) {
        derivedStateOf {
            val idx = player.playingVerseIdx
            if (idx < 0) -1 else {
                val count = surah.wordsOf(idx).size.coerceAtLeast(1)
                (player.progress * count).toInt().coerceIn(0, count - 1)
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 46.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SurahHeaderCard(surah) }
        item { BismillahHeader(surah) }

        itemsIndexed(
            verseIndices,
            key = { _, idx -> surah.verses[idx].number },
        ) { _, idx ->
            val ayah = surah.realAyahOf(idx)
            // Built inside the item, not for the whole surah up front: Al-Baqarah
            // is 286 ayat and only a handful are on screen at once.
            AyahCard(
                surah = surah,
                verseIdx = idx,
                text = buildAyahText(
                    surah = surah,
                    verseIdx = idx,
                    statuses = null,
                    currentVerseIdx = -1,
                    breathOn = true,
                    colors = colors,
                    qariWordIdx = if (idx == playingIdx) qariWord else -1,
                ),
                player = player,
                isBookmarked = isBookmarked(ayah),
                onToggleBookmark = { onToggleBookmark(ayah) },
                audioReady = audioStore.isDownloaded(surah, idx),
                onDownload = { audioStore.download(surah) },
            )
        }

        item {
            Text(
                text = "Tap an ayah to bookmark it or read its transliteration.",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
