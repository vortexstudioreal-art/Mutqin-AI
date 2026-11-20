package com.mutqin.core.hifz

import com.mutqin.core.quran.surahById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ladder is the heart of both memorisation flows, and every rule in it is a
 * promise to the learner: three listens, no skipping the graded stages, and
 * credit only for a passed Recall. Those promises are checked here rather than
 * discovered by tapping through a phone.
 */
class FocusLessonTest {

    private fun lesson(vararg verses: Int) = FocusLesson(verses.toList())

    @Test
    fun `a lesson starts at listen with nothing hidden`() {
        val l = lesson(1)
        assertEquals(FocusStage.LISTEN, l.stage)
        assertEquals(0f, l.hiddenShare, 0.0001f)
        assertEquals(3, l.playsRemaining)
        assertFalse(l.canAdvance)
    }

    @Test
    fun `listen unlocks only after three plays`() {
        var l = lesson(1)
        l = l.listened()
        assertEquals(2, l.playsRemaining)
        assertFalse(l.canAdvance)
        l = l.listened()
        assertEquals(1, l.playsRemaining)
        assertFalse(l.canAdvance)
        l = l.listened()
        assertEquals(0, l.playsRemaining)
        assertTrue(l.canAdvance)
    }

    @Test
    fun `plays are capped so the caption cannot overflow`() {
        var l = lesson(1)
        repeat(10) { l = l.listened() }
        assertEquals(FOCUS_MIN_LISTEN_PLAYS, l.plays)
        assertEquals(0, l.playsRemaining)
    }

    @Test
    fun `the learner moves listen to echo to fill, but never past fill`() {
        val listened = lesson(1).listened().listened().listened()
        val echo = listened.advance()
        assertEquals(FocusStage.ECHO, echo.stage)

        val fill = echo.advance()
        assertEquals(FocusStage.FILL, fill.stage)
        assertEquals(0, fill.fillStep)

        // Tapping cannot sneak into Recall.
        assertEquals(FocusStage.FILL, fill.advance().stage)
        assertEquals(FocusStage.FILL, fill.advance().advance().stage)
    }

    @Test
    fun `a failed stage changes nothing`() {
        val fill = lesson(1).listened().listened().listened().advance().advance()
        assertEquals(fill, fill.grade(0.0))
        assertEquals(fill, fill.grade(0.79))
        assertEquals(fill, fill.grade(0.799))
    }

    @Test
    fun `fill hides more each round and then becomes recall`() {
        var l = lesson(1).listened().listened().listened().advance().advance()
        assertEquals(0.3f, l.hiddenShare, 0.0001f)

        l = l.grade(0.8)
        assertEquals(FocusStage.FILL, l.stage)
        assertEquals(1, l.fillStep)
        assertEquals(0.6f, l.hiddenShare, 0.0001f)

        l = l.grade(1.0)
        assertEquals(FocusStage.RECALL, l.stage)
        assertEquals(1f, l.hiddenShare, 0.0001f)
    }

    @Test
    fun `only a passed recall credits the group`() {
        var l = lesson(1).listened().listened().listened().advance().advance()
        l = l.grade(1.0).grade(1.0)
        assertEquals(FocusStage.RECALL, l.stage)

        val failed = l.grade(0.5)
        assertFalse(failed.credited)

        val passed = l.grade(FOCUS_PASS_MARK)
        assertTrue(passed.credited)
        assertTrue(passed.isComplete)
    }

    @Test
    fun `a group credits as one, not ayah by ayah`() {
        var l = lesson(1, 2, 3).listened().listened().listened().advance().advance()
        l = l.grade(1.0).grade(1.0).grade(1.0)
        assertTrue(l.credited)
        assertEquals(listOf(1, 2, 3), l.verses)
    }

    @Test
    fun `restart returns to listen with the same group`() {
        val done = lesson(2, 3).listened().listened().listened().advance().advance()
            .grade(1.0).grade(1.0).grade(1.0)
        val again = done.restart()
        assertEquals(FocusStage.LISTEN, again.stage)
        assertEquals(listOf(2, 3), again.verses)
        assertFalse(again.credited)
    }

    @Test
    fun `a lesson needs at least one verse`() {
        val error = runCatching { FocusLesson(emptyList()) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun `fill always leaves an anchor word visible`() {
        assertEquals(10, visibleWordCount(10, 0f))
        assertEquals(7, visibleWordCount(10, 0.3f))
        assertEquals(4, visibleWordCount(10, 0.6f))
        assertEquals(0, visibleWordCount(10, 1f))
        // One-word ayat would otherwise hide the entire ayah during Fill.
        assertEquals(1, visibleWordCount(1, 0.9f))
        assertEquals(0, visibleWordCount(0, 0.3f))
    }

    // --- resume point -------------------------------------------------------

    @Test
    fun `the resume point is the first ayah never passed, not today's first`() {
        val ikhlas = surahById(112)!!
        val lastWeek = HifzPracticeSession(
            blockId = HifzBlockId.SABAQ,
            surahId = 112,
            fromVerse = 1,
            toVerse = 2,
            date = "2026-10-28",
            completedAt = "2026-10-28T20:00:00Z",
            accuracy = 95.0,
            totalWords = 4,
        )
        // Today's helper would restart at 1; the resume point remembers 1 and 2.
        assertEquals(1, nextUnfinishedVerse(ikhlas, listOf(lastWeek), "2026-11-05"))
        assertEquals(3, firstUnpassedVerse(ikhlas, listOf(lastWeek)))
    }

    @Test
    fun `a fully passed surah resumes at its first ayah`() {
        val fatiha = surahById(1)!!
        val all = HifzPracticeSession(
            blockId = HifzBlockId.SABAQ,
            surahId = 1,
            fromVerse = 0,
            toVerse = fatiha.verses.lastIndex,
            date = "2026-10-01",
            completedAt = "2026-10-01T20:00:00Z",
            accuracy = 90.0,
            totalWords = 4,
        )
        assertEquals(fatiha.firstAyahIndex, firstUnpassedVerse(fatiha, listOf(all)))
        // Other surahs' sessions must not move this one.
        assertEquals(fatiha.firstAyahIndex, firstUnpassedVerse(fatiha, listOf(all.copy(surahId = 2))))
    }
}
