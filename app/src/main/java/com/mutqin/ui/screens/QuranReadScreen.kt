package com.mutqin.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.mutqin.audio.AudioStore
import com.mutqin.audio.AudioStoreHolder
import com.mutqin.audio.PlayingAyah
import com.mutqin.audio.QuranAudioPlayer
import com.mutqin.audio.rememberAudioPlayer
import com.mutqin.core.azkar.AzkarKind
import com.mutqin.core.goal.QuranGoal
import com.mutqin.core.quran.MushafViewMode
import com.mutqin.core.quran.QuranPages
import com.mutqin.core.quran.QuranTransliteration
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.data.StoreHolder
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.Primary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
 *
 * A page turn is animated and always reports the folio, so a swipe reads as a
 * turn rather than as text that silently changed.
 */
@Composable
fun QuranReadScreen(
    surahId: Int,
    goalId: String? = null,
    /** Open on this ayah rather than the first page. Null means "the start". */
    initialAyah: Int? = null,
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

    // The goal only decides where the reader opens. Reading itself is not a
    // graded pass: the mic lived here and turned a page of Quran into a test.
    val goal: QuranGoal? = remember(goalId, store.goalRevision) {
        goalId?.let { store.goalById(it) }
    }

    val colors = ayahTextColors()

    val pages = remember(surah) { surah.mushafPages() }
    val goalFirstAyah = remember(goal) { goal?.ayat()?.firstOrNull() }
    val entryPage = remember(pages, surah, goalFirstAyah, initialAyah) {
        // An explicit ayah wins over a goal's first ayah: the learner followed a
        // reference from Memmu and expects that verse, not the goal's start.
        val target = when {
            initialAyah != null && initialAyah > 0 -> initialAyah
            goalFirstAyah != null && goalFirstAyah.first == surah.id -> goalFirstAyah.second
            else -> null
        }
        if (target == null) {
            0
        } else {
            pages.indexOfFirst { page ->
                page.verseIndices.any { surah.realAyahOf(it) == target }
            }.coerceAtLeast(0)
        }
    }

    // Keyed on the surah as well as the entry: a reader that reused the previous
    // surah's page index opened "An-Nas" on its last page, which is the "it takes
    // you to the end of the surah" bug. A new surah always starts where its own
    // route or goal says.
    var pageIndex by rememberSaveable(surahId, initialAyah, goalId) {
        mutableIntStateOf(entryPage)
    }
    val safeIndex = pageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val page = pages.getOrNull(safeIndex)

    val previousSurah = remember(currentId) { surahs.firstOrNull { it.id == currentId - 1 } }
    val nextSurah = remember(currentId) { surahs.firstOrNull { it.id == currentId + 1 } }

    fun openSurah(target: Surah, atPage: Int) {
        player.stop()
        currentId = target.id
        pageIndex = atPage.coerceAtLeast(0)
    }

    // The pass is not recorded from this screen: without a mic there is nothing
    // heard to record, and crediting a page the learner merely looked at would
    // be a lie.

    // Leaving the screen must stop the reciter. Audio still playing behind a
    // popped screen is a privacy and battery bug, not a stale view.
    androidx.compose.runtime.DisposableEffect(player) {
        onDispose { runCatching { player.stop() } }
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
    var azkarVerse by remember { mutableStateOf<Int?>(null) }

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

    // Unpack the next page while this one is being read. The parse is the
    // expensive half of a turn, and doing it before the swipe is what makes the
    // turn feel immediate.
    LaunchedEffect(currentId, safeIndex, pages) {
        val next = pages.getOrNull(safeIndex + 1) ?: return@LaunchedEffect
        withContext(Dispatchers.Default) { warmMushafPage(context, next.number) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream),
    ) {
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
                    initialAyah = initialAyah,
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
                        AnimatedContent(
                            targetState = page,
                            transitionSpec = {
                                // Forward in an RTL book means the new page comes
                                // from the left; the reverse is the previous leaf.
                                val forward = (targetState?.number ?: 0) >=
                                    (initialState?.number ?: 0)
                                (slideInHorizontally(tween(220)) { width ->
                                    if (forward) width else -width
                                } + fadeIn(tween(180))) togetherWith
                                    (slideOutHorizontally(tween(220)) { width ->
                                        if (forward) -width else width
                                    } + fadeOut(tween(180)))
                            },
                            label = "mushaf-page",
                        ) { shown ->
                            if (shown != null) {
                                MushafPageView(
                                    surah = surah,
                                    page = shown,
                                    statuses = null,
                                    currentVerseIdx = -1,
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
                        }
                    }

                    PageTurnBar(
                        pageNumber = safeIndex + 1,
                        pageCount = pages.size,
                        folio = page?.number,
                        onPrevious = { if (safeIndex > 0) pageIndex = safeIndex - 1 },
                        onNext = { if (safeIndex < pages.lastIndex) pageIndex = safeIndex + 1 },
                    )
                }
            }

            ReaderExit(
                onBack = {
                    player.stop()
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
            textSize = store.quranTextSize,
            onTextSize = store::changeQuranTextSize,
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
            onAddToAzkar = {
                // Close the sheet first: a confirmation dialog over a bottom
                // sheet hides the sheet's own buttons and reads as a glitch.
                azkarVerse = idx
                sheetVerse = null
            },
            onDismiss = { sheetVerse = null },
        )
    }

    azkarVerse?.let { idx ->
        val ayah = surah.realAyahOf(idx)
        val arabic = surah.verses[idx].text
        val title = "${surah.name} · Ayah $ayah"
        AddToAzkarDialog(
            title = title,
            groups = store.azkar.groups,
            onSave = { group ->
                store.addAzkar(
                    azkarEntry(
                        group = group,
                        kind = AzkarKind.AYAH,
                        title = title,
                        arabic = arabic,
                        meaning = QuranTransliteration.of(arabic),
                        source = "Qur'an ${surah.name} ${surah.id}:$ayah",
                        contentKey = "ayah:${surah.id}:$ayah",
                    ),
                )
                azkarVerse = null
            },
            onDismiss = { azkarVerse = null },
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
    initialAyah: Int? = null,
) {
    // One header item (the surah plate, which carries the Basmala) sits above
    // the first ayah.
    val startIndex = remember(verseIndices, initialAyah) {
        val found = initialAyah?.let { ayah ->
            verseIndices.indexOfFirst { surah.realAyahOf(it) == ayah }
        } ?: -1
        if (found < 0) 0 else found + 1
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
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
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 46.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SurahHeaderCard(surah) }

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
