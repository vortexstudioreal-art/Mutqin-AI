package com.mutqin.core.tajweed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TajweedAnalyzerTest {

    // "قُلْ هُوَ ٱللَّهُ أَحَدٌ" — Al-Ikhlas ayah 1
    private val ikhlasAyah1 = "قُلْ هُوَ ٱللَّهُ أَحَدٌ"

    @Test
    fun `a perfect recitation produces no measured findings`() {
        val report = TajweedAnalyzer.analyze(ikhlasAyah1, ikhlasAyah1)
        assertTrue("expected no findings, got ${report.findings}", report.isClean)
    }

    @Test
    fun `rules that cannot be measured are reported as not measured, not as passed`() {
        val report = TajweedAnalyzer.analyze(ikhlasAyah1, ikhlasAyah1)
        // The point of this design: a flawless-looking report must not imply the
        // acoustic rules were checked.
        assertTrue(
            "unmeasurable rules should still be surfaced",
            report.notMeasured.isNotEmpty(),
        )
        assertTrue(
            "madd and ghunnah are acoustic and must be listed as unmeasured",
            report.notMeasured.any { it == TajweedRule.MUDD_LAZIM } &&
                report.notMeasured.any { it == TajweedRule.GHUNNAH },
        )
        assertTrue(
            "no acoustic rule may be presented as a measurement",
            report.findings.none { it.rule.detectability == TajweedDetectability.ACOUSTIC_ONLY },
        )
    }

    @Test
    fun `a dropped hamza is reported as certain`() {
        //-writing ٱللَّهُ but hearing الله
        val report = TajweedAnalyzer.analyze(ikhlasAyah1, "قل هو الله احد")
        val hamza = report.measured.filter { it.rule == TajweedRule.HAMZA_DROPPED }
        assertTrue("expected a dropped-hamza finding, got ${report.findings}", hamza.isNotEmpty())
        assertEquals(TajweedConfidence.CERTAIN, hamza.first().confidence)
    }

    @Test
    fun `a vocalised silent ha is flagged`() {
        // رحمة written, but heard as رحمة with a real heh
        val report = TajweedAnalyzer.analyze("رَحْمَة", "رَحْمَه")
        val finding = report.measured.firstOrNull { it.rule == TajweedRule.SILENT_HA_VOCALISED }
        assertNotNull("expected silent-ha finding, got ${report.findings}", finding)
        assertEquals(TajweedConfidence.LIKELY, finding!!.confidence)
    }

    @Test
    fun `alif maqsura read as ya is only ever possible, never certain`() {
        val report = TajweedAnalyzer.analyze("ٱلَّذِى", "الذي")
        val finding = report.measured.firstOrNull { it.rule == TajweedRule.ALEF_MAQSURA_CONFUSION }
        assertNotNull("expected maqsura finding", finding)
        // Deliberately weak: almost every ASR maps ى and ي to the same token, so
        // calling this certain would be lying to the learner.
        assertEquals(TajweedConfidence.POSSIBLE, finding!!.confidence)
    }

    @Test
    fun `a shadda that never came through is downgraded to likely`() {
        val report = TajweedAnalyzer.analyze("ٱللَّهُ", "الله")
        val shadda = report.measured.firstOrNull { it.rule == TajweedRule.SHADDA_OMITTED }
        assertNotNull("expected shadda finding, got ${report.findings}", shadda)
        // Recognisers strip diacritics by design, so this is a prompt to listen,
        // not an accusation.
        assertEquals(TajweedConfidence.LIKELY, shadda!!.confidence)
    }

    @Test
    fun `a word with no speech matched is possible, not certain`() {
        val report = TajweedAnalyzer.analyze(ikhlasAyah1, "قل هو")
        val unmatched = report.measured.filter { it.spokenWord == null }
        assertTrue("expected unmatched words", unmatched.isNotEmpty())
        assertTrue(
            "silence must never be reported as a definite omission",
            unmatched.all { it.confidence != TajweedConfidence.CERTAIN },
        )
    }

    @Test
    fun `an empty transcript produces no measured findings`() {
        val report = TajweedAnalyzer.analyze(ikhlasAyah1, "")
        // Nothing heard means nothing to accuse anyone of; only the unmeasured
        // list remains.
        assertTrue(report.measured.isEmpty())
        assertTrue(report.notMeasured.isNotEmpty())
    }

    @Test
    fun `every finding carries a non-empty note and an expected word`() {
        val report = TajweedAnalyzer.analyze(ikhlasAyah1, "قل هو الله احد")
        assertTrue(report.findings.isNotEmpty())
        for (f in report.findings) {
            assertTrue("finding ${f.rule} has no note", f.note.isNotBlank())
            assertTrue("finding ${f.rule} has no expected word", f.expectedWord.isNotBlank())
        }
    }

    @Test
    fun `word indices point back at the right expected word`() {
        val expected = "قُلْ هُوَ ٱللَّهُ أَحَدٌ"
        val report = TajweedAnalyzer.analyze(expected, "قل هو الله احد")
        val words = expected.split(Regex("\\s+"))
        for (f in report.findings) {
            assertEquals(
                "finding at index ${f.wordIndex} names the wrong word",
                words[f.wordIndex],
                f.expectedWord,
            )
        }
    }

    @Test
    fun `severity puts dropped letters ahead of cosmetic issues`() {
        val report = TajweedAnalyzer.analyze("ٱللَّذِى وَٱلْقَلَمِ", "الذي")
        val ranked = report.flaggedRules
        assertTrue(ranked.isNotEmpty())
        // LETTER_OMITTED/ SHADDA_OMITTED outrank everything cosmetic.
        if (ranked.size > 1) {
            val firstCosmetic = ranked.indexOfFirst { it == TajweedRule.LETTER_ADDED }
            if (firstCosmetic >= 0) {
                assertTrue(
                    "LETTER_OMITTED should outrank LETTER_ADDED, got $ranked",
                    ranked.indexOf(TajweedRule.LETTER_OMITTED) < firstCosmetic,
                )
            }
        }
    }

    @Test
    fun `the unmeasured list is exactly the acoustic rules`() {
        val report = TajweedAnalyzer.analyze(ikhlasAyah1, ikhlasAyah1)
        assertTrue(
            report.notMeasured.all { it.detectability == TajweedDetectability.ACOUSTIC_ONLY },
        )
        // Text-detectable rules must never appear in the unmeasured list, or the
        // UI would claim we cannot check something we actually can.
        assertTrue(report.notMeasured.none { it == TajweedRule.HAMZA_DROPPED })
    }

    @Test
    fun `analysis is stable - running twice gives the same report`() {
        val a = TajweedAnalyzer.analyze(ikhlasAyah1, "قل هو الله احد")
        val b = TajweedAnalyzer.analyze(ikhlasAyah1, "قل هو الله احد")
        assertEquals(a.findings, b.findings)
    }

    @Test
    fun `a spoken word cannot be matched twice`() {
        val report = TajweedAnalyzer.analyze("قُلْ هُوَ ٱللَّهُ أَحَدٌ", "قل")
        val spokenWords = report.findings.mapNotNull { it.spokenWord }
        assertEquals("each spoken token should pair with at most one expected word", spokenWords.size, spokenWords.toSet().size)
    }
}
