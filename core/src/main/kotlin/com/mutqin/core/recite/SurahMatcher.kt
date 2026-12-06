/**
 * Surah-level verse-locked alignment.
 *
 * Ported 1:1 from the web app's `src/lib/surah-matcher.ts`.
 *
 * Every word of every ayah is concatenated into one flat lattice, a single
 * Needleman-Wunsch pass aligns the spoken transcript against it, and the result
 * is scattered back into per-verse arrays. Because there is only ONE global
 * pointer, verse advancement is implicit — there is no manual reset and no
 * transcript slicing when the reciter crosses an ayah boundary.
 */
package com.mutqin.core.recite

import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.SurahVerse

data class SurahAlignment(
    /** Per-verse word statuses, index-parallel with `surah.verses`. */
    val verseStatuses: List<List<WordStatus>>,
    /** Per-verse, per-word: which normalized spoken token aligned here, or null. */
    val alignedSpokenNorm: List<List<String?>>,
    /** Per-verse, per-word: confidence 0..1. */
    val confidences: List<List<Double>>,
    /** Verse index the aligner believes the reciter is on. */
    val currentVerseIdx: Int,
    /** Word index within that verse. */
    val currentWordIdx: Int,
)

/**
 * Memoised word splits and phonemes for the aligner's hot path.
 *
 * `alignSurah` rebuilt the flat lattice from scratch on every transcript
 * update: splitting and normalising every word of the surah, several times a
 * second. The results depend only on the text, so they are cached. This is a
 * pure memo — the alignment it produces is byte-for-byte the same.
 */
private object WordCache {
    private val splits = object : LinkedHashMap<String, List<String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) =
            size > 1_024
    }
    private val norms = object : LinkedHashMap<String, String>(1_024, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) =
            size > 8_192
    }

    @Synchronized
    fun split(text: String): List<String> = splits.getOrPut(text) { splitVerseWords(text) }

    @Synchronized
    fun norm(word: String): String = norms.getOrPut(word) { phonemicNormalize(word) }
}

data class SurahAlignOptions(
    /** `"correctNorm|spokenNorm"` pairs a teacher has explicitly accepted. */
    val acceptedPairs: Set<String> = emptySet(),
    /**
     * Position-specific overrides, keyed `"surahId:verseIdx:wordIdx"`.
     *
     * Used when a learner says a word the ASR consistently mangles and the
     * teacher taps it once to teach the app what "correct" sounds like here.
     * Only applied when [surahId] is also supplied.
     */
    val acceptedSlots: Set<String> = emptySet(),
    /** Surah id, required for [acceptedSlots] to take effect. */
    val surahId: Int? = null,
    /** When true (default), weakly-matched words get the distinct WEAK status. */
    val emitWeak: Boolean = true,
)

/**
 * Align a transcript against a whole surah.
 *
 * Cost: one `(spokenWords + 1) x (surahWords + 1)` DP table per call. This runs
 * on every debounced transcript update (every 500ms in the web app), so it is
 * the hottest path in the app. Surah An-Nas is 50 words, which is fine; if you
 * ever align against Al-Baqarah (286 ayat, ~6000 words) this becomes a 6000x6000
 * table and will need banding or chunked alignment.
 */
fun alignSurah(
    spoken: String,
    surah: Surah,
    opts: SurahAlignOptions = SurahAlignOptions(),
): SurahAlignment {
    // ---- Build the flat lattice ----
    val flatOriginal = ArrayList<String>()
    val flatNorm = ArrayList<String>()
    val ownerVerse = ArrayList<Int>()
    val ownerWord = ArrayList<Int>()

    surah.verses.forEachIndexed { vi, verse ->
        WordCache.split(verse.text).forEachIndexed { wi, word ->
            flatOriginal.add(word)
            flatNorm.add(WordCache.norm(word))
            ownerVerse.add(vi)
            ownerWord.add(wi)
        }
    }
    val n = flatNorm.size

    if (n == 0) {
        return SurahAlignment(
            verseStatuses = emptyList(),
            alignedSpokenNorm = emptyList(),
            confidences = emptyList(),
            currentVerseIdx = 0,
            currentWordIdx = 0,
        )
    }

    // ---- Empty per-verse output skeletons ----
    val verseStatuses: Array<Array<WordStatus>> = Array(surah.verses.size) { vi ->
        Array(WordCache.split(surah.verses[vi].text).size) { WordStatus.DEFAULT }
    }
    val alignedSpokenNorm: Array<Array<String?>> = Array(surah.verses.size) { vi ->
        arrayOfNulls(WordCache.split(surah.verses[vi].text).size)
    }
    val confidences: Array<DoubleArray> = Array(surah.verses.size) { vi ->
        DoubleArray(WordCache.split(surah.verses[vi].text).size)
    }

    val spokenNorm = phonemicNormalize(spoken)
    if (spokenNorm.isEmpty()) {
        verseStatuses[0][0] = WordStatus.CURRENT
        return SurahAlignment(
            verseStatuses = verseStatuses.map { it.toList() },
            alignedSpokenNorm = alignedSpokenNorm.map { it.toList() },
            confidences = confidences.map { it.toList() },
            currentVerseIdx = 0,
            currentWordIdx = 0,
        )
    }

    val wordsSpoken = spokenNorm.split(" ")
    val m = wordsSpoken.size

    val pairs = opts.acceptedPairs
    val emitWeak = opts.emitWeak

    fun subCost(si: Int, ci: Int): Double {
        if (pairs.isNotEmpty() && pairs.contains("${flatNorm[ci]}|${wordsSpoken[si]}")) return 0.0
        return phoneticDistance(wordsSpoken[si], flatNorm[ci])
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
            // Tail bias: on the last spoken row, skipping remaining expected
            // words is cheap, so the aligner consumes the tail of the surah
            // instead of parking the cursor on the first unmatched word.
            val left = dp[i][j - 1] +
                (if (isLastSpoken) AlignmentTuning.DEL * AlignmentTuning.TAIL_BIAS else AlignmentTuning.DEL)
            var best = diag
            var dir = 0
            if (up < best) { best = up; dir = 1 }
            if (left < best) { best = left; dir = 2 }
            dp[i][j] = best
            bt[i][j] = dir
        }
    }

    var i = m
    var j = n
    var lastMatchedFlatIdx = -1

    // NOTE: the web original declares `pendingCurrentFlatIdx` and branches on it
    // when placing the cursor, but never assigns it — so that branch is dead
    // there too. Faithfully reproduced (never assigned) rather than "fixed",
    // because changing it would move the cursor and change grading. See
    // SurahMatcherTest."pending-branch-is-dead-and-cursor-falls-back-to-last-match".
    var pendingCurrentFlatIdx = -1

    while (i > 0 && j > 0) {
        when (bt[i][j]) {
            0 -> {
                val sub = subCost(i - 1, j - 1)
                val vi = ownerVerse[j - 1]
                val wi = ownerWord[j - 1]
                alignedSpokenNorm[vi][wi] = wordsSpoken[i - 1]
                confidences[vi][wi] = maxOf(0.0, 1.0 - sub)
                when {
                    sub <= AlignmentTuning.STRONG_THRESHOLD -> {
                        verseStatuses[vi][wi] = WordStatus.CORRECT
                        if (j - 1 > lastMatchedFlatIdx) lastMatchedFlatIdx = j - 1
                    }
                    sub <= AlignmentTuning.WEAK_THRESHOLD -> {
                        verseStatuses[vi][wi] = if (emitWeak) WordStatus.WEAK else WordStatus.CORRECT
                        if (j - 1 > lastMatchedFlatIdx) lastMatchedFlatIdx = j - 1
                    }
                    sub <= AlignmentTuning.PENDING_THRESHOLD -> {
                        // Borderline match, still credited so the final word of a
                        // surah isn't left uncoloured after a pause.
                        verseStatuses[vi][wi] = if (emitWeak) WordStatus.WEAK else WordStatus.CORRECT
                        if (j - 1 > lastMatchedFlatIdx) lastMatchedFlatIdx = j - 1
                    }
                    else -> {
                        verseStatuses[vi][wi] = WordStatus.MISSED
                        if (j - 1 > lastMatchedFlatIdx) lastMatchedFlatIdx = j - 1
                    }
                }
                i--; j--
            }
            1 -> i--
            else -> {
                // Skipped expected word — only mark missed once we've passed it.
                if (j - 1 <= lastMatchedFlatIdx) {
                    verseStatuses[ownerVerse[j - 1]][ownerWord[j - 1]] = WordStatus.MISSED
                }
                j--
            }
        }
    }

    // ---- Apply teacher slot overrides ----
    if (opts.acceptedSlots.isNotEmpty() && opts.surahId != null) {
        val surahId = opts.surahId
        for (vi in verseStatuses.indices) {
            for (wi in verseStatuses[vi].indices) {
                if (opts.acceptedSlots.contains("$surahId:$vi:$wi") &&
                    verseStatuses[vi][wi] != WordStatus.CORRECT
                ) {
                    verseStatuses[vi][wi] = WordStatus.CORRECT
                }
            }
        }
    }

    // ---- Place the "current" pointer ----
    // Sit on the LAST word the reciter actually said, so the pulse stops where
    // they paused, rather than jumping ahead to the next expected word.
    val cursorFlat = when {
        pendingCurrentFlatIdx >= 0 -> pendingCurrentFlatIdx
        lastMatchedFlatIdx >= 0 -> lastMatchedFlatIdx
        else -> 0
    }
    val cursorVi = ownerVerse[cursorFlat]
    val cursorWi = ownerWord[cursorFlat]
    // Overlay the pulse on top of whatever status that word already has.
    verseStatuses[cursorVi][cursorWi] = WordStatus.CURRENT

    return SurahAlignment(
        verseStatuses = verseStatuses.map { it.toList() },
        alignedSpokenNorm = alignedSpokenNorm.map { it.toList() },
        confidences = confidences.map { it.toList() },
        currentVerseIdx = cursorVi,
        currentWordIdx = cursorWi,
    )
}

/**
 * Convenience for a raw surah-shaped list, mirroring the web app's
 * `SurahLike` structural type. Useful for tests that don't need a full [Surah].
 */
fun alignSurah(
    spoken: String,
    verses: List<SurahVerse>,
    opts: SurahAlignOptions = SurahAlignOptions(),
): SurahAlignment = alignSurah(spoken, Surah(id = 0, name = "", nameArabic = "", verses = verses), opts)