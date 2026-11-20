package com.mutqin.core.recite

import com.mutqin.core.quran.Surah
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The premature-grading guard.
 *
 * The bug these cover was reported straight off the device: "it marks before you
 * even reach the place". The aligner's single global pointer revises on every
 * debounced transcript update, so one noisy stretch of audio could move it
 * several ayat in one tick and the old code graded `pointer - 1` directly —
 * revealing colours for ayat the learner had never opened their mouth on.
 */
class AyahGradingTest {

    private val surah = Surah(
        id = 112,
        name = "Al-Ikhlas",
        nameArabic = "الإخلاص",
        verses = listOf(
            com.mutqin.core.quran.SurahVerse(1, "بسم الله"),
            com.mutqin.core.quran.SurahVerse(2, "قل هو"),
            com.mutqin.core.quran.SurahVerse(3, "الله الصمد"),
            com.mutqin.core.quran.SurahVerse(4, "لم يلد"),
            com.mutqin.core.quran.SurahVerse(5, "ولم يولد"),
        ),
    )

    private fun session() = RecitationSession(surah).apply { start(0) }

    /** A pointer parked on `verseIdx`, everything else untouched. */
    private fun at(verseIdx: Int, statuses: List<List<WordStatus>>): SurahAlignment =
        SurahAlignment(
            verseStatuses = statuses,
            alignedSpokenNorm = statuses.map { row -> row.map { null } },
            confidences = statuses.map { row -> row.map { 0.0 } },
            currentVerseIdx = verseIdx,
            currentWordIdx = 0,
        )

    private fun row(vararg s: WordStatus) = s.toList()

    @Test
    fun `does not grade the ayah the pointer is still inside`() {
        val s = session()
        val a = at(0, listOf(row(WordStatus.DEFAULT, WordStatus.CURRENT)))
        assertEquals(
            RecitationSession.GradeDecision.Wait,
            s.gradeNextVerse(a),
        )
        assertEquals(-1, s.gradedThroughVerseIdx)
    }

    @Test
    fun `does not grade a future ayah when the pointer jumps past it`() {
        val s = session()
        // Pointer landed on ayah 4 but ayah 1 has nothing credited in it yet:
        // exactly the shape of an ASR glitch.
        val a = at(
            4,
            listOf(
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
            ),
        )
        assertEquals(RecitationSession.GradeDecision.Wait, s.gradeNextVerse(a))
        assertEquals(-1, s.gradedThroughVerseIdx)
    }

    @Test
    fun `grades one ayah at a time even when the pointer is three ahead`() {
        val s = session()
        // Everything recited, pointer parked on the last ayah. Only the Bismillah
        // (slot 0) should come back, NOT all five.
        val a = at(
            4,
            listOf(
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CURRENT),
            ),
        )
        val first = s.gradeNextVerse(a)
        assertEquals(RecitationSession.GradeDecision.Graded(0), first)
        assertEquals(0, s.gradedThroughVerseIdx)
    }

    @Test
    fun `grades the next ayah once the pointer has moved off it`() {
        val s = session()
        s.gradeVerse(0)
        val a = at(
            2,
            listOf(
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CURRENT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
            ),
        )
        assertEquals(RecitationSession.GradeDecision.Graded(1), s.gradeNextVerse(a))
        assertEquals(1, s.gradedThroughVerseIdx)
    }

    @Test
    fun `waits when only a token of a long ayah is credited`() {
        val s = session()
        val long = List(10) { WordStatus.DEFAULT }.toMutableList()
        long[0] = WordStatus.CORRECT
        long[1] = WordStatus.CURRENT
        val a = at(1, listOf(row(WordStatus.DEFAULT, WordStatus.DEFAULT), long))
        assertEquals(RecitationSession.GradeDecision.Wait, s.gradeNextVerse(a))
    }

    @Test
    fun `does not deadlock on an ayah the reciter skipped entirely`() {
        val s = session()
        s.gradeVerse(0)
        // Ayah 1 got nothing and the pointer is now well past it: the learner has
        // demonstrably moved on and will never come back.
        val a = at(
            3,
            listOf(
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.MISSED, WordStatus.MISSED),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CURRENT, WordStatus.CURRENT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
            ),
        )
        assertEquals(RecitationSession.GradeDecision.Graded(1), s.gradeNextVerse(a))
        assertTrue("a skipped ayah must be flagged for revision", s.mistakes.contains(1))
    }

    @Test
    fun `reports done when the whole surah is graded`() {
        val s = session()
        s.gradeVerse(surah.verses.lastIndex)
        val a = at(surah.verses.lastIndex, emptyList())
        assertEquals(RecitationSession.GradeDecision.Done, s.gradeNextVerse(a))
    }

    @Test
    fun `never grades while paused`() {
        val s = session()
        s.pause()
        val a = at(
            3,
            listOf(
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
            ),
        )
        assertEquals(RecitationSession.GradeDecision.Done, s.gradeNextVerse(a))
        assertEquals(-1, s.gradedThroughVerseIdx)
    }

    /**
     * The "last word hangs" regression, now covered by [RecitationSession.finishAyahIfComplete].
     *
     * Android's recogniser only advances the pointer when the *next* ayah starts
     * matching. A learner who says an ayah's final word and then presses Stop
     * leaves the pointer sitting on that ayah: `behind > 0` never becomes true,
     * so the ayah was never coloured and the Ustadh never spoke. Because the
     * learner has already said every word, the stop action may judge it.
     */
    @Test
    fun `stopping after the last word grades the finished ayah`() {
        val s = session()
        val a = at(
            0,
            listOf(
                row(WordStatus.CORRECT, WordStatus.CURRENT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
            ),
        )
        assertEquals(0, s.finishAyahIfComplete(a))
        assertEquals(0, s.gradedThroughVerseIdx)
    }

    /** Stopping must not rescue an ayah that is only half recited. */
    @Test
    fun `stopping mid-ayah grades nothing`() {
        val s = session()
        val a = at(
            0,
            listOf(
                row(WordStatus.CORRECT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
            ),
        )
        assertNull(s.finishAyahIfComplete(a))
        assertEquals(-1, s.gradedThroughVerseIdx)
    }

    /** The Bismillah still cannot be graded early by the stop action either. */
    @Test
    fun `stopping never grades an ayah the pointer has not reached`() {
        val s = session()
        val a = at(
            2,
            listOf(
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.CORRECT, WordStatus.CORRECT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
                row(WordStatus.DEFAULT, WordStatus.DEFAULT),
            ),
        )
        assertNull(s.finishAyahIfComplete(a))
        assertEquals(-1, s.gradedThroughVerseIdx)
    }
}