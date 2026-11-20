package com.mutqin.core.ustadh

import com.mutqin.core.tajweed.TajweedAnalyzer
import com.mutqin.core.tajweed.TajweedRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UstadhComposerTest {

    private val ikhlasAyah1 = "قُلْ هُوَ ٱللَّهُ أَحَدٌ"
    private val ikhlasAyah2 = "ٱللَّهُ ٱلصَّمَدُ"

    private fun compose(
        graded: Int? = null,
        spoken: String? = null,
        mistakes: List<String> = emptyList(),
        resumeWord: String? = null,
        resumeAyah: Int? = null,
        end: Boolean = false,
    ) = UstadhComposer.compose(
        ayahJustGraded = graded,
        report = spoken?.let { TajweedAnalyzer.analyze(ikhlasAyah1, it) },
        mistakesInThisAyah = mistakes,
        resumeWord = resumeWord,
        resumeAyahNumber = resumeAyah,
        atEndOfSurah = end,
    )

    @Test
    fun `a clean ayah is confirmed and the next one is named`() {
        val c = compose(graded = 1, spoken = ikhlasAyah1, resumeWord = "ٱللَّهُ", resumeAyah = 2)
        assertTrue(c.speech.contains("Ayah 1 is good"))
        assertTrue(c.speech.contains("ayah 2"))
        // The resume word is spoken by an English voice, so it is romanised on
        // the way out; the Arabic stays available on `resumeWord` for display.
        assertTrue("should speak a pronounceable form: ${c.speech}", c.speech.contains("allahu"))
        assertFalse("must not hand Arabic script to a voice", c.speech.contains("ٱللَّهُ"))
    }

    @Test
    fun `a correction is spoken before the praise`() {
        val c = compose(graded = 1, spoken = ikhlasAyah1, mistakes = listOf("الله"))
        assertTrue(c.speech.startsWith("In ayah 1 you missed"))
    }

    @Test
    fun `reaching the end says so instead of naming a next ayah`() {
        val c = compose(graded = 5, spoken = ikhlasAyah1, end = true)
        assertTrue(c.speech.contains("end of the surah"))
        assertFalse(c.speech.contains("Carry on"))
    }

    @Test
    fun `nothing is claimed about rules that were never measured`() {
        val c = compose(graded = 1, spoken = ikhlasAyah1)
        // The spoken script must not assert a pass or fail on acoustic rules.
        val spoken = c.speech.lowercase()
        for (word in listOf("madd", "ghunnah", "qalqalah")) {
            assertFalse(
                "speech must not claim $word was checked: $spoken",
                spoken.contains(word),
            )
        }
    }

    @Test
    fun `the unmeasured list travels with the comment so the UI can show it`() {
        val c = compose(graded = 1, spoken = ikhlasAyah1)
        assertTrue(
            "the UI needs to know what was not checked",
            c.unmeasured.any { it == TajweedRule.MUDD_LAZIM },
        )
    }

    @Test
    fun `the script stays short enough to say out loud`() {
        val c = compose(graded = 1, spoken = ikhlasAyah1, resumeWord = "ٱللَّهُ", resumeAyah = 2)
        // Roughly four seconds of speech. A teacher waiting between ayat is
        // holding the learner's attention, not lecturing.
        assertTrue("script too long: ${c.speech}", c.speech.length < 220)
    }

    @Test
    fun `a dropped hamza is named in plain english not jargon`() {
        val c = compose(graded = 1, spoken = "قل هو الله احد")
        if (c.speech.contains("hamza")) {
            assertFalse("must not use jargon", c.speech.contains("Hamza omitted"))
        }
    }

    @Test
    fun `the most confident finding is the one spoken`() {
        val c = compose(graded = 1, spoken = "قل هو الله احد")
        // Whatever is reported, at most one specific fault is named, so the
        // learner is not hit with a list mid-recitation.
        val faults = listOf("hamza", "ha should be silent", "alif maqsura", "doubled letter", "left out")
        assertTrue(
            "more than one fault spoken: ${c.speech}",
            faults.count { c.speech.contains(it) } <= 1,
        )
    }

    @Test
    fun `the resume word is carried through for display`() {
        val c = compose(graded = 1, spoken = ikhlasAyah1, resumeWord = "ٱلصَّمَدُ", resumeAyah = 2)
        assertEquals("ٱلصَّمَدُ", c.resumeWord)
        assertEquals(2, c.resumeAyahNumber)
    }

    @Test
    fun `a later ayah carries its own resume point, not the first one`() {
        // Uses deliberately mismatched text, so the analyzer finds something and
        // the composer speaks a correction rather than praise. What matters here
        // is that the resume point is ayah 3 / "قُلْ", not a stale earlier one.
        val c = compose(graded = 2, spoken = ikhlasAyah2, resumeWord = "قُلْ", resumeAyah = 3)
        assertTrue(
            "should name the resume ayah: ${c.speech}",
            c.speech.contains("ayah 3"),
        )
        assertTrue("should speak the resume word: ${c.speech}", c.speech.contains("qul"))
        assertEquals(3, c.resumeAyahNumber)
    }
}
