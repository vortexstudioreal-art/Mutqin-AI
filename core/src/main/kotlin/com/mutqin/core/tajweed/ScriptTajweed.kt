package com.mutqin.core.tajweed

/**
 * Tajweed rules that are **visible in the script itself**.
 *
 * [TajweedAnalyzer] answers a different question — "did what you recited match
 * what is written" — using the recogniser's transcript. This file answers
 * "where in this line does a rule sit", which needs no audio at all.
 *
 * Only rules that a single word can prove are here. Ghunnah, qalqalah and madd
 * are marked by the letters and vowels themselves: a shadda on noon or meem, a
 * qalqalah letter carrying sukun, a maddah over a long vowel. Rules that depend
 * on the *next* word (idgham, ikhfa, iqlab) are deliberately absent — colouring
 * them from one word would guess, and a wrong tajweed colour teaches an error.
 *
 * Ranges are character offsets **within the supplied word**, so the caller can
 * add them to the word's offset in the ayah.
 */
object ScriptTajweed {

    enum class Rule { GHUNNAH, QALQALAH, MADD }

    data class Mark(val start: Int, val end: Int, val rule: Rule)

    private const val SHADDA = '\u0651'
    private const val SUKUN = '\u0652'
    private const val MADDAH = '\u0653'

    /** Alef with maddah (آ) is one precomposed character, madd by definition. */
    private const val ALEF_MADDA = '\u0622'

    private val QALQALAH_LETTERS = setOf('ق', 'ط', 'ب', 'ج', 'د')

    /** The letters that can carry a maddah: alef, waw, yeh. */
    private val MADD_CARRIERS = setOf('ا', 'و', 'ي')

    /**
     * Every visible tajweed mark in [word], left to right.
     *
     * Overlaps cannot occur between these three: ghunnah needs a shadda on
     * noon/meem, qalqalah needs a sukun on a different letter set, and madd
     * needs a maddah. A letter carrying two of those diacritics is not normal
     * orthography.
     */
    fun marks(word: String): List<Mark> {
        if (word.isEmpty()) return emptyList()
        val out = ArrayList<Mark>(2)

        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val next = word.getOrNull(i + 1)

            val rule = when {
                (ch == 'ن' || ch == 'م') && next == SHADDA -> Rule.GHUNNAH
                ch in QALQALAH_LETTERS && next == SUKUN -> Rule.QALQALAH
                ch in MADD_CARRIERS && next == MADDAH -> Rule.MADD
                ch == ALEF_MADDA -> Rule.MADD
                else -> null
            }

            if (rule == null) {
                i++
                continue
            }

            // A carrier plus its diacritic is one mark; the precomposed alef
            // madda is a single character and stands alone.
            val end = if (ch == ALEF_MADDA) i + 1 else i + 2
            out += Mark(start = i, end = end, rule = rule)
            i = end
        }
        return out
    }
}
