/**
 * Arabic normalization and verse-locked word alignment.
 *
 * Ported 1:1 from the web app's `src/lib/arabic-compare.ts`.
 *
 * This is the behavioural heart of the app: it decides, word by word, whether
 * the reciter just said the right thing. Any change here is a change in how the
 * app grades a learner, so the constants in [AlignmentTuning] are deliberately
 * gathered in one place and covered by characterization tests.
 */
package com.mutqin.core.recite

/**
 * Scoring constants for the Needleman-Wunsch aligner.
 *
 * ## Tuning warning
 * These values were originally tuned against **ElevenLabs Scribe v2** MSA
 * output (see `PHONEME_MAP` below). The native app now recognises with
 * **Mutqin AI** — Whisper Tiny fine-tuned by Tarteel AI on Quranic recitation —
 * which has a different error profile: it keeps tashkeel, writes a long ā
 * inconsistently, and occasionally emits a stock Quranic phrase at the end of a
 * segment.
 *
 * Measured against real decodes of Al-Fatiha, a perfect recitation still grades
 * every word correct with these constants (`EngineTranscriptTest` pins that), so
 * they are left as tuned. Treat any *further* change as a re-tuning exercise:
 * record device sessions, diff the statuses against the oracle text, and update
 * that test's measured transcripts rather than adjusting a threshold to taste.
 */
object AlignmentTuning {
    /** Cost of skipping a spoken token (reciter said something the ayat doesn't contain). */
    const val INS = 0.7

    /** Cost of skipping an expected word (reciter omitted it). */
    const val DEL = 0.9

    /** Substitution cost <= this counts as a confident "correct" (green). */
    const val STRONG_THRESHOLD = 0.3

    /** Substitution cost <= this counts as a weak match (yellow). */
    const val WEAK_THRESHOLD = 0.55

    /**
     * Substitution cost <= this, for the LAST spoken token only, is treated as
     * an in-progress word rather than a miss. Keeps the pointer from stalling
     * mid-word while someone is still speaking.
     */
    const val PENDING_THRESHOLD = 0.75

    /**
     * Tail bias: on the final spoken row, skipping remaining expected words is
     * discounted to [DEL] * this, so the aligner prefers to consume the tail of
     * the ayat over parking the cursor on the first unmatched word.
     */
    const val TAIL_BIAS = 0.4
}

// Pre-compiled equivalents of the JS regexes, in the same application order.
// Order is load-bearing: each pass feeds the next.
private val TASHKEEL = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06DC\\u06DF-\\u06E4\\u06E7\\u06E8\\u06EA-\\u06ED]")
private val ALEF_FORMS = Regex("[\\u0622\\u0623\\u0625\\u0671\\u0672\\u0673]")
private val YA_FORMS = Regex("[\\u064A\\u0649\\u06CC]")
private val TA_MARBUTA = Regex("\\u0629")
private val HAMZA_CARRIERS = Regex("[\\u0624\\u0626]")
private val ALEF_WASLA = Regex("\\u0621")
private val TATWEEL = Regex("\\u0640")

/**
 * The character class for JavaScript's `\s`.
 *
 * Java's `\s` is ASCII-only (`[ \t\n\x0B\f\r]`). JavaScript's additionally
 * matches NBSP, U+1680, the U+2000 block, U+2028/2029 line separators, U+202F,
 * U+205F, the ideographic space and the BOM.
 *
 * Quran text is routinely copied with NBSP embedded in it, so matching only the
 * ASCII set leaves an invisible character inside a "word" and corrupts both
 * tokenization and alignment.
 *
 * Built from explicit code points rather than literal characters so the source
 * carries no invisible characters and no editor can silently mangle it.
 */
private val JS_WHITESPACE_CLASS: String = buildString {
    append(' ')
    append('\t')
    append('\n')
    append(0x0B.toChar())
    append(0x0C.toChar())
    append('\r')
    append(0x00A0.toChar())
    append(0x1680.toChar())
    for (cp in 0x2000..0x200A) append(cp.toChar())
    append(0x2028.toChar())
    append(0x2029.toChar())
    append(0x202F.toChar())
    append(0x205F.toChar())
    append(0x3000.toChar())
    append(0xFEFF.toChar())
}.let { Regex.escape(it) }

private val NON_ARABIC_PUNCTUATION = Regex("[^\u0600-\u06FF$JS_WHITESPACE_CLASS]")
private val WHITESPACE_RUN = Regex("[$JS_WHITESPACE_CLASS]+")

/**
 * Strip tashkeel and unify orthographic variants so recitation can be compared
 * to the printed text.
 *
 * Never use this for display — it destroys the diacritics the mushaf needs.
 */
fun normalizeArabic(text: String): String = text
    .replace(TASHKEEL, "")
    .replace(ALEF_FORMS, "ا")
    .replace(YA_FORMS, "ي")
    .replace(TA_MARBUTA, "ه")
    .replace(HAMZA_CARRIERS, "")
    .replace(ALEF_WASLA, "")
    .replace(TATWEEL, "")
    .replace(NON_ARABIC_PUNCTUATION, "")
    .replace(WHITESPACE_RUN, " ")
    .trim()

/**
 * Collapses Quranic letters that MSA ASR engines routinely confuse.
 *
 * Used ONLY for matching, never for display.
 *
 * These pairs describe **Scribe's** confusions in practice on Quranic
 * recitation. They are not a general phonetic equivalence table. If the
 * recognizer changes, this table is the first thing that needs re-measuring.
 */
private val PHONEME_MAP: Map<Char, Char> = mapOf(
    // Emphatic -> plain
    'ص' to 'س', // ص -> س
    'ض' to 'د', // ض -> د
    'ط' to 'ت', // ط -> ت
    'ظ' to 'ز', // ظ -> ز
    // Interdentals -> sibilants/dentals
    'ث' to 'س', // ث -> س
    'ذ' to 'ز', // ذ -> ز
    // Velar/uvular collapse
    'ق' to 'ك', // ق -> ك
    // Pharyngeal/glottal collapse
    'ح' to 'ه', // ح -> ه
    'خ' to 'ه', // خ -> ه
    'غ' to 'ع', // غ -> ع
)

/**
 * ARABIC LETTER SUPERSCRIPT ALEF.
 *
 * The mushaf writes a long ā after a letter without a carrier as this mark —
 * `ٱلْعَٰلَمِينَ`, `مَٰلِكِ`, `ٱلصِّرَٰطَ` — while a recogniser writes the vowel
 * out in full, `العالمين`. [normalizeArabic] deletes it with the rest of the
 * tashkeel, which silently costs a letter: measured against the shipped engine,
 * `ٱلْعَٰلَمِينَ` and `الْعَالَمِينَ` come out one letter apart and every such
 * word is graded at 0.875 confidence instead of a perfect match.
 *
 * It is a letter, not a vowel mark, so matching expands it before normalising.
 * `normalizeArabic` itself is left alone: it is pinned to the web reference by
 * `GoldenParityTest`, and expansion is only ever right for comparison.
 */
private const val DAGGER_ALEF = '\u0670'

/** [normalizeArabic] plus the phoneme collapse above. */
fun phonemicNormalize(text: String): String {
    val base = normalizeArabic(text.replace(DAGGER_ALEF, 'ا'))
    if (base.isEmpty()) return ""
    val sb = StringBuilder(base.length)
    for (ch in base) {
        sb.append(PHONEME_MAP[ch] ?: ch)
    }
    return sb.toString()
}

/**
 * Split into words the way the JS `String.split(" ")` does.
 *
 * Note the deliberate fidelity to JS: splitting an empty string yields a
 * one-element list holding `""`, not an empty list. Callers rely on the word
 * lattice being index-parallel with the source text.
 */
internal fun splitWordsJs(text: String): List<String> {
    val trimmed = text.replace(WHITESPACE_RUN, " ").trim()
    if (trimmed.isEmpty()) return listOf("")
    return trimmed.split(" ")
}

/** Strip tatweel and collapse whitespace, matching `splitVerseWords`. */
internal fun splitVerseWords(text: String): List<String> = splitWordsJs(text.replace(TATWEEL, ""))

/** Levenshtein distance normalized to 0..1. */
internal fun levenshteinNorm(a: String, b: String): Double {
    if (a == b) return 0.0
    if (a.isEmpty() || b.isEmpty()) return 1.0
    val m = a.length
    val n = b.length
    var prev = DoubleArray(n + 1) { it.toDouble() }
    var curr = DoubleArray(n + 1)
    for (i in 1..m) {
        curr[0] = i.toDouble()
        for (j in 1..n) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
        }
        val swap = prev
        prev = curr
        curr = swap
    }
    return prev[n] / maxOf(m, n).toDouble()
}

/**
 * Phonetic distance 0..1 between two already-collapsed word forms.
 * Prefix matches are heavily discounted so the pointer follows a word mid-utterance.
 */
internal fun phoneticDistance(a: String, b: String): Double {
    if (a.isEmpty() || b.isEmpty()) return 1.0
    if (a == b) return 0.0
    val shorter = if (a.length < b.length) a else b
    val longer = if (a.length < b.length) b else a
    if (shorter.length >= 2 && longer.startsWith(shorter)) return 0.15
    return levenshteinNorm(a, b)
}

/** Full LCS length table for backtracking. */
private fun lcsTable(a: List<String>, b: List<String>): Array<IntArray> {
    val m = a.size
    val n = b.size
    val dp = Array(m + 1) { IntArray(n + 1) }
    for (i in 1..m) {
        for (j in 1..n) {
            dp[i][j] = if (a[i - 1] == b[j - 1]) {
                dp[i - 1][j - 1] + 1
            } else {
                maxOf(dp[i - 1][j], dp[i][j - 1])
            }
        }
    }
    return dp
}

/** Fraction of expected words that appear in the spoken text, via LCS. 0..1 */
fun compareTexts(spoken: String, correct: String): Double {
    val a = normalizeArabic(spoken)
    val b = normalizeArabic(correct)
    if (a.isEmpty() || b.isEmpty()) return 0.0
    val wordsSpoken = a.split(" ")
    val wordsCorrect = b.split(" ")
    val dp = lcsTable(wordsSpoken, wordsCorrect)
    val lcs = dp[wordsSpoken.size][wordsCorrect.size]
    return if (wordsCorrect.isNotEmpty()) lcs.toDouble() / wordsCorrect.size else 0.0
}

data class WordDiff(val word: String, val status: DiffStatus)

enum class DiffStatus { CORRECT, MISSED }

/** Per-word diff of the correct verse against spoken text, via LCS. */
fun diffWords(spoken: String, correct: String): List<WordDiff> {
    val aNorm = normalizeArabic(spoken)
    val bNorm = normalizeArabic(correct)
    val correctOriginalWords = splitWordsJs(correct)

    if (aNorm.isEmpty() || bNorm.isEmpty()) {
        return correctOriginalWords.map { WordDiff(it, DiffStatus.MISSED) }
    }

    val wordsSpoken = aNorm.split(" ")
    val wordsCorrect = bNorm.split(" ")
    val dp = lcsTable(wordsSpoken, wordsCorrect)

    val matched = BooleanArray(wordsCorrect.size)
    var i = wordsSpoken.size
    var j = wordsCorrect.size
    while (i > 0 && j > 0) {
        if (wordsSpoken[i - 1] == wordsCorrect[j - 1]) {
            matched[j - 1] = true
            i--
            j--
        } else if (dp[i - 1][j] > dp[i][j - 1]) {
            i--
        } else {
            j--
        }
    }

    return correctOriginalWords.mapIndexed { idx, word ->
        WordDiff(word, if (matched[idx]) DiffStatus.CORRECT else DiffStatus.MISSED)
    }
}

/**
 * Display state for one expected word.
 *
 * [CURRENT] is not an independent state — it is overlaid on top of whatever the
 * aligner decided, so the pulse follows the reciter's voice.
 */
enum class WordStatus {
    /** Not reached yet. */
    DEFAULT,

    /** Confident match (substitution cost <= STRONG_THRESHOLD). */
    CORRECT,

    /** Close-but-imperfect match. */
    WEAK,

    /** Skipped, or paired with something too distant to credit. */
    MISSED,

    /** Where the aligner thinks the reciter is right now. */
    CURRENT,
}

data class VerseLockedAlignment(
    /** Display status per expected word, index-parallel with the source verse. */
    val statuses: List<WordStatus>,
    /** Per expected word: the normalized spoken token paired with it, or null. */
    val alignedSpokenNorm: List<String?>,
    /** Per expected word: match confidence in 0..1. 1 = exact, 0 = nothing paired. */
    val confidences: List<Double>,
)

data class VerseLockedOptions(
    /** `"correctNorm|spokenNorm"` pairs a teacher has explicitly accepted. */
    val acceptedPairs: Set<String> = emptySet(),
    /** When true, distinguish weakly-matched words instead of calling them correct. */
    val emitWeak: Boolean = false,
)

/**
 * Needleman-Wunsch alignment of a spoken transcript against one known ayah.
 *
 * The ayat is the lattice: every expected word must be accounted for, either
 * paired with something spoken or marked missed. This is what produces the
 * live word-by-word highlighting in the Hifz studio.
 */
fun verseLockedAlign(
    spoken: String,
    correct: String,
    opts: VerseLockedOptions = VerseLockedOptions(),
): VerseLockedAlignment {
    val correctOriginalWords = splitVerseWords(correct)
    val wordsCorrect = correctOriginalWords.map { phonemicNormalize(it) }
    val n = wordsCorrect.size

    if (n == 0) {
        return VerseLockedAlignment(emptyList(), emptyList(), emptyList())
    }

    val spokenNorm = phonemicNormalize(spoken)
    if (spokenNorm.isEmpty()) {
        // Nothing heard yet: park the cursor on the first word.
        return VerseLockedAlignment(
            statuses = List(n) { if (it == 0) WordStatus.CURRENT else WordStatus.DEFAULT },
            alignedSpokenNorm = List(n) { null },
            confidences = List(n) { 0.0 },
        )
    }

    val wordsSpoken = spokenNorm.split(" ")
    val m = wordsSpoken.size

    val pairs = opts.acceptedPairs
    val emitWeak = opts.emitWeak

    // Substitution cost, with teacher-correction lookup short-circuiting to 0.
    fun subCost(si: Int, ci: Int): Double {
        if (pairs.isNotEmpty() && pairs.contains("${wordsCorrect[ci]}|${wordsSpoken[si]}")) return 0.0
        return phoneticDistance(wordsSpoken[si], wordsCorrect[ci])
    }

    val dp = Array(m + 1) { DoubleArray(n + 1) }
    val bt = Array(m + 1) { IntArray(n + 1) }

    for (i in 1..m) { dp[i][0] = i * AlignmentTuning.INS; bt[i][0] = 1 }
    for (j in 1..n) { dp[0][j] = j * AlignmentTuning.DEL; bt[0][j] = 2 }

    for (i in 1..m) {
        val isLastSpoken = i == m
        for (j in 1..n) {
            val diag = dp[i - 1][j - 1] + subCost(i - 1, j - 1)
            val up = dp[i - 1][j] + AlignmentTuning.INS
            val left = dp[i][j - 1] + (if (isLastSpoken) AlignmentTuning.DEL * AlignmentTuning.TAIL_BIAS else AlignmentTuning.DEL)
            var best = diag
            var dir = 0
            if (up < best) { best = up; dir = 1 }
            if (left < best) { best = left; dir = 2 }
            dp[i][j] = best
            bt[i][j] = dir
        }
    }

    val statuses = MutableList(n) { WordStatus.DEFAULT }
    val alignedSpokenNorm = arrayOfNulls<String>(n)
    val confidences = DoubleArray(n)

    var i = m
    var j = n
    var lastMatchedCorrectIdx = -1
    var pendingCurrent = -1

    while (i > 0 && j > 0) {
        when (bt[i][j]) {
            0 -> {
                val sub = subCost(i - 1, j - 1)
                alignedSpokenNorm[j - 1] = wordsSpoken[i - 1]
                confidences[j - 1] = maxOf(0.0, 1.0 - sub)
                when {
                    sub <= AlignmentTuning.STRONG_THRESHOLD -> {
                        statuses[j - 1] = WordStatus.CORRECT
                        if (j - 1 > lastMatchedCorrectIdx) lastMatchedCorrectIdx = j - 1
                    }
                    sub <= AlignmentTuning.WEAK_THRESHOLD -> {
                        statuses[j - 1] = if (emitWeak) WordStatus.WEAK else WordStatus.CORRECT
                        if (j - 1 > lastMatchedCorrectIdx) lastMatchedCorrectIdx = j - 1
                    }
                    i == m && sub <= AlignmentTuning.PENDING_THRESHOLD -> {
                        pendingCurrent = j - 1
                    }
                    else -> {
                        statuses[j - 1] = WordStatus.MISSED
                        if (j - 1 > lastMatchedCorrectIdx) lastMatchedCorrectIdx = j - 1
                    }
                }
                i--; j--
            }
            1 -> i--
            else -> {
                // Skipped expected word: mark missed only once we've passed it.
                if (j - 1 <= lastMatchedCorrectIdx) statuses[j - 1] = WordStatus.MISSED
                j--
            }
        }
    }

    if (pendingCurrent >= 0) {
        statuses[pendingCurrent] = WordStatus.CURRENT
    } else {
        val nextIdx = lastMatchedCorrectIdx + 1
        if (nextIdx < statuses.size) statuses[nextIdx] = WordStatus.CURRENT
    }

    return VerseLockedAlignment(
        statuses = statuses,
        alignedSpokenNorm = alignedSpokenNorm.toList(),
        confidences = confidences.toList(),
    )
}
