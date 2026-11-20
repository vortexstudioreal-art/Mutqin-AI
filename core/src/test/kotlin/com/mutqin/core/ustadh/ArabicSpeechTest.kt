package com.mutqin.core.ustadh

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Ustadh is spoken by an English text-to-speech voice, so anything it says
 * about Quranic words has to be written the way an English reader would say it.
 * Handing Arabic script to that voice is how "beginning with ٱللَّهُ" became
 * "beginning with." on the device.
 */
class ArabicSpeechTest {

    @Test
    fun `a word with a shadda and vowels becomes pronounceable`() {
        assertEquals("allahu", ArabicSpeech.speakableWord("ٱللَّهُ"))
    }

    @Test
    fun `a shadda written after an already doubled letter is not tripled`() {
        // Both a second lam AND a shadda are present in the source text.
        assertEquals("allah", ArabicSpeech.speakableWord("الله"))
    }

    @Test
    fun `sukun is silent and the short vowel still sounds`() {
        assertEquals("qul", ArabicSpeech.speakableWord("قُلْ"))
    }

    @Test
    fun `a plain word without diacritics is still romanised`() {
        assertEquals("qul", ArabicSpeech.speakableWord("قل"))
    }

    @Test
    fun `tanween endings are spelled out`() {
        assertEquals("ahadan", ArabicSpeech.speakableWord("أَحَدًا"))
    }

    @Test
    fun `latin text passes through so the caller needs no branch`() {
        assertEquals("Ayah", ArabicSpeech.speakableWord("Ayah"))
    }

    @Test
    fun `an empty word produces nothing rather than punctuation`() {
        assertEquals("", ArabicSpeech.speakableWord(""))
        assertEquals("", ArabicSpeech.speakableWord("   "))
    }
}
