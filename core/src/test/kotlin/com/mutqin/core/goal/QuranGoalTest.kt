package com.mutqin.core.goal

import com.mutqin.core.quran.QuranPages
import com.mutqin.core.quran.bundledSurahs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The goal rules a learner can actually feel: what a range means, when a goal
 * is due, and when it is finished. The arithmetic is pinned here because Home
 * and the Quran tab both read it, and a disagreement between them would show up
 * as a goal that is "done" in one place and "overdue" in the other.
 */
class QuranGoalTest {

    private val ikhlas = bundledSurahs.first { it.id == 112 }

    private fun goal(
        range: GoalRange = GoalRange(GoalScope.SURAH, surahId = 112, from = 1, to = 4),
        start: String = "2026-11-07",
        target: String? = null,
        schedule: GoalSchedule = GoalSchedule.ONE_OFF,
        covered: Set<String> = emptySet(),
        completedAt: String? = null,
    ) = QuranGoal(
        id = "goal-1",
        type = GoalType.MEMORIZE,
        range = range,
        startDate = start,
        targetDate = target,
        schedule = schedule,
        covered = covered,
        completedAt = completedAt,
    )

    // --- ranges ---------------------------------------------------------------

    @Test
    fun `a surah range lists real ayah numbers`() {
        val ayat = GoalRange(GoalScope.SURAH, surahId = 112, from = 2, to = 3).ayat()
        assertEquals(listOf(112 to 2, 112 to 3), ayat)
    }

    @Test
    fun `a surah range is validated against the surah's own ayah count`() {
        assertEquals(
            "Ayat must be between 1 and ${ikhlas.ayahCount}.",
            GoalRange(GoalScope.SURAH, surahId = 112, from = 1, to = 99).validationError(),
        )
        assertEquals(
            "The end ayah must come after the start ayah.",
            GoalRange(GoalScope.SURAH, surahId = 112, from = 3, to = 1).validationError(),
        )
        assertNull(GoalRange(GoalScope.SURAH, surahId = 112, from = 1, to = 4).validationError())
    }

    @Test
    fun `juz ranges use global mushaf pages`() {
        val pages = QuranPages.pagesOfJuz(30)
        assertEquals(582, pages.first)
        assertEquals(605, pages.last)

        val whole = GoalRange(GoalScope.JUZ, juz = 30, from = pages.first, to = pages.last)
        assertEquals(564, whole.ayat().size)
        assertNull(whole.validationError())
    }

    @Test
    fun `a juz page outside the juz is rejected`() {
        val pages = QuranPages.pagesOfJuz(30)
        val bad = GoalRange(GoalScope.JUZ, juz = 30, from = pages.first - 1, to = pages.last)
        assertEquals(
            "Pages must be between ${pages.first} and ${pages.last} for Juz 30.",
            bad.validationError(),
        )
    }

    @Test
    fun `an unknown surah is rejected rather than silently defaulting`() {
        assertEquals(
            "Choose a surah.",
            GoalRange(GoalScope.SURAH, surahId = 999, from = 1, to = 1).validationError(),
        )
    }

    // --- scheduling -----------------------------------------------------------

    @Test
    fun `a one-off goal is due from its start date`() {
        val g = goal(start = "2026-11-07")
        assertTrue(g.isDueOn("2026-11-07"))
        assertTrue(g.isDueOn("2026-11-10"))
        assertFalse(g.isDueOn("2026-11-06"))
    }

    @Test
    fun `a weekly goal is due every seven days and still records off-day work`() {
        val g = goal(schedule = GoalSchedule.WEEKLY, start = "2026-11-07")
        assertTrue(g.isDueOn("2026-11-07"))
        assertFalse(g.isDueOn("2026-11-08"))
        assertTrue(g.isDueOn("2026-11-14"))
        // Off-schedule days are not "due", but the goal is still open.
        assertTrue(g.isActiveOn("2026-11-08"))
    }

    @Test
    fun `a completed goal is neither due nor active`() {
        val g = goal(completedAt = "2026-11-08")
        assertFalse(g.isDueOn("2026-11-09"))
        assertFalse(g.isActiveOn("2026-11-09"))
    }

    @Test
    fun `a one-off past its target date is overdue until it is finished`() {
        val g = goal(target = "2026-11-05")
        assertTrue(g.isOverdueOn("2026-11-07"))
        assertFalse(g.copy(completedAt = "2026-11-06").isOverdueOn("2026-11-07"))
    }

    @Test
    fun `a recurring goal is never overdue`() {
        val g = goal(target = "2026-11-05", schedule = GoalSchedule.DAILY)
        assertFalse(g.isOverdueOn("2026-11-07"))
    }

    // --- progress -------------------------------------------------------------

    @Test
    fun `progress counts only ayat inside the range`() {
        val g = goal(covered = setOf("112:1", "112:2", "113:1"))
        val progress = g.progress()
        assertEquals(2, progress.covered)
        assertEquals(4, progress.total)
        assertEquals(0.5f, progress.fraction)
        assertFalse(progress.isComplete)
    }

    @Test
    fun `covering the last ayah completes the goal once`() {
        var g = goal(covered = setOf("112:1", "112:2"))
        g = g.withCovered(112, 3, 4, "2026-11-09")
        assertTrue(g.isComplete)
        assertEquals("2026-11-09", g.completedAt)

        // A later session cannot re-complete or move the completion date.
        val again = g.withCovered(112, 1, 4, "2026-11-10")
        assertEquals("2026-11-09", again.completedAt)
        assertEquals(g.covered, again.covered)
    }

    @Test
    fun `a session that runs past the range does not inflate progress`() {
        val g = goal()
            .withCovered(112, 3, 10, "2026-11-07")
        assertEquals(setOf("112:3", "112:4"), g.covered)
        // Ayat 5–10 are outside the range, so they cannot finish it.
        assertFalse(g.isComplete)
    }

    @Test
    fun `recording progress reports the goal as newly complete only once`() {
        val g = goal()
        val (updated, completed) = recordGoalProgress(
            goals = listOf(g),
            surahId = 112,
            fromAyah = 1,
            toAyah = 4,
            today = "2026-11-07",
        )
        assertEquals(1, completed.size)
        assertEquals("goal-1", completed.single().id)

        val (again, none) = recordGoalProgress(
            goals = updated,
            surahId = 112,
            fromAyah = 1,
            toAyah = 4,
            today = "2026-11-07",
        )
        assertTrue(none.isEmpty())
        assertEquals(updated, again)
    }

    @Test
    fun `a goal that has not started ignores progress`() {
        val g = goal(start = "2026-11-10")
        val (updated, completed) = recordGoalProgress(
            goals = listOf(g),
            surahId = 112,
            fromAyah = 1,
            toAyah = 4,
            today = "2026-11-07",
        )
        assertTrue(completed.isEmpty())
        assertTrue(updated.single().covered.isEmpty())
    }

    @Test
    fun `a surah goal ignores ayat from another surah`() {
        val g = goal()
        val (updated, completed) = recordGoalProgress(
            goals = listOf(g),
            surahId = 113,
            fromAyah = 1,
            toAyah = 5,
            today = "2026-11-07",
        )
        assertTrue(completed.isEmpty())
        assertTrue(updated.single().covered.isEmpty())
    }

    @Test
    fun `active and due lists agree on the day a goal starts`() {
        val started = goal(start = "2026-11-07")
        val future = goal(start = "2026-11-09").copy(id = "goal-2")
        val finished = goal(completedAt = "2026-11-06").copy(id = "goal-3")
        val all = listOf(started, future, finished)

        assertEquals(listOf("goal-1"), activeGoals(all, "2026-11-07").map { it.id })
        assertEquals(listOf("goal-1"), dueGoals(all, "2026-11-07").map { it.id })
    }

    @Test
    fun `the status label names the schedule and the overdue case`() {
        assertEquals("Active", goal().statusLabel("2026-11-07"))
        assertEquals("Daily", goal(schedule = GoalSchedule.DAILY).statusLabel("2026-11-07"))
        assertEquals("Weekly", goal(schedule = GoalSchedule.WEEKLY).statusLabel("2026-11-07"))
        assertEquals("By 2026-11-05", goal(target = "2026-11-05").statusLabel("2026-11-05"))
        assertEquals("Overdue", goal(target = "2026-11-05").statusLabel("2026-11-07"))
        assertEquals("Completed", goal(completedAt = "2026-11-06").statusLabel("2026-11-07"))
    }
}
