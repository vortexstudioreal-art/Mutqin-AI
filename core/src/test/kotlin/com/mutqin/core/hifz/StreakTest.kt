package com.mutqin.core.hifz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Streaks and coverage.
 *
 * Both are derived from the session log, so the tests here are really tests of the
 * derivation: no stored counter to drift, no second source of truth. The streak
 * cases matter most — a learner opening the app in the morning has not practised
 * today yet, and showing "0" would be a lie that punishes them for being early.
 */
class StreakTest {

    private fun session(date: String, id: Int = 1, from: Int = 1, to: Int = from) =
        HifzPracticeSession(
            blockId = HifzBlockId.SABAQ,
            surahId = id,
            fromVerse = from,
            toVerse = to,
            date = date,
            completedAt = "${date}T20:00:00Z",
            accuracy = 90.0,
            totalWords = 4,
        )

    @Test
    fun `no sessions is no streak`() {
        assertEquals(0, currentStreak(emptyList(), "2026-11-04"))
    }

    @Test
    fun `practising today starts a streak of one`() {
        assertEquals(1, currentStreak(listOf(session("2026-11-04")), "2026-11-04"))
    }

    @Test
    fun `yesterday still counts before today's sitting`() {
        // The important case: it is 08:00 and the learner has not recited yet.
        assertEquals(1, currentStreak(listOf(session("2026-11-03")), "2026-11-04"))
    }

    @Test
    fun `consecutive days accumulate`() {
        val sessions = listOf("2026-11-02", "2026-11-03", "2026-11-04").map { session(it) }
        assertEquals(3, currentStreak(sessions, "2026-11-04"))
    }

    @Test
    fun `several sessions in one day count once`() {
        val sessions = listOf(
            session("2026-11-04", id = 112, from = 1),
            session("2026-11-04", id = 112, from = 2),
            session("2026-11-04", id = 113, from = 1),
        )
        assertEquals(1, currentStreak(sessions, "2026-11-04"))
    }

    @Test
    fun `two missed days breaks the streak`() {
        val sessions = listOf(session("2026-11-01"), session("2026-11-02"))
        assertEquals(0, currentStreak(sessions, "2026-11-04"))
    }

    @Test
    fun `a gap inside the run stops the count`() {
        val sessions = listOf(
            session("2026-11-04"),
            session("2026-11-03"),
            // 2nd missing
            session("2026-11-01"),
        )
        assertEquals(2, currentStreak(sessions, "2026-11-04"))
    }

    @Test
    fun `a malformed date is ignored rather than fatal`() {
        val sessions = listOf(session("not-a-date"), session("2026-11-04"))
        assertEquals(1, currentStreak(sessions, "2026-11-04"))
    }

    // --- coverage ---

    @Test
    fun `coverage counts each ayah once even across sessions`() {
        val sessions = listOf(
            session("2026-11-04", id = 112, from = 1, to = 2),
            session("2026-11-04", id = 112, from = 1, to = 2),
            session("2026-11-04", id = 112, from = 2, to = 3),
        )
        assertEquals(3, totalAyahsMemorised(sessions))
    }

    @Test
    fun `the same verse number in two surahs is two ayat`() {
        val sessions = listOf(
            session("2026-11-04", id = 112, from = 1),
            session("2026-11-04", id = 113, from = 1),
        )
        assertEquals(2, totalAyahsMemorised(sessions))
    }

    @Test
    fun `coverage is per surah and inclusive`() {
        val sessions = listOf(
            session("2026-11-04", id = 112, from = 1, to = 4),
            session("2026-11-04", id = 113, from = 2, to = 2),
        )
        val bySurah = memorisedAyahsBySurah(sessions)
        assertEquals(setOf(1, 2, 3, 4), bySurah[112])
        assertEquals(setOf(2), bySurah[113])
        assertTrue(bySurah[114].isNullOrEmpty())
    }

    @Test
    fun `coverage is monotonic`() {
        // A number that can fall is worse than one that only rises: this is the
        // rule the dashboard percentages rely on.
        val older = (1..3).map { session("2026-11-04", id = 112, from = it) }
        val newer = older + session("2026-11-04", id = 112, from = 4)
        assertEquals(3, totalAyahsMemorised(older))
        assertEquals(4, totalAyahsMemorised(newer))
    }
}
