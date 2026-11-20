package com.mutqin.core.goal

import com.mutqin.core.salah.Prayer
import com.mutqin.core.salah.PrayerTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home's Daily Goals ordering.
 *
 * The order is the feature: the prayer whose window is open has to be the first
 * thing on the screen, a ticked prayer has to disappear, and a goal must not be
 * pushed below a prayer that cannot be prayed yet.
 */
class DailyGoalsTest {

    private val times = PrayerTimes(
        fajr = 4.0,
        sunrise = 6.0,
        dhuhr = 12.0,
        asr = 15.0,
        maghrib = 18.0,
        isha = 20.0,
    )

    private fun goal(
        id: String = "g1",
        start: String = "2026-11-07",
        schedule: GoalSchedule = GoalSchedule.ONE_OFF,
    ) = QuranGoal(
        id = id,
        type = GoalType.RECITE,
        range = GoalRange(GoalScope.SURAH, surahId = 112, from = 1, to = 4),
        startDate = start,
        schedule = schedule,
        createdAt = id,
    )

    private fun List<DailyGoalItem>.prayers(): List<Prayer> =
        filterIsInstance<DailyGoalItem.Salah>().map { it.prayer }

    @Test
    fun `the active prayer comes first, before goals and later prayers`() {
        val items = buildDailyGoals(
            goals = listOf(goal()),
            times = times,
            nowHour = 13.0,
            donePrayers = emptySet(),
            today = "2026-11-07",
        )
        val active = items.first() as DailyGoalItem.Salah
        assertEquals(Prayer.DHUHR, active.prayer)
        assertEquals(SalahState.ACTIVE, active.state)

        // The due goal sits directly after the active prayer.
        assertTrue(items[1] is DailyGoalItem.Goal)
        assertEquals(listOf(Prayer.FAJR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA), items.drop(2).prayers())
    }

    @Test
    fun `a ticked prayer disappears from the list`() {
        val items = buildDailyGoals(
            goals = emptyList(),
            times = times,
            nowHour = 13.0,
            donePrayers = setOf("DHUHR"),
            today = "2026-11-07",
        )
        assertTrue(items.none { it is DailyGoalItem.Salah && it.prayer == Prayer.DHUHR })
        // With no active prayer, the next unfinished one leads.
        assertEquals(Prayer.FAJR, (items.first() as DailyGoalItem.Salah).prayer)
    }

    @Test
    fun `an unticked prayer stays visible as missed`() {
        val items = buildDailyGoals(
            goals = emptyList(),
            times = times,
            nowHour = 13.0,
            donePrayers = emptySet(),
            today = "2026-11-07",
        )
        val fajr = items.filterIsInstance<DailyGoalItem.Salah>()
            .first { it.prayer == Prayer.FAJR }
        assertEquals(SalahState.MISSED, fajr.state)
    }

    @Test
    fun `before fajr nothing is active and the day is all upcoming`() {
        val items = buildDailyGoals(
            goals = emptyList(),
            times = times,
            nowHour = 2.0,
            donePrayers = emptySet(),
            today = "2026-11-07",
        )
        assertEquals(5, items.size)
        assertTrue(items.all { it is DailyGoalItem.Salah && it.state == SalahState.UPCOMING })
        assertEquals(Prayer.FAJR, (items.first() as DailyGoalItem.Salah).prayer)
    }

    @Test
    fun `all prayers done leaves only the goals`() {
        val items = buildDailyGoals(
            goals = listOf(goal()),
            times = times,
            nowHour = 21.0,
            donePrayers = setOf("FAJR", "DHUHR", "ASR", "MAGHRIB", "ISHA"),
            today = "2026-11-07",
        )
        assertEquals(1, items.size)
        assertTrue(items.single() is DailyGoalItem.Goal)
    }

    @Test
    fun `a goal that is not due today stays off Home`() {
        // Started a week before, weekly: due again only on the 14th.
        val weekly = goal(start = "2026-11-07", schedule = GoalSchedule.WEEKLY)
        val items = buildDailyGoals(
            goals = listOf(weekly),
            times = null,
            nowHour = 9.0,
            donePrayers = emptySet(),
            today = "2026-11-08",
        )
        assertTrue(items.isEmpty())
    }

    @Test
    fun `without a timetable the list is still the goals`() {
        val items = buildDailyGoals(
            goals = listOf(goal()),
            times = null,
            nowHour = 9.0,
            donePrayers = emptySet(),
            today = "2026-11-07",
        )
        assertEquals(1, items.size)
        assertEquals("g1", (items.single() as DailyGoalItem.Goal).goal.id)
    }
}
