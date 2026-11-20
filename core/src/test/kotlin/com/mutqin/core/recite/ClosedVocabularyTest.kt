package com.mutqin.core.recite

import com.mutqin.core.quran.bundledSurahs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Closed-vocabulary matching.
 *
 * The premise is that the learner's answer set is known: they are reciting a
 * surah we hold the text of. These pin the two halves of that — building the
 * grammar, and scoring against the mushaf without over-claiming.
 */
class ClosedVocabularyTest {

    private val vocab = buildClosedVocabulary(bundledSurahs)

    @Test
    fun `vocabulary is built from every bundled surah and stays bounded`() {
        // 114 surahs share about 14.6k distinct tashkeel-stripped words. The
        // invariant is that the answer set is finite and enumerable — not that
        // it is tiny. Recognition itself runs on one surah at a time; see the
        // next test for the size that actually matters.
        assertTrue("vocabulary should stay bounded, was ${vocab.size}", vocab.size in 1..20_000)
    }

    @Test
    fun `a single surah's vocabulary is small enough for a Vosk grammar`() {
        val ikhlas = bundledSurahs.first { it.id == 112 }
        val oneSurah = buildClosedVocabulary(listOf(ikhlas))
        assertTrue(
            "one surah's vocabulary should stay small, was ${oneSurah.size}",
            oneSurah.size in 1..200,
        )
    }

    @Test
    fun `words are tashkeel-stripped`() {
        // The first word of Al-Ikhlas ayah 1 is written with full marks.
        assertFalse("still carries diacritics", vocab.words.any { it.any { c -> c.code in 0x064B..0x065F } })
    }

    @Test
    fun `grammar json is a well formed array of quoted phrases`() {
        val json = vocab.grammarJson
        assertTrue(json.startsWith("["))
        assertTrue(json.endsWith("]"))
        // Every entry quoted, no stray characters.
        assertFalse(json.contains("\n"))
        assertEquals(vocab.size, Regex("\"[^\"]*\"").findAll(json).count())
    }

    @Test
    fun `allows a recognised word in any diacritic form`() {
        assertTrue(vocab.allows("ٱللَّهُ"))
        assertTrue(vocab.allows("اللَّه"))
        assertFalse(vocab.allows("zebra"))
        assertFalse(vocab.allows(""))
    }

    @Test
    fun `a clean transcript grades as ayah tier`() {
        val result = coarseAgreement(
            expectedAyahText = "قُلْ هُوَ ٱللَّهُ أَحَدٌ",
            transcript = "قل هو الله احد",
        )
        assertEquals(RecognitionTier.AYAH, result.tier)
        assertTrue(result.missing.isEmpty())
        assertTrue(result.isGradeable)
    }

    @Test
    fun `a dropped letter does not become a missing word`() {
        // A recogniser losing the alef of "الله" must not score it as missed.
        val result = coarseAgreement(
            expectedAyahText = "قُلْ هُوَ ٱللَّهُ أَحَدٌ",
            transcript = "قل هو لله احد",
        )
        assertTrue("should not be reported missing: ${result.missing}", result.missing.isEmpty())
    }

    @Test
    fun `unrelated audio is not gradeable`() {
        val result = coarseAgreement(
            expectedAyahText = "قُلْ هُوَ ٱللَّهُ أَحَدٌ",
            transcript = "hello world this is english",
        )
        assertFalse(result.isGradeable)
        assertEquals(RecognitionTier.NOT_MEASURED, result.tier)
    }

    @Test
    fun `a partial recitation lands on the coarse tier, not a confident one`() {
        val result = coarseAgreement(
            expectedAyahText = "قُلْ هُوَ ٱللَّهُ أَحَدٌ",
            transcript = "قل هو",
        )
        assertEquals(RecognitionTier.WORD_COARSE, result.tier)
        assertFalse("must not claim gradeable", result.isGradeable)
        assertTrue("should name what was missed", result.missing.isNotEmpty())
    }

    @Test
    fun `an empty transcript is never gradeable`() {
        val result = coarseAgreement("قُلْ هُوَ ٱللَّهُ أَحَدٌ", "")
        assertFalse(result.isGradeable)
    }
}