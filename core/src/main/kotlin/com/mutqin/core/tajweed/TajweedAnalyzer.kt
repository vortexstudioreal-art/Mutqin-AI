package com.mutqin.core.tajweed

import com.mutqin.core.recite.normalizeArabic

/**
 * Text-anchored Tajweed analysis.
 *
 * ## What this can and cannot know
 * Given the written ayah and the raw transcript, this can tell you which
 * *letters* came out differently — a dropped hamza, a vocalised silent ha, a
 * missing doubled letter. Those are real, checkable observations.
 *
 * It cannot hear a madd, a ghunnah or a qalqalah. Those rules are reported as
 * [TajweedConfidence.NOT_MEASURED] rather than guessed, so the Ustadh screen
 * can tell a learner the truth: "we heard your letters, we did not hear your
 * lengths."
 *
 * ## Evidence strength
 * The recogniser normalises heavily before we see it, and a single recogniser
 * error can look exactly like a recitation error. So every finding is labelled
 * [TajweedConfidence.CERTAIN] only when the discrepancy is unambiguous
 * (a whole letter class present on one side and absent on the other), and
 * downgraded to [TajweedConfidence.LIKELY] or POSSIBLE when the shapes merely
 * resemble one another.
 */
object TajweedAnalyzer {

    /**
     * Arabic letter skeleton.
     *
     * The base range stops at U+064A, which is short of the alef forms at
     * U+0671-U+0673 (alef wasla, alef madda, alef wasla above). Those are real
     * letters and must be compared, otherwise `ٱللَّهُ` and `الله` look identical
     * and a dropped hamza sails through.
     */
    private fun letters(s: String) =
        s.filter { it.code in 0x0620..0x064A || it.code in 0x0671..0x0673 }

    /**
     * Alef forms that carry a hamza. Dropping one changes the word, so they
     * are checked explicitly rather than left to the generic letter diff.
     */
    private val HAMZA_CARRIER_ALEFS = setOf('\u0622', '\u0623', '\u0625', '\u0671', '\u0672', '\u0673')
    private const val PLAIN_ALEF = '\u0627'

    /** Strip tashkeel but keep hamza carriers and the orthography itself. */
    private fun bare(s: String) =
        s.filterNot { it.code in 0x064B..0x065F || it.code in 0x06D6..0x06ED || it.code == 0x0670 }

    fun analyze(expected: String, spoken: String): TajweedReport {
        val expectedWords = expected.split(WHITESPACE).filter { it.isNotBlank() }
        val spokenWords = spoken.split(WHITESPACE).filter { it.isNotBlank() }

        val pairs = alignWords(expectedWords, spokenWords)
        val findings = mutableListOf<TajweedFinding>()

        // Nothing was heard at all. That is silence, not a set of rule
        // violations, so we say nothing rather than accusing the learner of
        // omitting every letter in the ayah.
        if (spokenWords.isEmpty()) {
            return TajweedReport(
                findings = emptyList(),
                notMeasured = TajweedReport.notableUnmeasured(TajweedRule.entries.toList()),
            )
        }

        for ((wordIndex, spokenWord) in pairs) {
            val expectedWord = expectedWords[wordIndex]
            if (spokenWord == null) {
                // Nothing was heard for this word at all. That is a
                // completeness problem, not a specific Tajweed fault, so it is
                // reported at POSSIBLE and never as CERTAIN.
                findings += TajweedFinding(
                    rule = TajweedRule.LETTER_OMITTED,
                    confidence = TajweedConfidence.POSSIBLE,
                    wordIndex = wordIndex,
                    expectedWord = expectedWord,
                    spokenWord = null,
                    note = "No speech was matched to this word. It may have been skipped, " +
                        "or the recogniser may simply not have heard it.",
                )
                continue
            }
            findings += checkWord(wordIndex, expectedWord, spokenWord)
        }

        val notMeasured = TajweedReport.notableUnmeasured(TajweedRule.entries.toList())
        return TajweedReport(findings = findings, notMeasured = notMeasured)
    }

    /** Per-word rule checks. Returns zero or more findings. */
    private fun checkWord(wordIndex: Int, expected: String, spoken: String): List<TajweedFinding> {
        val out = mutableListOf<TajweedFinding>()
        val eBare = bare(expected)
        val sBare = bare(spoken)
        val eLetters = letters(eBare)
        val sLetters = letters(sBare)

        fun add(rule: TajweedRule, confidence: TajweedConfidence, note: String) {
            out += TajweedFinding(rule, confidence, wordIndex, expected, spoken, note)
        }

        // --- Whole-letter-class omissions and additions ---
        // Only the Arabic letter skeleton, so vowel differences do not trigger
        // a "missing letter" for every hamza-adjacent word.
        for (ch in eLetters.toSet()) {
            if (sLetters.count { it == ch } < eLetters.count { it == ch }) {
                add(
                    TajweedRule.LETTER_OMITTED,
                    TajweedConfidence.CERTAIN,
                    "The letter “$ch” is written here but did not come through clearly.",
                )
                break
            }
        }
        for (ch in sLetters.toSet() - eLetters.toSet()) {
            add(
                TajweedRule.LETTER_ADDED,
                TajweedConfidence.LIKELY,
                "A “$ch” was heard that is not written in this ayah.",
            )
        }

        // --- Hamza ---
        val expectedHamzaCount = eBare.count { it == HAMZA }
        val spokenHamzaCount = sBare.count { it == HAMZA }

        // A hamza written as an alef carrier (ٱ أ إ آ) and read as a bare alef
        // is the most common hamza failure in recitation, and it is a *pairing*
        // problem rather than a simple count, so it is checked positionally.
        val expectedCarriers = eBare.count { it in HAMZA_CARRIER_ALEFS }
        val spokenCarriers = sBare.count { it in HAMZA_CARRIER_ALEFS }
        if (spokenCarriers < expectedCarriers) {
            add(
                TajweedRule.HAMZA_DROPPED,
                TajweedConfidence.CERTAIN,
                "A hamza written on an alef here (ٱ / أ / إ) was read as a bare alef. " +
                    "The word sounds different and the meaning changes.",
            )
        }

        if (spokenHamzaCount < expectedHamzaCount) {
            add(
                TajweedRule.HAMZA_DROPPED,
                TajweedConfidence.CERTAIN,
                "A hamza (ء) written here was not sounded.",
            )
        } else if (spokenHamzaCount > expectedHamzaCount) {
            add(
                TajweedRule.HAMZA_ADDED,
                TajweedConfidence.LIKELY,
                "A hamza was sounded that this ayah does not write.",
            )
        }

        // --- Silent ha at the end of a word ---
        // ة / ه in final position is silent. If the reciter produced a real
        // ha sound we would have seen ه or ہ where the ayah has ة.
        val endsWithSilentHa = eBare.lastOrNull() == TA_MARBUTA
        if (endsWithSilentHa && spoken.contains(ARABIC_HEH) && !spoken.contains(TA_MARBUTA)) {
            add(
                TajweedRule.SILENT_HA_VOCALISED,
                TajweedConfidence.LIKELY,
                "The final ha here is silent — it is cleared, not pronounced.",
            )
        }

        // --- Alif maqsura versus ya ---
        // ى (U+0649) is an alif maqsura; 064A (ي) is a ya. Same sound class
        // to most ASR engines, so this is inferred rather than certain.
        if (eBare.contains(ALEF_MAQSURA) && !sBare.contains(ALEF_MAQSURA) && sBare.contains(YEH)) {
            add(
                TajweedRule.ALEF_MAQSURA_CONFUSION,
                TajweedConfidence.POSSIBLE,
                "This ends on an alif maqsura (ى), not a ya.",
            )
        }

        // --- Shadda and tanween ---
        // A shadda doubles the letter. If the recited text is far too short to
        // contain a doubled consonant where the ayah marks one, the doubling
        // most likely did not happen.
        val expectedShadda = expected.count { it.code == 0x0651 }
        val spokenShadda = spoken.count { it.code == 0x0651 }
        if (expectedShadda > spokenShadda) {
            add(
                TajweedRule.SHADDA_OMITTED,
                TajweedConfidence.LIKELY,
                "This word is written with a shadda (doubled letter); the recitation " +
                    "did not carry the doubling. Recognisers often drop this, so treat " +
                    "this as a prompt to listen rather than a verdict.",
            )
        }
        val expectedTanween = expected.count { it.code == 0x064B || it.code == 0x064C || it.code == 0x064D }
        val spokenTanween = spoken.count { it.code == 0x064B || it.code == 0x064C || it.code == 0x064D }
        if (expectedTanween > 0 && spokenTanween == 0) {
            add(
                TajweedRule.SHADDA_OMITTED,
                TajweedConfidence.POSSIBLE,
                "The tanween (ـً ـٍ ـٌ) was not heard on this word.",
            )
        }

        return out
    }

    /**
     * Pair each expected word with the spoken token that best matches it.
     *
     * A plain Levenshtein backtrack over normalised forms, independent of the
     * grading aligner so that a grading change cannot silently alter Tajweed
     * feedback (and so the golden parity fixtures stay untouched).
     */
    private fun alignWords(expected: List<String>, spoken: List<String>): List<Pair<Int, String?>> {
        val m = expected.size
        val n = spoken.size
        if (m == 0) return emptyList()
        if (n == 0) return List(m) { it to null }

        val eNorm = expected.map { normalizeArabic(it) }
        val sNorm = spoken.map { normalizeArabic(it) }

        val dp = Array(m + 1) { IntArray(n + 1) }
        val bt = Array(m + 1) { IntArray(n + 1) }
        for (i in 1..m) { dp[i][0] = i; bt[i][0] = 1 }
        for (j in 1..n) { dp[0][j] = j; bt[0][j] = 2 }
        for (i in 1..m) {
            for (j in 1..n) {
                val diag = dp[i - 1][j - 1] + wordDistance(eNorm[i - 1], sNorm[j - 1])
                val up = dp[i - 1][j] + 1
                val left = dp[i][j - 1] + 1
                var best = diag
                var dir = 0
                if (up < best) { best = up; dir = 1 }
                if (left < best) { best = left; dir = 2 }
                dp[i][j] = best
                bt[i][j] = dir
            }
        }

        val out = ArrayList<Pair<Int, String?>>(m)
        var i = m
        var j = n
        while (i > 0) {
            when (bt[i][j]) {
                0 -> { out += (i - 1) to spoken[j - 1]; i--; j-- }
                1 -> { out += (i - 1) to null; i-- }
                else -> j--
            }
            if (j == 0) { while (i > 0) { out += (i - 1) to null; i-- } }
        }
        out.sortBy { it.first }
        return out
    }

    /** Normalised word distance, 0..1. */
    private fun wordDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty() || b.isEmpty()) return 4
        val m = a.length
        val n = b.length
        if (kotlin.math.abs(m - n) > 3) return 4
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            val t = prev; prev = curr; curr = t
        }
        return prev[n]
    }

    private const val HAMZA = 'ء'
    private const val TA_MARBUTA = 'ة'
    private const val ARABIC_HEH = 'ه'
    private const val ALEF_MAQSURA = 'ى'
    private const val YEH = 'ي'
    private val WHITESPACE = Regex("\\s+")
}
