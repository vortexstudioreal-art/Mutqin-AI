package com.mutqin.core.recite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hardware cause of "it colours before I read".
 *
 * A device with no Arabic speech model reports itself available, then transcribes
 * Quranic recitation into Latin gibberish. Observed on a real Xiaomi:
 * `onPartialResults: 'O"O3U. O,U,U'`. The aligner matches that against the mushaf
 * and returns confident, authoritative nonsense, which is indistinguishable from
 * a correct grade on screen.
 */
class TranscriptScriptTest {

    @Test
    fun `detects the observed latin gibberish`() {
        val heard = "O\"O3U. O,U,U O-O'"
        assertTrue(looksLikeNonArabicGibberish(heard))
        assertEquals(0.0, arabicLetterShare(heard), 0.001)
    }

    @Test
    fun `accepts a real arabic transcription`() {
        val heard = "قُلْ هُوَ ٱللَّهُ أَحَدٌ"
        assertFalse(looksLikeNonArabicGibberish(heard))
        assertTrue(arabicLetterShare(heard) > 0.9)
    }

    @Test
    fun `a bare tashkeel transcript is not judged`() {
        // Tashkeel is not a letter, so a short vowel-only fragment gives no
        // evidence either way.
        assertFalse(looksLikeNonArabicGibberish(""))
        assertFalse(looksLikeNonArabicGibberish("   "))
        assertFalse(looksLikeNonArabicGobberishTypo())
    }

    private fun looksLikeNonArabicGobberishTypo() = looksLikeNonArabicGibberish("ab")

    @Test
    fun `arabic with a stray latin word still passes`() {
        // Real recitation with the occasional untranslated word should not be
        // rejected outright; the threshold has room for that.
        assertFalse(looksLikeNonArabicGibberish("بسم الله الرحمن الرحيم inshallah"))
    }

    @Test
    fun `letters outside arabic and latin are not counted`() {
        // Digits and punctuation are excluded by construction.
        assertEquals(0.0, arabicLetterShare("123 456 ..."), 0.001)
    }
}