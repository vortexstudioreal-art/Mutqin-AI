/**
 * Turning real lesson timings into a better daily estimate.
 *
 * Onboarding has to guess how long an ayah takes. Guessing is fine once; it is
 * not fine forever. Every completed lesson already records how many ayahs it
 * covered and when it finished, so once a few are logged the app can measure the
 * learner's own pace and stop relying on the default.
 *
 * The measurement is deliberately conservative: it only uses lessons that
 * actually recorded a duration (older sessions have `0`), and it needs at least
 * a few ayat of evidence before it will override the default. One rushed ayah is
 * not a pace.
 */
package com.mutqin.core.learn

import com.mutqin.core.hifz.HifzPracticeSession

/** Ayat of recorded evidence required before the measured pace is trusted. */
const val PACE_EVIDENCE_AYAHS = 3

/**
 * Minutes per ayah measured from completed lessons, or `null` if there is not
 * enough evidence yet.
 *
 * Repeated practice of the same ayah is still evidence: it is time the learner
 * spends on one ayah, which is exactly the quantity the estimate needs.
 */
fun learnedMinutesPerAyah(sessions: List<HifzPracticeSession>): Double? {
    val usable = sessions.filter { it.durationSeconds > 0 && it.toVerse >= it.fromVerse }
    if (usable.isEmpty()) return null

    val ayat = usable.sumOf { (it.toVerse - it.fromVerse + 1).coerceAtLeast(1) }
    if (ayat < PACE_EVIDENCE_AYAHS) return null

    val minutes = usable.sumOf { it.durationSeconds } / 60.0
    if (minutes <= 0.0) return null

    return (minutes / ayat).coerceIn(MIN_MINUTES_PER_AYAH, MAX_MINUTES_PER_AYAH)
}

/** The pace to plan with: measured when possible, otherwise the profile's own. */
fun LearningProfile.effectiveMinutesPerAyah(sessions: List<HifzPracticeSession>): Double =
    learnedMinutesPerAyah(sessions) ?: minutesPerAyah

/** The daily ayah estimate, calibrated against [sessions]. */
fun LearningProfile.dailyAyahEstimate(sessions: List<HifzPracticeSession>): Int =
    estimateAyahs(dailyMinutes, effectiveMinutesPerAyah(sessions))
