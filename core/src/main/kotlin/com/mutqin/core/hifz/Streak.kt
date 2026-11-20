/**
 * The two numbers on the Home screen that are not a percentage: how many days in
 * a row the learner has practised, and how much of the Quran they have covered.
 *
 * Both are derived from the session log rather than stored, so they can never
 * disagree with it. They live here because they are rules: off-by-one on a streak
 * is the kind of bug that needs a test, not a screenshot.
 */
package com.mutqin.core.hifz

import java.time.LocalDate

/**
 * Consecutive days ending today (or yesterday) with at least one session.
 *
 * Yesterday counts as the anchor: a learner who practised yesterday but has not
 * yet practised today still has a live streak, and showing zero would punish
 * them for opening the app in the morning. Two or more missed days breaks it.
 */
fun currentStreak(sessions: List<HifzPracticeSession>, today: String): Int {
    val days = sessions.mapNotNull { parseDateKey(it.date) }.toSortedSet(reverseOrder())
    if (days.isEmpty()) return 0

    val start = parseDateKey(today) ?: return 0
    var anchor = start
    if (days.first() != anchor) {
        val yesterday = start.minusDays(1)
        if (days.first() != yesterday) return 0
        anchor = yesterday
    }

    var streak = 0
    while (days.contains(anchor)) {
        streak++
        anchor = anchor.minusDays(1)
    }
    return streak
}

/**
 * Distinct ayat the learner has recited at least once in a completed session.
 *
 * Counts *coverage*, not mastery: a verse practised once and never revised still
 * counts, because the alternative is a number that goes down and demoralises.
 * Ranges are inclusive on both ends — see [HifzRange].
 */
fun totalAyahsMemorised(sessions: List<HifzPracticeSession>): Int {
    val covered = HashSet<Long>()
    for (session in sessions) {
        if (session.toVerse < session.fromVerse) continue
        for (verse in session.fromVerse..session.toVerse) {
            // Verse indices are per-surah; pack them so two surahs cannot collide.
            covered.add(session.surahId.toLong() * 100_000L + verse)
        }
    }
    return covered.size
}

/** `yyyy-MM-dd` back to a date, tolerating the odd malformed key. */
internal fun parseDateKey(key: String): LocalDate? =
    runCatching { LocalDate.parse(key) }.getOrNull()

/**
 * Distinct ayat rehearsed per surah.
 *
 * Backs the Memorise dashboard's per-surah progress: "3 of 7" is coverage, not
 * mastery, for the same reason as [totalAyahsMemorised] — a number that can fall
 * is worse than one that only rises.
 */
fun memorisedAyahsBySurah(sessions: List<HifzPracticeSession>): Map<Int, Set<Int>> {
    val out = HashMap<Int, MutableSet<Int>>()
    for (session in sessions) {
        if (session.toVerse < session.fromVerse) continue
        val set = out.getOrPut(session.surahId) { HashSet() }
        for (verse in session.fromVerse..session.toVerse) set.add(verse)
    }
    return out
}
