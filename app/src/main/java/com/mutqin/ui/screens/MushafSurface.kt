package com.mutqin.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.core.quran.QuranPages
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.recite.WordStatus
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.LocalQuranTextScale
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.QuranFont
import com.mutqin.ui.theme.QuranTextStyle

/**
 * One token in the printed line layout.
 *
 * The asset stores `(surah, ayah, layoutWord)` packed into an Int, because
 * 77,430 of them at 8 bytes each would be 620 KB and the point of the bundled
 * layout is that it is small.
 */
private data class PageToken(val surahId: Int, val ayah: Int, val word: Int) {
    companion object {
        fun unpack(packed: Int): PageToken = PageToken(
            surahId = packed ushr 24,
            ayah = (packed ushr 8) and 0xFFFF,
            word = packed and 0xFF,
        )
    }
}

/** What a finger did to a word in the marking page. */
internal enum class WordGesture { TAP, DOUBLE_TAP, LONG_PRESS }

/** A word, or the brass cartouche that closes an ayah, in a printed line. */
private sealed interface MushafSpan {
    data class Word(
        val surahId: Int,
        val verseIdx: Int,
        val wordIdx: Int,
        val text: String,
    ) : MushafSpan

    data class AyahEnd(val number: Int) : MushafSpan
}

/** One row of a page: a line of words, a surah band, a Bismillah, or air. */
private sealed interface MushafRow {
    data class TextRow(val spans: List<MushafSpan>) : MushafRow
    data class SurahTitle(val surahId: Int) : MushafRow
    data class Bismillah(val surahId: Int) : MushafRow
    data object Blank : MushafRow
}

private val SURAH_BY_ID: Map<Int, Surah> by lazy {
    bundledSurahs.associateBy { it.id }
}

/**
 * Parsed pages, kept across page turns.
 *
 * Unpacking a printed page from the bundled asset is the expensive part of a
 * turn; a learner flipping back and forth was paying it every time. Sixteen
 * pages is more than a sitting ever shows, and the whole cache is a few hundred
 * kilobytes.
 */
private val PAGE_ROWS = android.util.LruCache<Int, List<MushafRow>>(24)

/**
 * Fitted type sizes, keyed by page and geometry.
 *
 * Fitting the page means measuring every word on it at 20sp — about a hundred
 * Arabic shaping runs. That answer cannot change while the page and the layout
 * stay the same, so paying it again on every turn was pure waste: flipping back
 * and forth re-measured both pages each time.
 */
private val PAGE_TYPE_SIZES = android.util.LruCache<String, Float>(48)

/**
 * Turn the bundled Madinah line layout into rows the compositor can draw.
 *
 * The empty lines in the asset are not accidents. Every surah start is preceded
 * by one or two empty rows on the page: one row for the surah-name band, and —
 * for the 112 surahs that have an unnumbered Bismillah — a second for the
 * Bismillah itself. That was verified against all 114 surah openings, and the
 * count matches the bismillah rules exactly, so the empty rows are spent on the
 * band instead of being left as holes.
 */
private fun buildMushafRows(context: Context, page: Int): List<MushafRow>? {
    val lines = MushafLineData.lines(context, page) ?: return null
    val rows = ArrayList<MushafRow>(16)
    var pendingEmpty = 0

    for (tokens in lines) {
        if (tokens.isEmpty()) {
            pendingEmpty++
            continue
        }

        val first = PageToken.unpack(tokens.first())
        val startsSurah = first.word == 0 && first.ayah == 1
        if (startsSurah) {
            rows += MushafRow.SurahTitle(first.surahId)
            val opened = SURAH_BY_ID[first.surahId]
            if (pendingEmpty >= 2 && opened != null && opened.hasBismillah && !opened.bismillahIsVerse) {
                rows += MushafRow.Bismillah(first.surahId)
            }
        } else {
            repeat(pendingEmpty.coerceAtMost(2)) { rows += MushafRow.Blank }
        }
        pendingEmpty = 0
        rows += MushafRow.TextRow(tokens.toSpans())
    }

    repeat(pendingEmpty.coerceAtMost(2)) { rows += MushafRow.Blank }
    return rows
}

/** The display spans of one printed line, including its ayah closings. */
private fun IntArray.toSpans(): List<MushafSpan> {
    val out = ArrayList<MushafSpan>(size + 2)
    for (packed in this) {
        val token = PageToken.unpack(packed)
        val surah = SURAH_BY_ID[token.surahId] ?: continue
        val verseIdx = surah.indexOfRealAyah(token.ayah)
        if (verseIdx < 0) continue
        val words = surah.layoutWordsOf(verseIdx)
        val word = words.getOrNull(token.word) ?: continue
        out += MushafSpan.Word(
            surahId = surah.id,
            verseIdx = verseIdx,
            wordIdx = word.originalIndex,
            text = word.text,
        )
        // The page closes an ayah after its last printed word, not after the last
        // API word: a waqf mark merged into the preceding word still counts.
        if (token.word == words.lastIndex) out += MushafSpan.AyahEnd(token.ayah)
    }
    return out
}

/**
 * One printed page of the Madinah mushaf.
 *
 * The page is a fixed grid of the printer's own lines, taken from the bundled
 * layout asset — not a flowing paragraph that happens to be called a page. Each
 * line is a row of words laid out edge to edge, so the text is justified the way
 * the print is and the reader can see the same line breaks as the physical copy.
 *
 * The type shrinks to fit both the widest line and the row height, so no line
 * ever wraps: a wrapped line would silently invent a line break the mushaf does
 * not have.
 *
 * A tap reports the ayah under the finger; a double tap starts it. Both are
 * routed through [onTapAyah] / [onDoubleTapAyah] so Recite and Revision behave
 * identically.
 */
@Composable
internal fun MushafPageView(
    surah: Surah,
    page: MushafPage,
    statuses: List<List<WordStatus>>?,
    currentVerseIdx: Int,
    breathOn: Boolean,
    colors: AyahTextColors,
    tajweed: Boolean,
    playingIdx: Int,
    qariWord: Int,
    onTapAyah: (Int) -> Unit,
    onDoubleTapAyah: (Int) -> Unit,
    /**
     * A word the live microphone has already reached, drawn brass instead of
     * graded. Recording hides the grade until Stop; this is how the page still
     * follows the voice without colouring a mistake red mid-ayah.
     */
    followedVerseIdx: Int = -1,
    followedWords: Set<Int> = emptySet(),
    /**
     * Per-word gestures for the teacher's marking page. When set, a word tap no
     * longer opens the ayah sheet — the word itself is the target.
     */
    onWordGesture: ((verseIdx: Int, wordIdx: Int, gesture: WordGesture) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val rows = remember(context, page.number) {
        PAGE_ROWS.get(page.number)
            ?: buildMushafRows(context, page.number)?.also { PAGE_ROWS.put(page.number, it) }
    }

    MushafPlate(
        modifier = modifier
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(4.dp)),
    ) {
        Column(Modifier.fillMaxSize()) {
            if (rows == null) {
                FlowingFallback(
                    surah = surah,
                    page = page,
                    statuses = statuses,
                    currentVerseIdx = currentVerseIdx,
                    breathOn = breathOn,
                    colors = colors,
                    tajweed = tajweed,
                    playingIdx = playingIdx,
                    qariWord = qariWord,
                    modifier = Modifier.weight(1f),
                )
            } else {
                MushafBody(
                    rows = rows,
                    surah = surah,
                    statuses = statuses,
                    currentVerseIdx = currentVerseIdx,
                    breathOn = breathOn,
                    colors = colors,
                    tajweed = tajweed,
                    playingIdx = playingIdx,
                    qariWord = qariWord,
                    onTapAyah = onTapAyah,
                    onDoubleTapAyah = onDoubleTapAyah,
                    followedVerseIdx = followedVerseIdx,
                    followedWords = followedWords,
                    onWordGesture = onWordGesture,
                    pageNumber = page.number,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * The 15-line grid.
 *
 * Rows share the height equally, which is what the print does. Pages one and two
 * only carry eight rows in this edition, so sharing the height gives them the
 * larger calligraphy the illuminated opening pages are printed with.
 */
@Composable
private fun MushafBody(
    rows: List<MushafRow>,
    surah: Surah,
    statuses: List<List<WordStatus>>?,
    currentVerseIdx: Int,
    breathOn: Boolean,
    colors: AyahTextColors,
    tajweed: Boolean,
    playingIdx: Int,
    qariWord: Int,
    onTapAyah: (Int) -> Unit,
    onDoubleTapAyah: (Int) -> Unit,
    followedVerseIdx: Int,
    followedWords: Set<Int>,
    onWordGesture: ((verseIdx: Int, wordIdx: Int, gesture: WordGesture) -> Unit)?,
    pageNumber: Int,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 2.dp, vertical = 1.dp),
    ) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer(cacheSize = 512)
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val rowHeightPx = heightPx / rows.size.coerceAtLeast(1)
        // The printed page cannot grow type past what fits its fifteen bands, so
        // the learner's size setting trades leading for type: LARGE packs the
        // lines tighter and gets a larger face, SMALL gives them more air and a
        // smaller one. The line height always stays inside its band, so nothing
        // collides or clips — which is why this is done here and not by scaling
        // the fitted size afterwards.
        val scale = LocalQuranTextScale.current
        val leading = (QURAN_PAGE_LEADING / scale).coerceIn(1.30f, 1.85f)
        val typeSize = remember(rows, widthPx, rowHeightPx, leading) {
            val key = "$pageNumber:${widthPx.toInt()}x${rowHeightPx.toInt()}x$leading"
            val cached = PAGE_TYPE_SIZES.get(key)
            if (cached != null) {
                cached.sp
            } else {
                fitMushafSize(measurer, rows, widthPx, rowHeightPx, density, leading).also {
                    PAGE_TYPE_SIZES.put(key, it.value)
                }
            }
        }
        val wordStyle = remember(typeSize, leading) {
            QuranTextStyle.copy(
                fontSize = typeSize,
                lineHeight = (typeSize.value * leading).sp,
                textAlign = TextAlign.Center,
            )
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(Modifier.fillMaxSize()) {
                rows.forEach { row ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (row) {
                            is MushafRow.TextRow -> Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (row.spans.size <= 2) {
                                    Arrangement.Center
                                } else {
                                    Arrangement.SpaceBetween
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                row.spans.forEach { span ->
                                    when (span) {
                                        is MushafSpan.Word -> {
                                            val status = if (span.surahId == surah.id) {
                                                statuses
                                                    ?.getOrNull(span.verseIdx)
                                                    ?.getOrNull(span.wordIdx)
                                                    ?: WordStatus.DEFAULT
                                            } else {
                                                WordStatus.DEFAULT
                                            }
                                            val isCurrent = span.surahId == surah.id &&
                                                span.verseIdx == currentVerseIdx &&
                                                status == WordStatus.CURRENT
                                            val isQari = span.surahId == surah.id &&
                                                span.verseIdx == playingIdx &&
                                                span.wordIdx == qariWord
                                            val followed = span.surahId == surah.id &&
                                                span.verseIdx == followedVerseIdx &&
                                                span.wordIdx in followedWords
                                            Text(
                                                text = remember(
                                                    span,
                                                    status,
                                                    isCurrent,
                                                    isQari,
                                                    followed,
                                                    breathOn,
                                                    colors,
                                                    tajweed,
                                                ) {
                                                    buildStyledWord(
                                                        word = span.text,
                                                        status = status,
                                                        isCurrentWord = isCurrent,
                                                        isQariWord = isQari,
                                                        followed = followed,
                                                        breathOn = breathOn,
                                                        colors = colors,
                                                        tajweed = tajweed,
                                                    )
                                                },
                                                style = wordStyle,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Visible,
                                                modifier = Modifier
                                                    .pointerInput(span, onWordGesture != null) {
                                                        if (onWordGesture != null) {
                                                            detectTapGestures(
                                                                onTap = {
                                                                    onWordGesture(
                                                                        span.verseIdx,
                                                                        span.wordIdx,
                                                                        WordGesture.TAP,
                                                                    )
                                                                },
                                                                onDoubleTap = {
                                                                    onWordGesture(
                                                                        span.verseIdx,
                                                                        span.wordIdx,
                                                                        WordGesture.DOUBLE_TAP,
                                                                    )
                                                                },
                                                                onLongPress = {
                                                                    onWordGesture(
                                                                        span.verseIdx,
                                                                        span.wordIdx,
                                                                        WordGesture.LONG_PRESS,
                                                                    )
                                                                },
                                                            )
                                                        } else {
                                                            detectTapGestures(
                                                                onTap = {
                                                                    if (span.surahId == surah.id) {
                                                                        onTapAyah(span.verseIdx)
                                                                    }
                                                                },
                                                                onDoubleTap = {
                                                                    if (span.surahId == surah.id) {
                                                                        onDoubleTapAyah(span.verseIdx)
                                                                    }
                                                                },
                                                            )
                                                        }
                                                    }
                                                    .padding(horizontal = 0.5.dp),
                                            )
                                        }

                                        is MushafSpan.AyahEnd -> AyahEndBadge(span.number, typeSize)
                                    }
                                }
                            }

                            is MushafRow.SurahTitle -> SurahTitleBand(
                                surah = SURAH_BY_ID[row.surahId] ?: surah,
                                typeSize = typeSize,
                            )

                            is MushafRow.Bismillah -> {
                                val opened = SURAH_BY_ID[row.surahId]
                                val bismillah = opened?.verses?.firstOrNull()
                                if (bismillah != null) {
                                    Text(
                                        text = bismillah.text,
                                        style = wordStyle.copy(color = Ink),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Visible,
                                    )
                                }
                            }

                            MushafRow.Blank -> Unit
                        }
                    }
                }
            }
        }
    }
}

/**
 * Largest type that keeps every line on one row and every row in its band.
 *
 * Text width scales linearly with font size for a fixed string, so one
 * measurement at 20sp is enough to solve for the fitting size; measuring every
 * candidate size would be fifteen times the work for the same answer.
 */
private const val QURAN_PAGE_LEADING = 1.58f

private fun fitMushafSize(
    measurer: TextMeasurer,
    rows: List<MushafRow>,
    widthPx: Float,
    rowHeightPx: Float,
    density: Density,
    leading: Float,
): TextUnit {
    val reference = 20f
    val pxPerSp = with(density) { 1.sp.toPx() }
    val style = QuranTextStyle.copy(
        fontSize = reference.sp,
        lineHeight = TextUnit.Unspecified,
    )
    var widest = 0f

    fun measure(text: String): Float = measurer.measure(
        text = AnnotatedString(text),
        style = style,
        softWrap = false,
        maxLines = 1,
        layoutDirection = LayoutDirection.Rtl,
    ).size.width.toFloat()

    rows.forEach { row ->
        when (row) {
            is MushafRow.TextRow -> {
                // One measurement per line, not one per word.
                //
                // Shaping runs are the cost here, and a dense page has about a
                // hundred of them; measuring each word separately made fitting
                // a fresh page the slowest thing in a page turn. The line's own
                // width at 20sp is what the fit needs, and measuring the words
                // joined is both fewer runs and closer to how they are set. The
                // drawn layout sums the words at the fitted size, so the joined
                // width (which includes the gaps) is the conservative side.
                val text = buildString {
                    row.spans.forEachIndexed { index, span ->
                        if (span is MushafSpan.Word) {
                            if (index > 0) append(' ')
                            append(span.text)
                        }
                    }
                }
                // Drawn rather than shaped, so reserve their width instead of
                // measuring a glyph that no longer exists on the page.
                val medallions = row.spans.count { it is MushafSpan.AyahEnd }
                val line = (if (text.isNotEmpty()) measure(text) else 0f) +
                    medallions * reference * pxPerSp * AYAH_MEDALLION_EM
                if (line > widest) widest = line
            }

            is MushafRow.Bismillah -> {
                val text = SURAH_BY_ID[row.surahId]?.verses?.firstOrNull()?.text
                if (text != null) {
                    val line = measure(text)
                    if (line > widest) widest = line
                }
            }

            is MushafRow.SurahTitle, MushafRow.Blank -> Unit
        }
    }

    if (widest <= 0f || widthPx <= 0f) return reference.sp
    val byWidth = reference * widthPx / widest
    // 1.04 is the air left above and below the fitted line inside its band.
    val byHeight = (rowHeightPx / pxPerSp) / (leading * 1.04f)
    return minOf(byWidth, byHeight, 32f).coerceAtLeast(11f).sp
}

/**
 * The surah's name, printed the way a mushaf prints it — as text, not a badge.
 *
 * This is the one piece of design the reader keeps. A boxed, tinted band made
 * every surah opening look like a notification; the mushaf itself simply sets
 * the name in the page's own face and lets the words below it carry the page.
 */
@Composable
private fun SurahTitleBand(surah: Surah, typeSize: TextUnit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        // `0.82`, not `0.95`: the band is one printed row tall, and the plate's
        // own leading has to fit inside it. The title is a heading, so sitting a
        // little under the page type is also what the print does.
        SurahNamePlate(
            surah = surah,
            fontSize = (typeSize.value * 0.82f).sp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        )
    }
}

/** The brass medallion and its ayah number, drawn between printed words. */
@Composable
private fun AyahEndBadge(number: Int, typeSize: TextUnit) {
    AyahNumberMedallion(
        number = number,
        diameter = (typeSize.value * AYAH_MEDALLION_EM).sp,
    )
}

/**
 * Parse a page ahead of time so the next turn is instant.
 *
 * A page turn used to unpack the printed layout on the frame that showed it;
 * on a mid-range phone that was the whole delay. Called for the following page
 * from `Dispatchers.Default`, so the work happens while the learner reads.
 */
internal fun warmMushafPage(context: Context, page: Int) {
    if (PAGE_ROWS.get(page) != null) return
    buildMushafRows(context, page)?.let { PAGE_ROWS.put(page, it) }
}

/**
 * The old flowing paragraph, kept only as a safety net.
 *
 * If the layout asset is missing or corrupt the reader must still see the Quran.
 * A plain stacked rendering is less like the print, but it is honest and it
 * cannot blank the page.
 */
@Composable
private fun FlowingFallback(
    surah: Surah,
    page: MushafPage,
    statuses: List<List<WordStatus>>?,
    currentVerseIdx: Int,
    breathOn: Boolean,
    colors: AyahTextColors,
    tajweed: Boolean,
    playingIdx: Int,
    qariWord: Int,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val markers = remember(surah) { ayahInlineContent(surah) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            page.verseIndices.forEach { idx ->
                AyahText(
                    text = buildAyahText(
                        surah = surah,
                        verseIdx = idx,
                        statuses = statuses?.getOrNull(idx),
                        currentVerseIdx = currentVerseIdx,
                        breathOn = breathOn,
                        colors = colors,
                        tajweed = tajweed,
                        qariWordIdx = if (idx == playingIdx) qariWord else -1,
                    ),
                    inlineContent = markers,
                )
            }
        }
    }
}
