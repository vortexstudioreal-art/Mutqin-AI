package com.mutqin.core.ustadh

/**
 * Turns a Quranic word into something an English text-to-speech voice can
 * actually pronounce.
 *
 * The Ustadh's script is English ("Carry on from ayah 3, beginning with …"), and
 * it is spoken by the phone's English voice. Handing that voice a word written
 * in Arabic script does not work: Android's English engine either skips the
 * token or reads the codepoints as punctuation, so the learner hears
 * "Carry on from ayah 3, beginning with." — the one word they needed is the one
 * that disappears.
 *
 * This is a *pronunciation aid*, not a scholarly transliteration scheme. It is
 * deterministic and lossy on purpose: doubled letters are doubled, short vowels
 * are spelled the way an English reader would say them, and the result only has
 * to be recognisable to someone who already knows the ayah.
 */
object ArabicSpeech {

    /** Vowel marks and other combining characters. */
    private const val FATHA = '\u064E'
    private const val DAMMA = '\u064F'
    private const val KASRA = '\u0650'
    private const val SHADDA = '\u0651'
    private const val SUKUN = '\u0652'
    private const val FATHATAN = '\u064B'
    private const val DAMMATAN = '\u064C'
    private const val KASRATAN = '\u064D'
    private const val TATWEEL = '\u0640'

    private val LETTERS: Map<Char, String> = mapOf(
        '\u0621' to "a",   // hamza
        '\u0622' to "aa",  // alef with madda
        '\u0623' to "a",   // alef with hamza above
        '\u0625' to "i",   // alef with hamza below
        '\u0624' to "u",   // waw with hamza
        '\u0626' to "i",   // ya with hamza
        '\u0627' to "a",   // alef
        '\u0671' to "a",   // alef wasla
        '\u0628' to "b",
        '\u062A' to "t",
        '\u062B' to "th",
        '\u062C' to "j",
        '\u062D' to "h",
        '\u062E' to "kh",
        '\u062F' to "d",
        '\u0630' to "dh",
        '\u0631' to "r",
        '\u0632' to "z",
        '\u0633' to "s",
        '\u0634' to "sh",
        '\u0635' to "s",
        '\u0636' to "d",
        '\u0637' to "t",
        '\u0638' to "z",
        '\u0639' to "a",   // ayn: writing it as a vowel keeps the word pronounceable
        '\u063A' to "gh",
        '\u0641' to "f",
        '\u0642' to "q",
        '\u0643' to "k",
        '\u0644' to "l",
        '\u0645' to "m",
        '\u0646' to "n",
        '\u0647' to "h",
        '\u0648' to "w",
        '\u0649' to "a",   // alef maqsura
        '\u064A' to "y",
        '\u0629' to "a",   // ta marbuta
    )

    /**
     * Romanise one word for speech.
     *
     * Returns the input unchanged when it contains no Arabic letters, so
     * already-Latin words pass through, and an empty string for input with
     * nothing speakable in it.
     */
    fun speakableWord(raw: String): String {
        if (raw.isBlank()) return ""
        if (raw.none { LETTERS.containsKey(it) }) return raw.trim()

        val out = StringBuilder(raw.length * 2)
        var lastConsonant: String? = null
        var prevConsonant: String? = null

        /** How many consonants are currently written with no vowel between them. */
        var consonantRun = 0

        /** Whether the source word carried any short-vowel marks at all. */
        var sawVowelMark = false

        /** The last thing written was tanween, which a following alef may silence. */
        var afterTanween = false

        /** Appends a short vowel, unless it is already the last sound written. */
        fun appendVowel(v: String) {
            if (!out.endsWith(v)) out.append(v)
            consonantRun = 0
            afterTanween = false
        }

        for (ch in raw) {
            when {
                ch == SHADDA -> {
                    // Doubling the consonant is what shadda means; an English
                    // reader will then lengthen it, which is the point.
                    //
                    // Many Quranic words spell the doubled letter out AND put a
                    // shadda on it (ٱللَّه, plus a fatha in between), so only
                    // double when the text has not already done it — otherwise
                    // "allah" comes out as "allalh".
                    lastConsonant?.let { c ->
                        if (c != prevConsonant) {
                            out.append(c)
                            consonantRun += 1
                        }
                        lastConsonant = c
                    }
                    afterTanween = false
                }

                ch == FATHA -> {
                    sawVowelMark = true
                    appendVowel("a")
                }

                ch == DAMMA -> {
                    sawVowelMark = true
                    appendVowel("u")
                }

                ch == KASRA -> {
                    sawVowelMark = true
                    appendVowel("i")
                }

                ch == FATHATAN -> {
                    sawVowelMark = true
                    appendVowel("an")
                    afterTanween = true
                }

                ch == DAMMATAN -> {
                    sawVowelMark = true
                    appendVowel("un")
                    afterTanween = true
                }

                ch == KASRATAN -> {
                    sawVowelMark = true
                    appendVowel("in")
                    afterTanween = true
                }

                ch == SUKUN -> Unit
                ch == TATWEEL -> Unit

                LETTERS.containsKey(ch) -> {
                    val latin = LETTERS.getValue(ch)

                    // Fathatan is written with a silent supporting alef
                    // (أَحَدًا). Saying it would turn "ahadan" into "ahadana".
                    if (afterTanween && (ch == 'ا' || ch == 'ى')) {
                        afterTanween = false
                    } else {
                        val consonant = latin.none { it in "aiu" }
                        if (consonant) {
                            // Arabic written without vowel marks still has
                            // vowels in speech. Three consonants in a row is
                            // unpronounceable for an English voice, so break the
                            // cluster the way a reader would: "allh" → "allah".
                            if (consonantRun >= 2) {
                                out.append('a')
                                consonantRun = 0
                            }
                            consonantRun += 1
                        } else {
                            consonantRun = 0
                        }
                        out.append(latin)
                        prevConsonant = lastConsonant
                        lastConsonant = latin
                        afterTanween = false
                    }
                }

                // Whitespace, punctuation, digits: leave them alone.
                else -> {
                    out.append(ch)
                    afterTanween = false
                }
            }
        }

        var result = out.toString().trim()

        // A word written entirely without vowel marks gives the voice nothing
        // to open on: "قل" romanises to "ql", which is a cough, not a word. When
        // there is not a single vowel to work with, open the first consonant
        // instead — "qul" is what a reader hearing the ayah will recognise.
        if (!sawVowelMark && result.none { it in "aiu" } && result.length >= 2) {
            result = result.substring(0, 1) + "u" + result.substring(1)
        }

        return result
    }
}
