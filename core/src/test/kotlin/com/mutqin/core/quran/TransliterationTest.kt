package com.mutqin.core.quran

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pinned behaviour for the offline transliterator.
 *
 * These are deliberately ordinary words from Al-Fatiha and the short surahs:
 * the point is not to claim a perfect transliteration but to make sure the
 * article, the divine name and the long vowels stay stable while the rules are
 * tuned.
 */
class TransliterationTest {

    @Test
    fun `al-fatiha first ayah`() {
        assertEquals(
            "bismi Allāhi ar-raḥmāni ar-raḥīmi",
            QuranTransliteration.of("بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ"),
        )
    }

    @Test
    fun `al-fatiha second ayah`() {
        assertEquals(
            "al-ḥamdu lillāhi rabbi al-ʿālamīna",
            QuranTransliteration.of("ٱلْحَمْدُ لِلَّهِ رَبِّ ٱلْعَٰلَمِينَ"),
        )
    }

    @Test
    fun `al-fatiha last ayah`() {
        assertEquals(
            "ghayri al-maghḍūbi ʿalayhim walā aḍ-ḍāllīna",
            QuranTransliteration.of("غَيْرِ ٱلْمَغْضُوبِ عَلَيْهِمْ وَلَا ٱلضَّآلِّينَ"),
        )
    }

    @Test
    fun `article assimilates before a sun letter`() {
        assertEquals(
            "ash-shamsi",
            QuranTransliteration.of("ٱلشَّمْسِ"),
        )
        assertEquals(
            "aṣ-ṣirāṭa",
            QuranTransliteration.of("ٱلصِّرَٰطَ"),
        )
    }

    @Test
    fun `article after a prefix elides its vowel`() {
        assertEquals(
            "bil-ghaybi",
            QuranTransliteration.of("بِالْغَيْبِ"),
        )
        assertEquals(
            "wash-shamsi",
            QuranTransliteration.of("وَٱلشَّمْسِ"),
        )
    }

    @Test
    fun `relative pronoun keeps its doubled lam`() {
        assertEquals(
            "alladhīna",
            QuranTransliteration.of("ٱلَّذِينَ"),
        )
    }

    @Test
    fun `a long vowel after waw is not a consonant`() {
        // "wālidayhi", not "wa-lid..." and not "wawlid...".
        assertEquals(
            "wālidayhi",
            QuranTransliteration.of("وَالِدَيْهِ"),
        )
    }

    @Test
    fun `hamzat wasl takes the first vowel`() {
        assertEquals(
            "ihdinā",
            QuranTransliteration.of("ٱهْدِنَا"),
        )
    }

    @Test
    fun `a word with no letters produces nothing`() {
        assertTrue(QuranTransliteration.of("  ۞  ").isEmpty())
    }

    @Test
    fun `transliteration is not the arabic text`() {
        val arabic = "قُلْ هُوَ ٱللَّهُ أَحَدٌ"
        val latin = QuranTransliteration.of(arabic)
        assertFalse(latin == arabic)
        assertTrue(latin.contains("Allāhu"))
    }
}
