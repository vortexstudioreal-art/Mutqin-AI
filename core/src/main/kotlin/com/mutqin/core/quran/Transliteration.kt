package com.mutqin.core.quran

/**
 * A readable Latin pronunciation of Quranic Arabic.
 *
 * ## Why this exists in `core`
 *
 * The ayah sheet is only useful if it works on a plane. A transliteration that
 * is fetched from a server is a transliteration that disappears exactly when a
 * learner is revising offline, and the app already ships the Arabic text. This
 * is a deterministic fallback: no network, no assets, no second copy of the
 * Quran to keep in sync.
 *
 * ## What it is not
 *
 * It is **not** a tajweed guide and not a substitute for the reciter. A rule
 * cannot hear an idgham or know that a particular alif is silent; the UI labels
 * it "approximate" for that reason. The rules below handle the features that
 * change the *readable shape* of a word — the article, shadda, long vowels,
 * tanwin, hamzat wasl — which is enough to help a learner find the word they
 * are looking at.
 *
 * Every decision is pure and testable, so a better transliteration table can
 * replace it later without touching the reader.
 */
object QuranTransliteration {

    /** Latin form of each Arabic consonant. */
    private val CONSONANTS: Map<Char, String> = mapOf(
        'ب' to "b", 'ت' to "t", 'ث' to "th", 'ج' to "j", 'ح' to "ḥ",
        'خ' to "kh", 'د' to "d", 'ذ' to "dh", 'ر' to "r", 'ز' to "z",
        'س' to "s", 'ش' to "sh", 'ص' to "ṣ", 'ض' to "ḍ", 'ط' to "ṭ",
        'ظ' to "ẓ", 'ع' to "ʿ", 'غ' to "gh", 'ف' to "f", 'ق' to "q",
        'ك' to "k", 'ل' to "l", 'م' to "m", 'ن' to "n", 'ه' to "h",
        'و' to "w", 'ي' to "y",
    )

    /** Letters that assimilate the lām of the definite article. */
    private val SUN_LETTERS: Set<Char> = setOf(
        'ت', 'ث', 'د', 'ذ', 'ر', 'ز', 'س', 'ش', 'ص', 'ض', 'ط', 'ظ', 'ل', 'ن',
    )

    /** One-letter prefixes that can stand before the definite article. */
    private val PREFIX_LETTERS: Set<Char> = setOf('ب', 'ك', 'ف', 'و', 'ل', 'ت')

    private const val FATHA = '\u064E'
    private const val DAMMA = '\u064F'
    private const val KASRA = '\u0650'
    private const val SHADDA = '\u0651'
    private const val SUKUN = '\u0652'

    /** Uthmani sukun, drawn as a small high dotless head of khah. */
    private const val SMALL_SUKUN = '\u06E1'
    private const val SUPERSCRIPT_ALEF = '\u0670'

    private const val FATHATAN = '\u064B'
    private const val DAMMATAN = '\u064C'
    private const val KASRATAN = '\u064D'

    private const val ALEF = '\u0627'
    private const val ALEF_WASLA = '\u0671'
    private const val ALEF_MAKSURA = '\u0649'
    private const val WAW = '\u0648'
    private const val YEH = '\u064A'
    private const val HAMZA = '\u0621'
    private const val ALEF_HAMZA_ABOVE = '\u0623'
    private const val WAW_HAMZA = '\u0624'
    private const val ALEF_HAMZA_BELOW = '\u0625'
    private const val YEH_HAMZA = '\u0626'
    private const val ALEF_MADDA = '\u0622'

    private val HAMZA_CARRIERS = setOf(
        HAMZA, ALEF_HAMZA_ABOVE, ALEF_HAMZA_BELOW, WAW_HAMZA, YEH_HAMZA,
    )

    private val MARKS = setOf(
        FATHA, DAMMA, KASRA, SHADDA, SUKUN, SMALL_SUKUN, SUPERSCRIPT_ALEF,
        FATHATAN, DAMMATAN, KASRATAN,
    )

    /** Every character that carries a sound or a consonant skeleton slot. */
    private val LETTERS: Set<Char> =
        CONSONANTS.keys + HAMZA_CARRIERS + setOf(
            ALEF, ALEF_WASLA, ALEF_MAKSURA, ALEF_MADDA,
        )

    /** Transliterate a run of Arabic text, preserving word boundaries. */
    fun of(arabic: String): String {
        val out = StringBuilder(arabic.length)
        var index = 0
        while (index < arabic.length) {
            val start = index
            while (index < arabic.length && !arabic[index].isWhitespace()) index++
            if (index > start) {
                if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
                out.append(transliterateWord(arabic.substring(start, index)))
            }
            while (index < arabic.length && arabic[index].isWhitespace()) index++
        }
        return out.toString().trim()
    }

    private fun transliterateWord(word: String): String {
        if (word.isEmpty()) return ""
        val bare = baseLetters(word)
        if (bare.isEmpty()) return ""

        divineName(bare, word)?.let { return it }

        val articleAt = articleIndex(word)
        val out = StringBuilder()
        var index = 0
        var lastVowel = ' '
        var lastConsonant: String? = null
        var lastConsonantPos = 0
        var skipShadda = false

        // Hamzat wasl with no article: its vowel is the first vowel in the
        // word — "ihdinā", not "ahdinā".
        if (articleAt != 0 && word[0] == ALEF_WASLA) {
            out.append(firstVowel(word) ?: 'a')
            index = 1
        }

        while (index < word.length) {
            if (index == articleAt) {
                val lam = index + 1
                val afterLam = lam + 1
                lastVowel = ' '
                lastConsonant = null

                // A shadda on the article's lām is the doubled lām of the
                // relative pronoun: "alladhīna", not "adh-dhīna". Start at the
                // lām and let the shadda double it.
                if (hasMarkShadda(word, lam + 1)) {
                    if (index == 0) out.append('a')
                    index = lam
                    continue
                }

                val nextPos = nextLetterIndex(word, afterLam)
                val next = nextPos?.let { word[it] }
                if (next != null && next in SUN_LETTERS) {
                    // Assimilated lām: "ash-shams". Emit the first half of the
                    // doubled consonant, then let the letter itself (with its
                    // shadda suppressed) provide the second half.
                    if (index == 0) out.append('a')
                    out.append(CONSONANTS.getValue(next)).append('-')
                    index = afterLam
                    skipShadda = nextPos != null && hasMarkShadda(word, nextPos + 1)
                } else {
                    // Moon letter: the lām is pronounced. After a prefix its
                    // vowel is elided — "bil-ghayb", "wal-ʿaṣr".
                    if (index == 0) out.append("al-") else out.append("l-")
                    index = afterLam
                }
                continue
            }

            val c = word[index]
            when {
                c == SHADDA -> {
                    if (skipShadda) {
                        skipShadda = false
                    } else {
                        // Arabic puts the shadda after the vowel in logical
                        // order (`بِّ`), but it doubles the consonant that
                        // precedes the vowel. Insert the second half before
                        // the vowel so "rabi" becomes "rabbi".
                        lastConsonant?.let { consonant ->
                            out.insert(lastConsonantPos + consonant.length, consonant)
                        }
                    }
                    index++
                }

                c == FATHA -> {
                    out.append('a')
                    lastVowel = 'a'
                    index++
                }

                c == DAMMA -> {
                    out.append('u')
                    lastVowel = 'u'
                    index++
                }

                c == KASRA -> {
                    out.append('i')
                    lastVowel = 'i'
                    index++
                }

                c == SUKUN || c == SMALL_SUKUN -> {
                    lastVowel = ' '
                    lastConsonant = null
                    index++
                }

                c == FATHATAN -> {
                    out.append("an")
                    lastVowel = ' '
                    lastConsonant = null
                    index++
                }

                c == DAMMATAN -> {
                    out.append("un")
                    lastVowel = ' '
                    lastConsonant = null
                    index++
                }

                c == KASRATAN -> {
                    out.append("in")
                    lastVowel = ' '
                    lastConsonant = null
                    index++
                }

                c == SUPERSCRIPT_ALEF -> {
                    appendLong(out, 'a', 'ā')
                    lastVowel = ' '
                    lastConsonant = null
                    index++
                }

                c == ALEF || c == ALEF_MAKSURA -> {
                    appendLong(out, 'a', 'ā')
                    lastVowel = ' '
                    lastConsonant = null
                    index++
                }

                c == ALEF_MADDA -> {
                    if (lastVowel == 'a') {
                        appendLong(out, 'a', 'ā')
                    } else {
                        out.append("ʾā")
                    }
                    lastVowel = ' '
                    lastConsonant = null
                    index++
                }

                c == WAW -> {
                    if (lastVowel == 'u' && !vowelFollows(word, index + 1)) {
                        appendLong(out, 'u', 'ū')
                        lastVowel = ' '
                        lastConsonant = null
                    } else {
                        out.append('w')
                        lastConsonant = "w"
                        lastConsonantPos = out.length - 1
                        lastVowel = ' '
                    }
                    index++
                }

                c == YEH -> {
                    if (lastVowel == 'i' && !vowelFollows(word, index + 1)) {
                        appendLong(out, 'i', 'ī')
                        lastVowel = ' '
                        lastConsonant = null
                    } else {
                        out.append('y')
                        lastConsonant = "y"
                        lastConsonantPos = out.length - 1
                        lastVowel = ' '
                    }
                    index++
                }

                c in HAMZA_CARRIERS -> {
                    out.append('ʾ')
                    lastConsonant = "ʾ"
                    lastConsonantPos = out.length - 1
                    lastVowel = ' '
                    index++
                }

                c in CONSONANTS -> {
                    val latin = CONSONANTS.getValue(c)
                    out.append(latin)
                    lastConsonant = latin
                    lastConsonantPos = out.length - latin.length
                    lastVowel = ' '
                    index++
                }

                // Tatweel, waqf marks, small high letters and anything else
                // that has no sound of its own.
                else -> index++
            }
        }

        return out.toString()
    }

    /**
     * The divine name, which the orthography spells in a way the letter rules
     * cannot recover: "الله" is "Allāh", not "al-lāh", and with a prefix the
     * article's vowel is elided — "billāh", "wallāh", "lillāh".
     */
    private fun divineName(bare: String, word: String): String? {
        val ending = caseEnding(word)
        val form = when (bare) {
            "الله", "ٱلله", "ألله" -> "Allāh"
            "لله" -> "lillāh"
            "بالله" -> "billāh"
            "والله" -> "wallāh"
            "فالله" -> "fallāh"
            "كالله" -> "kallāh"
            "تالله" -> "tallāh"
            "ولله" -> "walillāh"
            "فلله" -> "falillāh"
            else -> return null
        }
        return form + ending
    }

    /** The case ending written on the final hā of the divine name. */
    private fun caseEnding(word: String): String {
        val h = word.lastIndexOf('ه')
        if (h < 0) return ""
        for (i in h + 1 until word.length) {
            when (word[i]) {
                FATHATAN -> return "an"
                DAMMATAN -> return "un"
                KASRATAN -> return "in"
                FATHA -> return "a"
                DAMMA -> return "u"
                KASRA -> return "i"
            }
        }
        return ""
    }

    /** Index of the definite article in this word, or -1. */
    private fun articleIndex(word: String): Int {
        if (isArticleAt(word, 0)) return 0
        if (word.getOrNull(0) in PREFIX_LETTERS && isArticleAt(word, 2)) return 2
        return -1
    }

    private fun isArticleAt(word: String, i: Int): Boolean {
        if (word.getOrNull(i) != ALEF && word.getOrNull(i) != ALEF_WASLA) return false
        if (word.getOrNull(i + 1) != 'ل') return false

        // A shadda directly on the article's lām: the relative pronoun
        // ("alladhīna"), which is still an article-shaped prefix.
        if (word.getOrNull(i + 2) == SHADDA) return true

        // The lām is normally unvowelled. If it carries no mark at all, accept
        // the article only when the next letter is doubled (a sun letter).
        var j = i + 2
        while (j < word.length && word[j] in MARKS) {
            if (word[j] == SUKUN || word[j] == SMALL_SUKUN) return true
            j++
        }
        return j < word.length && hasMarkShadda(word, j + 1)
    }

    /** True when a shadda appears among the marks that follow [from]. */
    private fun hasMarkShadda(word: String, from: Int): Boolean {
        var i = from
        while (i < word.length && word[i] in MARKS) {
            if (word[i] == SHADDA) return true
            i++
        }
        return false
    }

    /** Append a long vowel, upgrading a short vowel already written. */
    private fun appendLong(out: StringBuilder, short: Char, long: Char) {
        if (out.isNotEmpty() && out.last() == short) {
            out.setCharAt(out.length - 1, long)
        } else {
            out.append(long)
        }
    }

    private fun vowelFollows(word: String, from: Int): Boolean {
        var i = from
        while (i < word.length) {
            when (word[i]) {
                FATHA, DAMMA, KASRA, FATHATAN, DAMMATAN, KASRATAN -> return true
                SHADDA, SUKUN, SMALL_SUKUN, SUPERSCRIPT_ALEF -> i++
                else -> return false
            }
        }
        return false
    }

    /** First vowel mark in the word, used for hamzat wasl. */
    private fun firstVowel(word: String): Char? {
        for (c in word) {
            when (c) {
                FATHA -> return 'a'
                DAMMA -> return 'u'
                KASRA -> return 'i'
            }
        }
        return null
    }

    private fun nextLetterIndex(word: String, from: Int): Int? {
        for (i in from until word.length) {
            if (word[i] in LETTERS) return i
        }
        return null
    }

    /** The consonantal skeleton, with all marks removed. */
    private fun baseLetters(word: String): String = buildString {
        for (c in word) {
            if (c in LETTERS) append(c)
        }
    }
}
