/**
 * The Home screen's Daily Goals list: user goals and today's Salah, in one order.
 *
 * The rules are small but easy to get subtly wrong, so they live here rather
 * than in a Composable:
 *
 *  - user goals are first by default;
 *  - the Salah whose window is open jumps to the very top;
 *  - a ticked Salah disappears, and an unticked one stays as **Missed** until
 *    midnight so it can still be logged late;
 *  - a goal that is not scheduled for today stays in the Quran tab but not on
 *    Home.
 *
 * The list is rebuilt from values on every call, which is what makes the
 * midnight and window boundaries fall out without a background job.
 */
package com.mutqin.core.goal

import com.mutqin.core.salah.OBLIGATORY_PRAYERS
import com.mutqin.core.salah.Prayer
import com.mutqin.core.salah.PrayerTimes
import com.mutqin.core.salah.hasBegun
import com.mutqin.core.salah.prayerWindow
import com.mutqin.core.salah.windowFor

/** Where a Salah is in its day. Completed rows are removed, so there is no DONE. */
enum class SalahState(val label: String) {
    ACTIVE("Now"),
    UPCOMING("Upcoming"),
    MISSED("Missed"),
}

/** One row of the Home list. */
sealed interface DailyGoalItem {
    data class Salah(
        val prayer: Prayer,
        val start: Double,
        val end: Double,
        val state: SalahState,
    ) : DailyGoalItem

    data class Goal(
        val goal: QuranGoal,
        val progress: GoalProgress,
    ) : DailyGoalItem
}

/**
 * Build today's list.
 *
 * @param donePrayers prayer names (`FAJR`, `DHUHR`, …) already ticked today.
 * @param times today's timetable, or null before a location is set.
 */
fun buildDailyGoals(
    goals: List<QuranGoal>,
    times: PrayerTimes?,
    nowHour: Double,
    donePrayers: Set<String>,
    today: String,
): List<DailyGoalItem> {
    val goalItems = dueGoals(goals, today).map { DailyGoalItem.Goal(it, it.progress()) }

    val salahItems = if (times == null) {
        emptyList()
    } else {
        OBLIGATORY_PRAYERS.mapNotNull { prayer ->
            if (prayer.name in donePrayers) return@mapNotNull null
            val window = times.windowFor(prayer) ?: return@mapNotNull null
            val active = times.prayerWindow(nowHour)?.prayer == prayer &&
                times.hasBegun(prayer, nowHour)
            val state = when {
                active -> SalahState.ACTIVE
                !times.hasBegun(prayer, nowHour) -> SalahState.UPCOMING
                else -> SalahState.MISSED
            }
            DailyGoalItem.Salah(prayer, window.start, window.end, state)
        }
    }

    val active = salahItems.firstOrNull { it.state == SalahState.ACTIVE }
    val rest = salahItems.filter { it.state != SalahState.ACTIVE }
        .sortedBy { it.start }

    return buildList {
        active?.let { add(it) }
        addAll(goalItems)
        addAll(rest)
    }
}
