package com.mutqin.core.recite

import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.SurahVerse
import com.mutqin.core.tajweed.TajweedAnalyzer
import com.mutqin.core.ustadh.UstadhComposer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Ustadh must actually be able to *teach*, not just say "you missed one".
 *
 * The recite loop was passing `report = null` into [UstadhComposer] on every
 * turn, which made the composer's whole Tajweed branch unreachable. The engine
 * was present, tested, and never called, so the teacher could only ever report
 * missed words and where to resume.
 */
class UstadhTajweedWiringTest {

    private val surah = Surah(
        id = 112,
        name = "Al-Ikhlas",
        nameArabic = "الإخلاص",
        verses = listOf(
            SurahVerse(1, "بسم الله"),
            // The silent ha at the end — a real, text-detectable fault.
            SurahVerse(2, "قل هو الله الصمد"),
        ),
    )

    @Test
    fun `session produces a report for a real ayah`() {
        val session = RecitationSession(surah)
        session.start(0)
        // Heard without the silent final ha.
        session.onTranscriptChanged("قل هو الله صمد", 0)
        session.settleIfDue(1_000)

        val report = session.tajweedFor(verseIdx = 1)
        assertTrue("expected the analyzer to look at ayah 1", report != null)
    }

    @Test
    fun `session refuses to analyse the Bismillah slot`() {
        val session = RecitationSession(surah)
        session.start(0)
        session.onTranscriptChanged("بسم الله", 0)
        session.settleIfDue(1_000)
        assertNull(session.tajweedFor(verseIdx = 0))
    }

    @Test
    fun `session returns null before anything has been recited`() {
        val session = RecitationSession(surah)
        session.start(0)
        assertNull(session.tajweedFor(verseIdx = 1))
    }

    @Test
    fun `the composed script speaks a tajweed fault when one is measured`() {
        val report = TajweedAnalyzer.analyze(
            expected = "قل هو الله الصمد",
            spoken = "قل هو الله صمد",
        )

        val comment = UstadhComposer.compose(
            ayahJustGraded = 1,
            report = report,
            mistakesInThisAyah = emptyList(),
            resumeWord = null,
            resumeAyahNumber = null,
            atEndOfSurah = true,
        )

        assertTrue(
            "the spoken script carried no tajweed content: '${comment.speech}'",
            comment.measured.isNotEmpty(),
        )
        assertTrue(
            "the teacher did not name the fault: '${comment.speech}'",
            comment.speech.contains("ha", ignoreCase = true),
        )
    }

    @Test
    fun `with a null report the teacher falls back to confirming the ayah`() {
        val comment = UstadhComposer.compose(
            ayahJustGraded = 1,
            report = null,
            mistakesInThisAyah = emptyList(),
            resumeWord = null,
            resumeAyahNumber = null,
            atEndOfSurah = true,
        )
        assertTrue(
            "expected the plain confirmation, got '${comment.speech}'",
            comment.speech.contains("is good"),
        )
        assertEquals(0, comment.measured.size)
    }
}