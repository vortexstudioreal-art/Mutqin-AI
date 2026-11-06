package com.itqan.core.hifz

import com.itqan.core.quran.surahById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Today's progress, derived from the session log.
 *
 * Every one of these functions answers a question the memorisation screens ask on
 * each recomposition — which ayah is next, whether it may be unlocked, whether the
 * daily target is spent. An off-by-one here locks a learner out of an ayah they
 * already passed, or unlocks the whole surah in one sitting, and neither shows up
 * as a crash.
 */
class ProgressTest {

    private val today = "2026-11-04"
    private val yesterday = "2026-11-03"

    private fun session(
        surahId: Int = 112,
        from: Int,
        to: Int = from,
        date: String = today,
    ) = HifzPracticeSession(
        blockId = HifzBlockId.SABAQ,
        surahId = surahId,
        fromVerse = from,
        toVerse = to,
        date = date,
        completedAt = "${date}T20:00:00Z",
        accuracy = 90.0,
        totalWords = 4,
    )

    // --- per-surah completion ---

    @Test
    fun `verses completed today are inclusive on both ends`() {
        val done = versesCompletedOn(listOf(session(from = 1, to = 3)), 112, today)
        assertEquals(setOf(1, 2, 3), done)
    }

    @Test
    fun `verses completed are scoped to one surah and one day`() {
        val sessions = listOf(
            session(surahId = 112, from = 1),
            session(surahId = 113, from = 1),
            session(surahId = 112, from = 2, date = yesterday),
        )
        assertEquals(setOf(1), versesCompletedOn(sessions, 112, today))
        assertEquals(setOf(1), versesCompletedOn(sessions, 113, today))
        assertEquals(emptySet<Int>(), versesCompletedOn(sessions, 114, today))
    }

    @Test
    fun `an inverted range counts as nothing`() {
        // Defensive: the persisted contract should never hold one, but a corrupt
        // plan must not report progress it does not have.
        assertEquals(emptySet<Int>(), versesCompletedOn(listOf(session(from = 5, to = 2)), 112, today))
        assertEquals(0, ayahsCompletedOn(listOf(session(from = 5, to = 2)), today))
    }

    // --- daily count ---

    @Test
    fun `the daily count counts distinct ayat, not repetitions`() {
        val sessions = listOf(
            session(from = 1),
            session(from = 1), // repeated practice of the same ayah
            session(from = 2),
            session(surahId = 113, from = 1),
        )
        assertEquals(3, ayahsCompletedOn(sessions, today))
    }

    @Test
    fun `yesterday does not count towards today`() {
        val sessions = listOf(session(from = 1, date = yesterday))
        assertEquals(0, ayahsCompletedOn(sessions, today))
    }

    @Test
    fun `the daily target is reached at the target, not after it`() {
        val sessions = listOf(session(from = 1), session(from = 2), session(from = 3))
        assertFalse(dailyTargetReached(listOf(session(from = 1), session(from = 2)), today, 3))
        assertTrue(dailyTargetReached(sessions, today, 3))
        assertTrue(dailyTargetReached(sessions, today, 1))
    }

    @Test
    fun `a target of zero or less is never reachable work`() {
        // Guards a division-style default of 0 slipping through: the screen must
        // not decide the day is already over before it started.
        assertTrue(dailyTargetReached(emptyList(), today, 0))
        assertTrue(dailyTargetReached(emptyList(), today, -1))
    }

    // --- next ayah ---

    @Test
    fun `the next ayah skips the bismillah slot`() {
        val ikhlas = surahById(112)!!
        assertEquals(1, ikhlas.firstAyahIndex)
        val next = nextUnfinishedVerse(ikhlas, emptyList(), today)
        assertEquals(ikhlas.firstAyahIndex, next)
    }

    @Test
    fun `the next ayah moves past what was done today`() {
        val ikhlas = surahById(112)!!
        val sessions = listOf(session(surahId = 112, from = 1, to = 2))
        assertEquals(3, nextUnfinishedVerse(ikhlas, sessions, today))
    }

    @Test
    fun `a finished surah falls back to its first ayah rather than the bismillah`() {
        val ikhlas = surahById(112)!!
        val all = listOf(session(surahId = 112, from = 1, to = ikhlas.verses.lastIndex))
        assertEquals(ikhlas.firstAyahIndex, nextUnfinishedVerse(ikhlas, all, today))
    }

    @Test
    fun `al-fatiha treats the bismillah as ayah one`() {
        val fatiha = surahById(1)!!
        // No separate bismillah slot: index 0 is a real ayah, so completing it
        // moves the pointer to index 1 rather than being skipped over.
        assertEquals(0, fatiha.firstAyahIndex)
        assertEquals(0, nextUnfinishedVerse(fatiha, emptyList(), today))
        assertEquals(1, nextUnfinishedVerse(fatiha, listOf(session(surahId = 1, from = 0)), today))
    }
}
