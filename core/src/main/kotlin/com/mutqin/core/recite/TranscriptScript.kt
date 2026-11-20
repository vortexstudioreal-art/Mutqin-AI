/**
 * Is the transcript even Arabic?
 *
 * Exists because a device with no Arabic speech model installed still reports
 * `isRecognitionAvailable() == true`, and then transcribes Quranic recitation
 * into Latin gibberish. Observed on a real Xiaomi:
 *
 * ```
 * onPartialResults: 'O"O3U. O,U,U'
 * onResults:       '?? ?? ???? ???'
 * ```
 *
 * The surah aligner cannot tell that apart from real speech. It normalises both
 * sides and finds spurious matches, so the app confidently colours words the
 * reciter never said and the Ustadh comments on nonsense. The grade is not
 * merely wrong, it is wrong in a way that looks authoritative.
 *
 * So the check happens before grading: if words came back and almost none of
 * them are Arabic letters, the engine cannot hear Arabic and there is nothing
 * to grade.
 */
package com.mutqin.core.recite

/** Arabic block plus the Arabic Supplement and Extended-A forms. */
private val ARABIC_LETTER = Regex("[ؠ-ۿݐ-ݿࢠ-ࣿﭐ-﷿ﹰ-﻿]")

/**
 * Share of letters in [text] that are Arabic script.
 *
 * Diacritics and punctuation are ignored, since tashkeel is not a letter and a
 * Quranic transcript is mostly diacritics. Returns 0.0 for text with no letters
 * at all, so an empty transcript is never mistaken for a working one.
 */
fun arabicLetterShare(text: String): Double {
    val letters = text.filter { it.isLetter() }
    if (letters.isEmpty()) return 0.0
    return letters.count { ARABIC_LETTER.containsMatchIn(it.toString()) }.toDouble() / letters.length
}

/**
 * True when [text] contains real words but almost none are Arabic.
 *
 * @param threshold share below which the transcript is considered unusable.
 *   Quranic text is overwhelmingly Arabic letters, so a genuine transcription
 *   sits far above 0.6; the observed gibberish sat at 0.0.
 */
fun looksLikeNonArabicGibberish(text: String, threshold: Double = 0.2): Boolean {
    if (text.isBlank()) return false
    val letters = text.filter { it.isLetter() }.length
    if (letters < MIN_LETTERS_FOR_JUDGEMENT) return false
    return arabicLetterShare(text) < threshold
}

/** Below this many letters there is not enough evidence to judge the script. */
const val MIN_LETTERS_FOR_JUDGEMENT = 3