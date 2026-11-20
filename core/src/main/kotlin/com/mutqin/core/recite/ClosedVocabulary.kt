/**
 * Closed-vocabulary recognition for Quranic recitation.
 *
 * ## The idea
 *
 * A general speech recogniser faces an open problem: given these sounds, which of
 * tens of thousands of Arabic words is this? For **memorisation testing** that
 * question has a small, known answer set — the learner is reciting a surah we
 * already hold the text of, so the only words they can possibly have said are
 * that surah's words.
 *
 * Restricting the decoder to that set is the single biggest accuracy lever
 * available, and it is why an offline model is worth carrying at all here. It
 * also removes the failure this app actually suffered: the phone's stock
 * recogniser returned `O"O3U.` for Arabic recitation — Latin gibberish, zero
 * Arabic codepoints — which the aligner then "matched" against the mushaf.
 *
 * ## What it does not fix
 *
 * Vocabulary constrains *which word*, not *how it sounded*. A model trained on
 * broadcast Arabic has not systematically heard tajweed: held madd, ghunnah,
 * qalqalah, mudgham. Those still land as substitution errors. Honest confidence
 * therefore has to stay coarse — see [RecognitionTier].
 */
package com.mutqin.core.recite

import com.mutqin.core.quran.Surah

/**
 * How much a transcript can be trusted, given a closed-vocabulary recogniser.
 *
 * Exposed so the UI never promises more than the engine can deliver. Tier 1 is
 * the one that has to work, because it is what drives the Ustadh's turn at the
 * end of an ayah.
 */
enum class RecognitionTier(val label: String) {
    /** Is this ayah present at all? Most reliable. */
    AYAH("Ayat-level"),

    /** Which words look present or missing. Coarse, honestly labelled. */
    WORD_COARSE("Word-level (coarse)"),

    /** Was a madd held correctly, was a letter pronounced from its makhraj? Needs audio analysis. */
    NOT_MEASURED("Tajweed detail"),
}

/**
 * The words a recogniser is permitted to return.
 *
 * @param words tashkeel-stripped, in the form the acoustic model expects. Vosk
 *   grammars are built from plain orthography; handing it vowel marks it was
 *   never trained on produces worse results, not better.
 */
data class ClosedVocabulary(
    val words: List<String>,
) {
    val size: Int get() = words.size

    /**
     * Vosk's grammar argument: a JSON array of phrases.
     *
     * Each word is its own single-word phrase, so the decoder may produce them
     * in any order and freely — which is correct, because a reciter may skip,
     * repeat, or resume from the middle of an ayah.
     */
    val grammarJson: String =
        words.joinToString(prefix = "[", postfix = "]") { "\"" + escape(it) + "\"" }

    private fun escape(s: String) = buildString {
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            else -> append(c)
        }
    }

    /** True when [token] is a word this recogniser is allowed to produce. */
    fun allows(token: String): Boolean {
        val t = normalizeArabic(token)
        return t.isNotEmpty() && words.contains(t)
    }
}

/**
 * Build the vocabulary a learner can possibly recite.
 *
 * @param surahs the surahs in the current session. Callers should pass **one**
 *   surah — the one being graded. Including the whole book is possible and the
 *   set is still finite (about 14.6k distinct words), but a grammar that large
 *   is slow for Vosk to compile and heavy to hold on a phone, and it makes the
 *   decoder more likely to hear a similar word from elsewhere in the Quran.
 */
fun buildClosedVocabulary(surahs: List<Surah>): ClosedVocabulary {
    val stems = LinkedHashSet<String>()
    surahs.forEach { surah ->
        surah.verses.forEach { verse ->
            splitVerseWords(verse.text).forEach { word ->
                val stem = normalizeArabic(word)
                if (stem.isNotBlank()) stems += stem
            }
        }
    }
    return ClosedVocabulary(stems.toList().sorted())
}

/**
 * Coarse agreement between a transcript and the expected text.
 *
 * Word-level scoring on a coarse recogniser produces numbers that look precise
 * and are not, so this deliberately reports only three bands and says which one
 * it is. `wordShare` exists for the Ustadh to say "roughly half of that ayah",
 * not for the UI to render as a percentage.
 */
data class CoarseAgreement(
    val tier: RecognitionTier,
    /** 0..1 share of expected words that appear in the transcript. */
    val wordShare: Double,
    /** Expected words with no plausible match. */
    val missing: List<String>,
) {
    /** Did the ayah come through well enough to grade at all? */
    val isGradeable: Boolean
        get() = tier == RecognitionTier.AYAH && wordShare >= 0.4
}

/**
 * Compare a transcript against one ayah's expected text.
 *
 * Matching is on [normalizeArabic] output on both sides, so tashkeel differences
 * and orthographic variants do not count as errors — the acoustic model drops
 * most of them anyway, and penalising that would make every word look wrong.
 */
fun coarseAgreement(expectedAyahText: String, transcript: String): CoarseAgreement {
    val expected = splitVerseWords(expectedAyahText)
        .map { normalizeArabic(it) }
        .filter { it.isNotBlank() }

    val heard = transcript.split(" ")
        .map { normalizeArabic(it) }
        .filter { it.isNotBlank() }
        .toSet()

    if (expected.isEmpty()) return CoarseAgreement(RecognitionTier.AYAH, 1.0, emptyList())

    // A word counts as present if the transcript contains it, or something
    // within one edit of it.
    //
    // One edit, both directions. A coarse recogniser drops a letter ("احد" ->
    // "اح"), inserts one ("لله" heard as "الله"), or swaps one. A shared-prefix
    // comparison only tolerated deletions and scored the other two as missed,
    // which made a well-recited ayah look full of gaps.
    val missing = expected.filter { word ->
        heard.none { candidate -> editDistanceWithin(candidate, word, 1) }
    }
    val share = (expected.size - missing.size).toDouble() / expected.size

    val tier = when {
        share >= 0.75 -> RecognitionTier.AYAH
        share >= 0.35 -> RecognitionTier.WORD_COARSE
        else -> RecognitionTier.NOT_MEASURED
    }
    return CoarseAgreement(tier, share, missing)
}

/** Minimum length before a one-edit tolerance is safe. */
private const val FUZZY_MIN_LENGTH = 3

/**
 * True when [a] and [b] differ by at most [maxEdits] insertions, deletions or
 * substitutions.
 *
 * Bails out early once every cell in a row already exceeds the budget, so it is
 * cheap enough to run over every pair of short words.
 */
internal fun editDistanceWithin(a: String, b: String, maxEdits: Int): Boolean {
    if (a == b) return true
    if (kotlin.math.abs(a.length - b.length) > maxEdits) return false
    // Very short words are too easy to confuse: "قل"/"قله" would match on one
    // edit, and these are exactly the words whose absence matters.
    if (a.length < FUZZY_MIN_LENGTH || b.length < FUZZY_MIN_LENGTH) return false

    var previous = IntArray(b.length + 1) { it }
    val current = IntArray(b.length + 1)

    for (i in 1..a.length) {
        current[0] = i
        var rowMin = current[0]
        for (j in 1..b.length) {
            val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(
                current[j - 1] + 1,      // insertion
                previous[j] + 1,         // deletion
                substitution,
            )
            rowMin = minOf(rowMin, current[j])
        }
        if (rowMin > maxEdits) return false
        previous = current.copyOf()
    }
    return previous[b.length] <= maxEdits
}