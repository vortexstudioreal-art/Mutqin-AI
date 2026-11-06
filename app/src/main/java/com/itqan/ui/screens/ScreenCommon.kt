package com.itqan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itqan.core.quran.MushafViewMode
import com.itqan.core.quran.Surah
import com.itqan.core.recite.WordStatus
import com.itqan.core.tajweed.ScriptTajweed
import com.itqan.ui.theme.CorrectGreen
import com.itqan.ui.theme.Gold
import com.itqan.ui.theme.GoldDeep
import com.itqan.ui.theme.PrimarySoft
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.MistakeText
import com.itqan.ui.theme.QuranFont
import com.itqan.ui.theme.QuranTextStyle
import com.itqan.ui.theme.TajweedGhunnah
import com.itqan.ui.theme.TajweedMadd
import com.itqan.ui.theme.TajweedQalqalah
import com.itqan.ui.theme.WeakText
import kotlinx.coroutines.delay

internal val WHITESPACE = Regex("\\s+")

/** Split a verse into display words, keeping diacritics. */
internal fun Surah.wordsOf(verseIndex: Int): List<String> =
    verses[verseIndex].text.split(WHITESPACE).filter { it.isNotBlank() }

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
 * U+06DD ARABIC END OF AYAH — the enclosing circle the ayah number sits inside.
 *
 * Present in the bundled Amiri Quran face, verified by parsing its `cmap`
 * table. Android's system Arabic font does not have it, which is why earlier
 * builds fell back to a bare gold number.
 */
internal const val AYAH_END_MARK = "۝"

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
 * The alternative (a header *plus* the first verse) was worse: two Bismillahs.
 *
 * So the single copy in `verses[0]` is rendered once, as a heading, and the
 * ayat list starts at index 1. Nothing is duplicated and nothing is mislabelled.
 */
@Composable
internal fun BismillahHeader(surah: Surah, modifier: Modifier = Modifier) {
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
                style = QuranTextStyle,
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
 * Draws an ayah's number **inside** its brass cartouche.
 *
 * This exists because U+06DD will not reliably enclose the digits it is supposed
 * to wrap: Android's shaper draws the cartouche and the number as two separate
 * glyphs sitting side by side. Stacking two `Text`s is deterministic — the
 * cartouche is the background, the number is centred on it, and the result looks
 * the same on every device.
 */
@Composable
private fun AyahEndOrnament(number: Int) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = AYAH_END_MARK,
            style = TextStyle(
                fontFamily = QuranFont,
                fontSize = 26.sp,
                lineHeight = 26.sp,
                color = Gold,
            ),
            maxLines = 1,
        )
        Text(
            text = toArabicDigits(number),
            style = TextStyle(
                fontFamily = QuranFont,
                fontSize = 12.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                color = GoldDeep,
            ),
            maxLines = 1,
        )
    }
}

/** Inline id for one ayah's marker. Unique across a surah, so joins stay valid. */
internal fun ayahMarkerId(verseIdx: Int): String = "ayah-marker-$verseIdx"

/** The inline content a body of Quran text needs in order to draw its markers. */
internal fun ayahInlineContent(surah: Surah): Map<String, InlineTextContent> =
    surah.verses.indices.associate { verseIdx ->
        ayahMarkerId(verseIdx) to InlineTextContent(
            Placeholder(
                width = 34.sp,
                height = 30.sp,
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
        style = QuranTextStyle.copy(textAlign = TextAlign.Start),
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
)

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
): AnnotatedString {
    val words = surah.wordsOf(verseIdx)

    return buildAnnotatedString {
        words.forEachIndexed { wordIdx, word ->
            val status = statuses?.getOrNull(wordIdx) ?: WordStatus.DEFAULT
            val isCurrentWord = verseIdx == currentVerseIdx && status == WordStatus.CURRENT
            val wordStart = length

            pushStyle(
                SpanStyle(
                    // Colour carries the GRADE, and only the grade.
                    color = when (status) {
                        WordStatus.CORRECT -> colors.correct
                        WordStatus.WEAK -> colors.weak
                        WordStatus.MISSED -> colors.missed
                        // Position is not a judgement, so it gets no text colour
                        // — only the breath behind it.
                        WordStatus.CURRENT, WordStatus.DEFAULT -> colors.ink
                    },
                    background = when {
                        isCurrentWord -> colors.currentHighlight.copy(alpha = if (breathOn) 1f else 0.35f)
                        status == WordStatus.CORRECT -> colors.correct.copy(alpha = 0.07f)
                        status == WordStatus.WEAK -> colors.weak.copy(alpha = 0.10f)
                        status == WordStatus.MISSED -> colors.missed.copy(alpha = 0.11f)
                        else -> Color.Transparent
                    },
                ),
            )
            append(word)
            append(' ')
            pop()

            // Tajweed colouring, applied *per letter* inside the word.
            //
            // Only while the word is ungraded. Once the reciter produces a
            // grade that colour is the feedback that matters, and two colours
            // fighting over one letter is how a learner ends up trusting
            // neither.
            if (tajweed && (status == WordStatus.DEFAULT || status == WordStatus.CURRENT)) {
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