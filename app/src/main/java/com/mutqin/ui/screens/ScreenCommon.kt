package com.mutqin.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.core.quran.MushafViewMode
import com.mutqin.core.quran.Surah
import com.mutqin.core.recite.WordStatus
import com.mutqin.core.tajweed.ScriptTajweed
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.PrimarySoft
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.MistakeText
import com.mutqin.ui.theme.QuranFont
import com.mutqin.ui.theme.TajweedGhunnah
import com.mutqin.ui.theme.TajweedMadd
import com.mutqin.ui.theme.TajweedQalqalah
import com.mutqin.ui.theme.WeakText
import com.mutqin.ui.theme.scaledQuranStyle
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val WHITESPACE = Regex("\\s+")

/** Split a verse into display words, keeping diacritics. */
internal fun Surah.wordsOf(verseIndex: Int): List<String> =
    verses[verseIndex].text.split(WHITESPACE).filter { it.isNotBlank() }

/**
 * A word as the printed page counts it.
 *
 * [originalIndex] points back into [Surah.wordsOf], because the grader's status
 * array is indexed by that list. A standalone waqf mark is not a word on the
 * page: the printer sets it against the preceding word, so both share one
 * layout word and the mark keeps the preceding word's grade.
 */
internal data class MushafWord(val text: String, val originalIndex: Int)

/** Waqf marks and sajdah signs, which the Madinah page does not count as words. */
private fun isStandaloneMark(token: String): Boolean =
    token.isNotEmpty() && token.all { c ->
        c.code in 0x06D6..0x06ED || c == '\u06DE' || c == '\u06E9'
    }

/**
 * The verse split the way the Madinah page splits it.
 *
 * Differs from [wordsOf] in two ways that matter for line layout: the rub-el-hizb
 * ornament is a section marker, not a word, and a standalone waqf mark belongs
 * to the word before it. Without this the layout asset and the displayed text
 * disagree by one token on about 2,700 verses.
 */
internal fun Surah.layoutWordsOf(verseIndex: Int): List<MushafWord> {
    val out = ArrayList<MushafWord>()
    wordsOf(verseIndex).forEachIndexed { index, token ->
        when {
            token == "\u06DE" -> Unit
            isStandaloneMark(token) && out.isNotEmpty() -> {
                val previous = out[out.lastIndex]
                out[out.lastIndex] = MushafWord("${previous.text} $token", previous.originalIndex)
            }
            else -> out.add(MushafWord(token, index))
        }
    }
    return out
}

/** Format a real ayah number for display in the "revisit these" list. */
internal fun ayahMarker(ayah: Int): String = "$ayah"

/**
 * Bottom padding for a scrolling list, so its last row clears the navigation bar.
 *
 * The liquid-glass bar is translucent and content deliberately scrolls **under**
 * it (that is what makes it read as glass), which means `Scaffold` no longer
 * insets the content. Every list has to reserve the bar's height itself or its
 * final item ends up behind it — which is exactly what happened to the per-ayah
 * play and bookmark buttons.
 *
 * ~100dp is the bar plus its navigation-bar inset; the extra headroom means the
 * last control is reachable rather than merely visible.
 */
internal val LIST_BOTTOM_PADDING = 132.dp

/**
 * How far above the glass navigation bar a floating control must sit.
 *
 * The mic button is anchored to `BottomEnd`, which — since the bar became
 * translucent and content stopped being inset — put it *underneath* the
 * navigation bar. Undraggable there and, more importantly, untappable, so the
 * app could not be tested at all.
 *
 * Matches the bar's own height plus a thumb-sized gap.
 */
internal val NAV_BAR_CLEARANCE = 108.dp

/**
 * How much horizontal space one ayah medallion takes, in ems of the page type.
 *
 * The line fitter lays a page out from measured text widths, so the medallion —
 * which is drawn, not shaped — has to be reserved explicitly. Slightly wider
 * than the circle itself, because the print leaves a hair of air around it.
 */
internal const val AYAH_MEDALLION_EM = 1.5f

/**
 * Ayah numbers in Arabic-Indic digits (١٢٣), not Latin (123).
 *
 * U+06DD is an *enclosing* mark: it wraps the characters immediately before it,
 * so the glyph it draws around depends on what those characters are. Amiri's
 * design is drawn for the Arabic-Indic digits used in a printed mushaf; Latin
 * digits sit inside it as an obvious mismatch. This is a display-only conversion
 * — every internal ayah index stays a plain Int.
 */
internal fun toArabicDigits(value: Int): String = buildString {
    for (c in value.toString()) {
        append(if (c in '0'..'9') '٠' + (c - '0') else c)
    }
}

/**
 * The Bismillah, shown as a heading **above** the ayat.
 *
 * ## Why it is lifted out of the list
 *
 * `Surah.verses[0]` *is* the Bismillah, so the naive thing is to render it as
 * the first entry — which is what the app did, and it read as "Bismillah" being
 * ayah zero, sitting in a numbered list it does not belong to.
 *
 * ## Why it renders nothing for Al-Fatiha (and At-Tawbah)
 *
 * Al-Fatiha's Bismillah is ayah 1: it belongs to the surah and is recited,
 * numbered and graded with the rest. Drawing the heading as well printed the
 * Bismillah twice on the one surah every learner opens first. At-Tawbah has no
 * Bismillah at all, so a heading there would be a fabrication. The screen asks
 * for a heading and the component decides — callers cannot get this wrong.
 */
@Composable
internal fun BismillahHeader(surah: Surah, modifier: Modifier = Modifier) {
    if (surah.bismillahIsVerse || !surah.hasBismillah) return
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Bismillah",
            style = MaterialTheme.typography.labelSmall,
            color = InkSoft,
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Text(
                text = surah.verses.first().text,
                style = scaledQuranStyle(),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * The real ayat of a surah — everything except the leading Bismillah.
 *
 * @return indices into [Surah.verses]; every screen that lists ayat uses this
 *   so the Bismillah cannot creep back in as ayah zero.
 */
internal fun Surah.ayahIndices(): List<Int> =
    verses.indices.filterNot { isBismillah(it) }

/**
 * A printed ayah number: Arabic-Indic digits inside a brass rosette.
 *
 * The printed mushaf uses U+06DD, an *enclosing* mark the shaper is supposed to
 * wrap around the digits before it. Android does not do that reliably — some
 * devices drop the glyph entirely, leaving the empty circle the user saw — so
 * the ornament is drawn with [Canvas] and the digits are a separate `Text`.
 *
 * A rosette rather than a plain ring: eight brass petals around a washed disc,
 * with a darker inner rule, is the shape the Madinah print actually uses. A thin
 * circle read as a UI badge; the petals read as part of the page. Both themes
 * work because the disc uses the palette's warm wash, which is cream by day and
 * a dark umber at night.
 */
@Composable
internal fun AyahNumberMedallion(
    number: Int,
    diameter: TextUnit,
    modifier: Modifier = Modifier,
) {
    val petal = Gold
    val rule = GoldDeep
    val disc = GoldWash
    val boxSize = with(LocalDensity.current) { diameter.toDp() }
    Box(
        modifier = modifier.size(boxSize),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            val centre = Offset(size.width / 2f, size.height / 2f)
            // A single clean ring. The eight drawn petals read as a broken,
            // dotted circle at page size on a phone, which is what the reader
            // reported; the print's ornament is a plain ruled disc.
            drawCircle(color = disc, radius = d * 0.46f, center = centre)
            drawCircle(
                color = petal.copy(alpha = 0.55f),
                radius = d * 0.46f,
                center = centre,
                style = Stroke(width = d * 0.05f),
            )
            drawCircle(
                color = rule,
                radius = d * 0.385f,
                center = centre,
                style = Stroke(width = d * 0.035f),
            )
        }
        Text(
            text = toArabicDigits(number),
            style = TextStyle(
                fontFamily = QuranFont,
                fontSize = diameter * 0.62f,
                lineHeight = diameter,
                fontWeight = FontWeight.SemiBold,
                color = rule,
            ),
            maxLines = 1,
        )
    }
}

/**
 * The inline placeholder's entry point.
 *
 * `34sp × 30sp` is the box [ayahInlineContent] reserves; the medallion sits
 * centred inside it so the baseline is unchanged from the old U+06DD glyph.
 */
@Composable
private fun AyahEndOrnament(number: Int) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AyahNumberMedallion(number = number, diameter = 31.sp)
    }
}

/** Inline id for one ayah's marker. Unique across a surah, so joins stay valid. */
internal fun ayahMarkerId(verseIdx: Int): String = "ayah-marker-$verseIdx"

/** The inline content a body of Quran text needs in order to draw its markers. */
internal fun ayahInlineContent(surah: Surah): Map<String, InlineTextContent> =
    surah.verses.indices.associate { verseIdx ->
        ayahMarkerId(verseIdx) to InlineTextContent(
            Placeholder(
                width = 42.sp,
                height = 38.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
            ),
        ) { AyahEndOrnament(surah.realAyahOf(verseIdx)) }
    }

/**
 * One ayah's text, with its marker composable drawn in the flow.
 *
 * `BasicText` rather than Material's `Text` because only the former accepts
 * inline content, which is what makes the enclosed ayah number possible at all.
 */
@Composable
internal fun AyahText(
    text: AnnotatedString,
    inlineContent: Map<String, InlineTextContent>,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = scaledQuranStyle().copy(textAlign = TextAlign.Start),
        inlineContent = inlineContent,
    )
}

/**
 * The colours [buildAyahText] needs, captured while composing.
 *
 * `buildAyahText` runs inside `remember`, so it cannot itself be composable —
 * reading a theme colour there is illegal. Capturing the palette into a plain
 * value first keeps the builder pure and still lets the finished text follow the
 * theme, because [AyahTextColors] is part of the remember key: switch theme and
 * the strings are rebuilt in the new colours.
 */
internal data class AyahTextColors(
    val ink: Color,
    val currentHighlight: Color,
    val correct: Color,
    val weak: Color,
    val missed: Color,
    val tajweedGhunnah: Color,
    val tajweedQalqalah: Color,
    val tajweedMadd: Color,
    /** The reciter's word, which is brass rather than the teal grader mark. */
    val qari: Color,
)

@Composable
@ReadOnlyComposable
internal fun ayahTextColors(): AyahTextColors = AyahTextColors(
    ink = Ink,
    currentHighlight = PrimarySoft,
    correct = CorrectGreen,
    weak = WeakText,
    missed = MistakeText,
    tajweedGhunnah = TajweedGhunnah,
    tajweedQalqalah = TajweedQalqalah,
    tajweedMadd = TajweedMadd,
    qari = Gold,
)

/**
 * One word of Quran text, styled for the grade it carries.
 *
 * Split out of [buildAyahText] because the printed page draws a word at a time:
 * it needs the same colours, the same breath behind the current word and the same
 * per-letter tajweed spans, but without the trailing space that only makes sense
 * in a flowing paragraph. Keeping one builder means the line view and the list
 * view can never disagree about what a green word looks like.
 */
internal fun buildStyledWord(
    word: String,
    status: WordStatus,
    isCurrentWord: Boolean,
    isQariWord: Boolean,
    breathOn: Boolean,
    colors: AyahTextColors,
    tajweed: Boolean,
    /** The live recording has reached this word; brass overrides any grade. */
    followed: Boolean = false,
): AnnotatedString = buildAnnotatedString {
    val wordStart = length

    pushStyle(
        SpanStyle(
            // Colour carries the GRADE, and only the grade. A word the live mic
            // has reached is brass: during recording there is no grade to show.
            color = if (followed) {
                colors.qari
            } else {
                when (status) {
                    WordStatus.CORRECT -> colors.correct
                    WordStatus.WEAK -> colors.weak
                    WordStatus.MISSED -> colors.missed
                    // Position is not a judgement, so it gets no text colour
                    // — only the breath behind it.
                    WordStatus.CURRENT, WordStatus.DEFAULT -> colors.ink
                }
            },
            background = when {
                followed -> colors.qari.copy(alpha = if (isCurrentWord) 0.30f else 0.12f)
                isQariWord -> colors.qari.copy(alpha = 0.30f)
                isCurrentWord -> colors.currentHighlight.copy(alpha = if (breathOn) 1f else 0.35f)
                status == WordStatus.CORRECT -> colors.correct.copy(alpha = 0.07f)
                status == WordStatus.WEAK -> colors.weak.copy(alpha = 0.10f)
                status == WordStatus.MISSED -> colors.missed.copy(alpha = 0.11f)
                else -> Color.Transparent
            },
        ),
    )
    append(word)
    pop()

    // Tajweed colouring, applied *per letter* inside the word.
    //
    // Only while the word is ungraded and not yet followed: brass is the only
    // colour a recorded word may wear.
    if (tajweed && !followed && (status == WordStatus.DEFAULT || status == WordStatus.CURRENT)) {
        for (mark in ScriptTajweed.marks(word)) {
            addStyle(
                SpanStyle(
                    color = mark.rule.colour(colors),
                    fontWeight = FontWeight.Medium,
                ),
                wordStart + mark.start,
                wordStart + mark.end,
            )
        }
    }
}

/**
 * One ayah: its words, then its number inline.
 *
 * The Bismillah gets **no marker at all** — it is not an ayah and a real mushaf
 * does not number it. An earlier build appended the word "بسم" here, which put
 * a second Bismillah label straight after the first and read as a stray word in
 * the flow.
 */
internal fun buildAyahText(
    surah: Surah,
    verseIdx: Int,
    statuses: List<WordStatus>?,
    currentVerseIdx: Int,
    breathOn: Boolean,
    colors: AyahTextColors,
    tajweed: Boolean = false,
    /**
     * Word the Qari is currently on, or -1.
     *
     * A different highlight from [WordStatus.CURRENT]: that one is the grader
     * saying "you are here", this is the reciter's voice. They are never shown
     * at once (the mic is closed while the Qari plays), but they use different
     * alphas so a learner who watches both can tell which is which.
     */
    qariWordIdx: Int = -1,
): AnnotatedString {
    val words = surah.wordsOf(verseIdx)

    return buildAnnotatedString {
        words.forEachIndexed { wordIdx, word ->
            val status = statuses?.getOrNull(wordIdx) ?: WordStatus.DEFAULT
            val isCurrentWord = verseIdx == currentVerseIdx && status == WordStatus.CURRENT
            append(
                buildStyledWord(
                    word = word,
                    status = status,
                    isCurrentWord = isCurrentWord,
                    isQariWord = wordIdx == qariWordIdx,
                    breathOn = breathOn,
                    colors = colors,
                    tajweed = tajweed,
                ),
            )
            append(' ')
        }

        // The ayah marker, inline at the end of the ayah.
        //
        // U+06DD is *supposed* to be an enclosing mark, but neither Amiri Quran
        // nor Android's shaper actually wraps the digits drawn beside it: the
        // digits and the circle ended up as two separate glyphs, which is the
        // "the numbers are still not in that design" that survived two fixes.
        // Rather than keep negotiating with the font, the marker is now a small
        // composable — the cartouche glyph with its number centred on top — laid
        // into the text flow as inline content. It cannot fall apart, because
        // nothing about it depends on glyph substitution.
        if (!surah.isBismillah(verseIdx)) {
            appendInlineContent(
                id = ayahMarkerId(verseIdx),
                alternateText = toArabicDigits(surah.realAyahOf(verseIdx)),
            )
        }

        // Air after the ayah, so the next ayah's opening word does not butt onto
        // the marker.
        append("   ")
    }
}

/** Colour for one script-visible rule. Kept next to the builder it serves. */
private fun ScriptTajweed.Rule.colour(colors: AyahTextColors): Color = when (this) {
    ScriptTajweed.Rule.GHUNNAH -> colors.tajweedGhunnah
    ScriptTajweed.Rule.QALQALAH -> colors.tajweedQalqalah
    ScriptTajweed.Rule.MADD -> colors.tajweedMadd
}