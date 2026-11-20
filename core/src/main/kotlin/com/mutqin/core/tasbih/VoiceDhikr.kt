/**
 * Hands-free counting for the Tasbih.
 *
 * ## The contract this relies on
 *
 * [com.mutqin.core.recite.SpeechRecognizer] delivers the **whole session
 * transcript so far** on every update, never a delta. Counting repetitions is
 * therefore "how many times does the phrase occur in this string", and the
 * number the screen adds is the difference from the last answer. That also makes
 * the count self-healing: if a decoder revision merges two repetitions, the
 * count stops growing instead of inventing a third.
 *
 * ## Why the text is normalised
 *
 * Recognisers do not return the Uthmani spelling. They drop the harakat, write a
 * bare alef for أ / إ / آ, and often use ه where the mushaf has ة. Comparing raw
 * strings would match almost nothing, so both the transcript and the phrase go
 * through [normalizeArabic] first.
 *
 * ## Why matching is token-based
 *
 * "الله أكبر" appears inside longer utterances ("الله أكبر كبيرا"), and a phrase
 * can be split across two recogniser segments. Matching whole normalised words
 * handles both without the substring trap of counting "الله" as part of a longer
 * word. Matches do not overlap, so a phrase that contains itself cannot pay
 * twice.
 */
package com.mutqin.core.tasbih

/** One dhikr the tasbih can listen for. */
data class DhikrPhrase(
    /** Stable id, used as the storage key and the phrase's identity. */
    val id: String,
    /** The Uthmani spelling shown on screen. */
    val arabic: String,
    val transliteration: String,
    val meaning: String,
    /** Beads in one round. */
    val target: Int,
)

/**
 * The three phrases of the classical post-prayer tasbih, in order.
 *
 * SubhanAllah and Alhamdulillah are thirty-three each and Allahu Akbar is
 * thirty-four, which is the arrangement the Prophet ﷺ described and the one a
 * misbaha is strung for.
 */
val TASBIH_PHRASES = listOf(
    DhikrPhrase(
        id = "subhanallah",
        arabic = "سُبْحَانَ اللَّهِ",
        transliteration = "SubhanAllah",
        meaning = "Glory be to Allah",
        target = 33,
    ),
    DhikrPhrase(
        id = "alhamdulillah",
        arabic = "الْحَمْدُ لِلَّهِ",
        transliteration = "Alhamdulillah",
        meaning = "All praise is for Allah",
        target = 33,
    ),
    DhikrPhrase(
        id = "allahuakbar",
        arabic = "اللَّهُ أَكْبَرُ",
        transliteration = "Allahu Akbar",
        meaning = "Allah is the Greatest",
        target = 34,
    ),
)

/**
 * Strip what a recogniser is allowed to drop, and unify what it is allowed to
 * spell differently.
 *
 * The result is lower-case, single-spaced, and contains only letters and digits.
 * That is not a display form: it exists so two spellings of the same dhikr
 * compare equal.
 */
fun normalizeArabic(text: String): String {
    val out = StringBuilder(text.length)
    for (ch in text) {
        when (ch) {
            // Tatweel and the harakat/Quranic marks carry no phonetic identity
            // a recogniser would reproduce.
            '\u0640', in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED' -> Unit

            // Alef with hamza, alef with madda, and alef wasla all collapse to
            // the bare alef a decoder emits.
            'أ', 'إ', 'آ', 'ٱ' -> out.append('ا')

            // Alif maqsura and hamza on ya are written as ya.
            'ى', 'ئ' -> out.append('ي')

            // Hamza on waw is written as waw.
            'ؤ' -> out.append('و')

            // Ta marbuta is routinely transcribed as ha.
            'ة' -> out.append('ه')

            else -> if (ch.isLetterOrDigit()) out.append(ch.lowercaseChar()) else out.append(' ')
        }
    }
    return out.toString().replace(WHITESPACE, " ").trim()
}

private val WHITESPACE = Regex("\\s+")

/**
 * How many times [phrase] has been said in the cumulative [transcript].
 *
 * Both sides are normalised. Returns 0 for an empty phrase, so a blank setting
 * cannot make every transcript look like a match.
 */
fun countDhikr(transcript: String, phrase: String): Int {
    val heard = normalizeArabic(transcript).split(' ').filter { it.isNotEmpty() }
    val target = normalizeArabic(phrase).split(' ').filter { it.isNotEmpty() }
    if (heard.isEmpty() || target.isEmpty() || target.size > heard.size) return 0

    var count = 0
    var i = 0
    while (i <= heard.size - target.size) {
        if (target.indices.all { heard[i + it] == target[it] }) {
            count++
            i += target.size
        } else {
            i++
        }
    }
    return count
}

/**
 * How many times [phrase] has been said, judged by its **first and last word**.
 *
 * This is the matcher the Tasbih actually uses, and it exists because the exact
 * one above asks too much of a recogniser. A decoder routinely drops a word in
 * the middle of "سبحان الله وبحمده", inserts a stray "و", or closes a segment a
 * syllable early. Requiring every token meant the beads stalled precisely when
 * the learner was reciting correctly — the complaint that the voice counter
 * "does not work".
 *
 * A human listening for the dhikr does not check every word either: they hear
 * the opening and the closing and know what was said. So a repetition counts when
 * the first word is followed by the last word within a short window
 * ([maxExtra] words of slack beyond the phrase's own length).
 *
 * Matches still do not overlap, so "الله الله أكبر" is one repetition, not two.
 * A one-word phrase falls back to exact matching, because there is no edge to
 * anchor on.
 */
fun countDhikrByEdges(transcript: String, phrase: String, maxExtra: Int = 2): Int {
    val heard = normalizeArabic(transcript).split(' ').filter { it.isNotEmpty() }
    val target = normalizeArabic(phrase).split(' ').filter { it.isNotEmpty() }
    if (heard.isEmpty() || target.isEmpty()) return 0

    if (target.size == 1) {
        return heard.count { it == target.first() }
    }

    val first = target.first()
    val last = target.last()
    // A recogniser may drop a middle word as easily as it inserts one, so the
    // gap between the edges is allowed to be shorter than the phrase as well as
    // longer. The upper bound keeps a stray opening word from pairing with a
    // closing word said a sentence later.
    val maxBetween = (target.size - 2 + maxExtra).coerceAtLeast(0)

    var count = 0
    var i = 0
    while (i < heard.size) {
        if (heard[i] != first) {
            i++
            continue
        }
        val from = i + 1
        val to = minOf(i + 1 + maxBetween, heard.lastIndex)
        var end = -1
        if (from <= to) {
            for (j in from..to) {
                if (heard[j] == last) {
                    end = j
                    break
                }
            }
        }
        if (end >= 0) {
            count++
            i = end + 1
        } else {
            i++
        }
    }
    return count
}

/**
 * Turns a stream of cumulative transcripts into "how many new repetitions".
 *
 * The screen adds the returned number to its own bead count, which keeps the
 * tap counter and the voice counter on the same value: a learner can say the
 * dhikr twice, tap once, and end on three.
 *
 * A counter belongs to one phrase. Switching phrases mid-session should start a
 * fresh recogniser session as well, otherwise the new phrase's earlier
 * utterances in the shared transcript would be counted a second time.
 */
class VoiceDhikrCounter(private val phrase: DhikrPhrase) {

    /** Repetitions already reported, never more than the transcript supports. */
    var count: Int = 0
        private set

    /**
     * Feed the cumulative transcript; returns the repetitions to add.
     *
     * The count never goes down. A recogniser that revises its transcript and
     * drops a repetition must not take beads off the string — the learner
     * already saw them, and a counter that walks backward reads as a bug.
     */
    fun update(transcript: String): Int {
        // Both matchers run and the larger answer wins: the edge matcher catches
        // the mangled repetitions, the exact one keeps the counter honest on a
        // clean transcript.
        val total = maxOf(
            countDhikr(transcript, phrase.arabic),
            countDhikrByEdges(transcript, phrase.arabic),
        )
        val added = (total - count).coerceAtLeast(0)
        if (total > count) count = total
        return added
    }

    fun reset() {
        count = 0
    }
}
