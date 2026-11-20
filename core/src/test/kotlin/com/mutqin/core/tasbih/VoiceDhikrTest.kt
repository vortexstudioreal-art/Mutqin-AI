package com.mutqin.core.tasbih

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Voice counting has one job: turn a cumulative transcript into a number of
 * repetitions without double-counting. The cases that matter are the spelling
 * differences a recogniser introduces and a transcript that grows one word at a
 * time.
 */
class VoiceDhikrTest {

    private val subhanAllah = TASBIH_PHRASES.first { it.id == "subhanallah" }
    private val allahuAkbar = TASBIH_PHRASES.first { it.id == "allahuakbar" }

    @Test
    fun `normalisation removes harakat and unifies alef spellings`() {
        assertEquals("سبحان الله", normalizeArabic("سُبْحَانَ اللَّهِ"))
        assertEquals("الله اكبر", normalizeArabic("اللَّهُ أَكْبَرُ"))
        // A decoder that writes bare alef still matches the Uthmani phrase.
        assertEquals("الله اكبر", normalizeArabic("الله اكبر"))
    }

    @Test
    fun `ta marbuta and alif maqsura are folded`() {
        assertEquals("صلاه", normalizeArabic("صلاة"))
        assertEquals("هدي", normalizeArabic("هدى"))
    }

    @Test
    fun `counting finds repeated phrases in one transcript`() {
        assertEquals(2, countDhikr("سبحان الله سبحان الله", subhanAllah.arabic))
        assertEquals(0, countDhikr("سبحان", subhanAllah.arabic))
    }

    @Test
    fun `a phrase inside a longer utterance still counts`() {
        assertEquals(1, countDhikr("الله أكبر كبيرا", allahuAkbar.arabic))
    }

    @Test
    fun `matches do not overlap`() {
        // "الله الله أكبر" contains the phrase once, not twice.
        assertEquals(1, countDhikr("الله الله أكبر", allahuAkbar.arabic))
    }

    @Test
    fun `a blank phrase never matches`() {
        assertEquals(0, countDhikr("سبحان الله", ""))
    }

    @Test
    fun `the counter reports only the new repetitions`() {
        val counter = VoiceDhikrCounter(subhanAllah)
        assertEquals(0, counter.update(""))
        assertEquals(1, counter.update("سبحان الله"))
        assertEquals(0, counter.update("سبحان الله"))
        assertEquals(1, counter.update("سبحان الله سبحان الله"))
        assertEquals(2, counter.count)
    }

    @Test
    fun `a phrase split across two segments is counted when it completes`() {
        val counter = VoiceDhikrCounter(subhanAllah)
        assertEquals(0, counter.update("سبحان"))
        assertEquals(1, counter.update("سبحان الله"))
    }

    @Test
    fun `a revised transcript never takes beads off the string`() {
        val counter = VoiceDhikrCounter(subhanAllah)
        assertEquals(2, counter.update("سبحان الله سبحان الله"))
        // The decoder revises and merges the two repetitions into one.
        assertEquals(0, counter.update("سبحان الله"))
        assertEquals(2, counter.count)
    }

    @Test
    fun `reset starts a new session`() {
        val counter = VoiceDhikrCounter(subhanAllah)
        counter.update("سبحان الله")
        counter.reset()
        assertEquals(0, counter.count)
        assertEquals(1, counter.update("سبحان الله"))
        assertEquals(1, counter.update("سبحان الله سبحان الله"))
    }

    @Test
    fun `the shipped phrases carry the classical targets`() {
        assertEquals(33, TASBIH_PHRASES[0].target)
        assertEquals(33, TASBIH_PHRASES[1].target)
        assertEquals(34, TASBIH_PHRASES[2].target)
        assertTrue(TASBIH_PHRASES.map { it.id }.toSet().size == 3)
    }

    // --- edge matching --------------------------------------------------------

    @Test
    fun `a repetition with an extra word in the middle still counts`() {
        // The decoder heard "subhanallahi wa bihamdih" — the dhikr is in there.
        assertEquals(1, countDhikrByEdges("سبحان الله وبحمده", subhanAllah.arabic))
    }

    @Test
    fun `a repetition missing a middle word still counts`() {
        assertEquals(1, countDhikrByEdges("لا اله الله", "لا إله إلا الله"))
    }

    @Test
    fun `edges do not overlap either`() {
        assertEquals(1, countDhikrByEdges("الله الله أكبر", allahuAkbar.arabic))
    }

    @Test
    fun `a one-word phrase is matched exactly`() {
        assertEquals(2, countDhikrByEdges("الله الله", "الله"))
    }

    @Test
    fun `an opening word alone is not a repetition`() {
        assertEquals(0, countDhikrByEdges("سبحان", subhanAllah.arabic))
    }

    @Test
    fun `the counter accepts a mangled repetition`() {
        val counter = VoiceDhikrCounter(subhanAllah)
        assertEquals(0, counter.update("سبحان"))
        assertEquals(1, counter.update("سبحان الله وبحمده"))
        assertEquals(1, counter.count)
    }

    @Test
    fun `the counter never counts two phrases as one`() {
        // "Allahu Akbar" then "Alhamdulillah": one Akbar, no Alhamdulillah.
        assertEquals(
            1,
            countDhikrByEdges("الله أكبر الحمد لله", allahuAkbar.arabic),
        )
    }
}
