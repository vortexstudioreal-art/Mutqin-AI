package com.mutqin.core.ajr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Ajr and streak rules, pinned.
 *
 * These are the numbers the learner sees on Home and the numbers a Halaqa
 * leaderboard ranks people by, so the cases that matter are the ones where a
 * naive implementation gives a flattering but false answer: repeats, gaps, and
 * the day that has not finished yet.
 */
class AjrTest {

    private fun credit(date: String, surah: Int, ayah: Int) = AyahCredit(date, surah, ayah)

    @Test
    fun `ten ajr per distinct ayah`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-01", 112, 1),
                credit("2026-11-01", 112, 2),
            ),
        )
        assertEquals(2, ledger.totalAyahs)
        assertEquals(20, ledger.ajrPoints)
    }

    @Test
    fun `repeating an ayah on another day earns no second ajr`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-01", 112, 1),
                credit("2026-11-02", 112, 1),
            ),
        )
        assertEquals(1, ledger.totalAyahs)
        assertEquals(10, ledger.ajrPoints)
        // Both days still count as sitting, which is what the streak asks.
        assertEquals(1, ledger.ayatOn("2026-11-01"))
        assertEquals(1, ledger.ayatOn("2026-11-02"))
    }

    @Test
    fun `repeating an ayah on the same day is one credit`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-01", 1, 1),
                credit("2026-11-01", 1, 1),
                credit("2026-11-01", 1, 1),
            ),
        )
        assertEquals(1, ledger.ayatOn("2026-11-01"))
    }

    @Test
    fun `streak counts consecutive days with at least one ayah`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-05", 1, 1),
                credit("2026-11-06", 1, 2),
                credit("2026-11-07", 1, 3),
            ),
        )
        assertEquals(3, ledger.streak("2026-11-07"))
    }

    @Test
    fun `the current day not yet sat does not end the streak`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-05", 1, 1),
                credit("2026-11-06", 1, 2),
            ),
        )
        // It is now the 7th and nothing has been recited yet today.
        assertEquals(2, ledger.streak("2026-11-07"))
    }

    @Test
    fun `two empty days in a row end the streak`() {
        val ledger = AjrLedger(listOf(credit("2026-11-05", 1, 1)))
        assertEquals(0, ledger.streak("2026-11-07"))
    }

    @Test
    fun `a skipped day inside the run breaks it`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-01", 1, 1),
                credit("2026-11-03", 1, 2),
                credit("2026-11-04", 1, 3),
            ),
        )
        assertEquals(2, ledger.streak("2026-11-04"))
    }

    @Test
    fun `best streak survives a break`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-01", 1, 1),
                credit("2026-11-02", 1, 1),
                credit("2026-11-03", 1, 1),
                credit("2026-11-06", 1, 1),
            ),
        )
        assertEquals(3, ledger.bestStreak())
        assertEquals(1, ledger.streak("2026-11-06"))
    }

    @Test
    fun `an empty ledger has no streak and no points`() {
        val ledger = AjrLedger()
        assertEquals(0, ledger.streak("2026-11-07"))
        assertEquals(0, ledger.ajrPoints)
    }

    @Test
    fun `week totals run Monday to Sunday`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-02", 1, 1), // Monday
                credit("2026-11-08", 1, 1), // Sunday
                credit("2026-11-09", 1, 1), // next Monday
            ),
        )
        assertEquals("2026-11-02", weekStart("2026-11-05"))
        assertEquals("2026-11-08", weekEnd("2026-11-05"))
        assertEquals(2, ledger.ayatBetween(weekStart("2026-11-05"), weekEnd("2026-11-05")))
        assertEquals(1, ledger.ayatBetween(weekStart("2026-11-09"), weekEnd("2026-11-09")))
    }

    @Test
    fun `leaderboard ranks by ayat then name`() {
        val rows = listOf(
            LeaderRow("b", "Bilal", 4),
            LeaderRow("a", "Aisha", 9),
            LeaderRow("c", "Chad", 4),
        )
        val ranked = rankWeek(rows)
        assertEquals(listOf("Aisha", "Bilal", "Chad"), ranked.map { it.name })
    }

    @Test
    fun `trimming keeps recent history and drops the rest`() {
        val ledger = AjrLedger(
            listOf(
                credit("2024-01-01", 1, 1),
                credit("2026-11-01", 1, 2),
            ),
        )
        val trimmed = ledger.trimmed("2026-11-07", keepDays = 400)
        assertEquals(1, trimmed.credits.size)
        assertTrue(trimmed.credits.single().date == "2026-11-01")
    }

    @Test
    fun `an unparseable credit date does not crash the streak`() {
        val ledger = AjrLedger(listOf(credit("not-a-date", 1, 1)))
        assertEquals(0, ledger.streak("2026-11-07"))
    }

    // --- recall passes ---------------------------------------------------------

    @Test
    fun `a recall pass pays half rate and no memorisation credit`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-01", 112, 1),
                AyahCredit("2026-11-07", 112, 1, recalled = true),
                AyahCredit("2026-11-07", 112, 2, recalled = true),
            ),
        )
        // One ayah ever memorised, two recalled today.
        assertEquals(1, ledger.totalAyahs)
        assertEquals(10 + 2 * AJR_PER_RECALL, ledger.ajrPoints)
        assertEquals(2, ledger.ayatOn("2026-11-07"))
    }

    @Test
    fun `a recall-only day does not hold the streak open`() {
        val ledger = AjrLedger(
            listOf(
                credit("2026-11-05", 112, 1),
                AyahCredit("2026-11-07", 112, 1, recalled = true),
            ),
        )
        // Recited on the 5th, only warmed up on the 7th: the chain ended on the 6th.
        assertEquals(0, ledger.streak("2026-11-07"))
    }

    @Test
    fun `the same ayah recalled twice in a day is one recall`() {
        var ledger = AjrLedger(listOf(credit("2026-11-01", 112, 1)))
        ledger = ledger.credit(112, 1, "2026-11-07", recalled = true)
        ledger = ledger.credit(112, 1, "2026-11-07", recalled = true)
        assertEquals(1, ledger.recallCount)
        assertEquals(10 + AJR_PER_RECALL, ledger.ajrPoints)
    }

    @Test
    fun `a lesson and a recall of the same ayah on one day are two rows`() {
        var ledger = AjrLedger()
        ledger = ledger.credit(112, 1, "2026-11-07", recalled = true)
        ledger = ledger.credit(112, 1, "2026-11-07")
        // The lesson still pays the full rate and still counts for the chain,
        // even though the warm-up happened first.
        assertEquals(1, ledger.totalAyahs)
        assertEquals(10 + AJR_PER_RECALL, ledger.ajrPoints)
        assertEquals(1, ledger.streak("2026-11-07"))
    }

    // --- extras: salah, goals, lessons -----------------------------------------

    @Test
    fun `a prayed salah pays five once per day`() {
        var ledger = AjrLedger()
        ledger = ledger.creditSalah("2026-11-07", "FAJR")
        ledger = ledger.creditSalah("2026-11-07", "FAJR")
        assertEquals(AJR_PER_SALAH, ledger.ajrPoints)
        assertEquals(AJR_PER_SALAH, ledger.ajrOn("2026-11-07"))
        // Tomorrow is a new day and a new reward.
        ledger = ledger.creditSalah("2026-11-08", "FAJR")
        assertEquals(2 * AJR_PER_SALAH, ledger.ajrPoints)
    }

    @Test
    fun `a goal pays ten once, however many times completion is seen`() {
        var ledger = AjrLedger()
        ledger = ledger.creditGoal("2026-11-07", "goal-1")
        ledger = ledger.creditGoal("2026-11-07", "goal-1")
        ledger = ledger.creditGoal("2026-11-09", "goal-1")
        assertEquals(AJR_PER_GOAL, ledger.ajrPoints)
    }

    @Test
    fun `a clean lesson pays the base plus the perfect and consistency bonuses`() {
        val award = lessonAward(ayahs = 4, accuracyPercent = 100.0, streak = 3)
        assertEquals(40, award.base)
        assertEquals(0, award.accuracyAdjustment)
        assertEquals(PERFECT_LESSON_BONUS, award.perfectBonus)
        assertEquals(3, award.consistencyBonus)
        assertEquals(48, award.total)
        assertEquals(8, award.extraPoints)
    }

    @Test
    fun `a shaky lesson gives part of the base back`() {
        val award = lessonAward(ayahs = 10, accuracyPercent = 50.0, streak = 0)
        assertEquals(100, award.base)
        // 0.5 + 0.5 × 0.5 = 0.75 of the base.
        assertEquals(75, award.total)
        assertEquals(-25, award.accuracyAdjustment)
        assertEquals(-25, award.extraPoints)
    }

    @Test
    fun `consistency tops out at five days`() {
        val award = lessonAward(ayahs = 1, accuracyPercent = 100.0, streak = 40)
        assertEquals(MAX_CONSISTENCY_BONUS, award.consistencyBonus)
    }

    @Test
    fun `a recall lesson keeps the flat half rate and no bonuses`() {
        val award = lessonAward(ayahs = 4, accuracyPercent = 100.0, streak = 9, recalled = true)
        assertEquals(4 * AJR_PER_RECALL, award.base)
        assertEquals(0, award.extraPoints)
        assertEquals(4 * AJR_PER_RECALL, award.total)
    }

    @Test
    fun `a lesson adjustment is written once and counts on its day`() {
        val award = lessonAward(ayahs = 4, accuracyPercent = 100.0, streak = 2)
        var ledger = AjrLedger()
        ledger = ledger.creditLesson("2026-11-07", "lesson-1", award)
        ledger = ledger.creditLesson("2026-11-07", "lesson-1", award)
        assertEquals(7, ledger.extrasOn("2026-11-07"))
        assertEquals(7, ledger.ajrPoints)
        assertEquals(7, ledger.ajrOn("2026-11-07"))
    }

    @Test
    fun `trimming removes old extras with the old ayat`() {
        var ledger = AjrLedger()
        ledger = ledger.creditSalah("2024-01-01", "FAJR")
        ledger = ledger.creditSalah("2026-11-07", "FAJR")
        val trimmed = ledger.trimmed("2026-11-07", keepDays = 400)
        assertEquals(1, trimmed.extras.size)
        assertEquals(AJR_PER_SALAH, trimmed.ajrPoints)
    }
}
