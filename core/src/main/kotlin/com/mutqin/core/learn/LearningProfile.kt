/**
 * How the learner wants to memorise.
 *
 * These three answers are asked once at onboarding and then drive everything:
 * which surah the plan starts from, how many ayat count as a day's work, and
 * which of the two memorisation flows is shown. They are a persisted contract,
 * so they live in `core` rather than in shared preferences directly.
 */
package com.mutqin.core.learn

/** Which end of the mushaf the learner wants to start from. */
enum class LearningGoal(
    val label: String,
    val detail: String,
) {
    SHORT_SURAHS(
        label = "Short surahs first",
        detail = "Start at Juz 30 — An-Nas back to An-Naba.",
    ),
    FULL_QURAN(
        label = "Full Quran from Al-Baqarah",
        detail = "Begin at the start of Juz 1 and work forward.",
    ),
    ;

    /** Surah the plan should open on, as an id. */
    val startingSurahId: Int
        get() = when (this) {
            SHORT_SURAHS -> 114
            FULL_QURAN -> 2
        }
}

/** How much time a learner is committing per day. */
enum class SessionPace(
    val minutes: Int,
    val label: String,
    val detail: String,
) {
    FIVE(5, "5 minutes", "1 ayah a day"),
    FIFTEEN(15, "15 minutes", "3 ayat a day"),
    THIRTY(30, "30 minutes", "Half a page a day"),
    ;

    companion object {
        /** Recommended default, and what onboarding preselects. */
        val RECOMMENDED = FIFTEEN

        /**
         * Map a stored bucket name to minutes.
         *
         * Only used to migrate preferences written before the daily time became
         * a free number. Kept beside the enum so old `learn.pace` values keep
         * meaning something without the new model having to know about buckets.
         */
        fun minutesForName(name: String?): Int? =
            entries.firstOrNull { it.name == name }?.minutes
    }
}

/** Defaults for the daily-time model. */
const val DEFAULT_DAILY_MINUTES = 15
const val MIN_DAILY_MINUTES = 5
const val MAX_DAILY_MINUTES = 480

/**
 * How long one new ayah honestly takes, including listening and repeats.
 *
 * Three minutes is the starting assumption, not a rule: the value is replaced by
 * a measured average as soon as the learner has finished a few ayat, which is
 * what keeps "≈ N ayat today" true rather than merely optimistic.
 */
const val DEFAULT_MINUTES_PER_AYAH = 3.0
const val MIN_MINUTES_PER_AYAH = 1.0
const val MAX_MINUTES_PER_AYAH = 20.0

/** Durations offered in onboarding and settings, in minutes. */
val DAILY_MINUTE_PRESETS: List<Int> = listOf(10, 15, 20, 30, 45, 60, 90, 120, 180)

/**
 * The two memorisation flows.
 *
 * They are genuinely different pedagogies, not two skins on one screen:
 * [DEEP_FOCUS] moves one ayah at a time through listen → repeat → hide, while
 * [FULL_FLOW] lets the learner roam a whole mushaf page and only be tested once
 * they say they are ready.
 */
enum class LearningStyle(
    val label: String,
    val shortLabel: String,
    val detail: String,
) {
    DEEP_FOCUS(
        label = "Deep Focus",
        shortLabel = "DF",
        detail = "One ayah at a time. Listen, repeat, then recite with words hidden.",
    ),
    FULL_FLOW(
        label = "Full Flow",
        shortLabel = "FF",
        detail = "The whole mushaf page. Read and listen freely, test when ready.",
    ),
}

/**
 * Which teacher the learner wants guiding them.
 *
 * The guide is a voice and a manner of address, not a separate curriculum. It
 * is part of the profile because every correction is spoken in that voice and
 * every screen that says "the Ustadh is listening" has to agree with it.
 *
 * This build uses the phone's own text-to-speech voice. Recorded Ustadh and
 * Ustadha voice packs are a later download; the choice is stored now so those
 * packs can slot in without asking the learner again.
 */
enum class StudyGuide(
    val label: String,
    val shortLabel: String,
    val detail: String,
) {
    USTADH(
        label = "Ustadh",
        shortLabel = "him",
        detail = "A male teacher's voice guides your corrections.",
    ),
    USTADHA(
        label = "Ustadha",
        shortLabel = "her",
        detail = "A female teacher's voice guides your corrections.",
    ),
}

/** Everything onboarding collects, in one persistable shape. */
data class LearningProfile(
    val goal: LearningGoal = LearningGoal.SHORT_SURAHS,
    /**
     * Minutes the learner is willing to give each day.
     *
     * A number rather than a bucket: "17 minutes" is a real answer, and the
     * estimate below is only useful if it can be computed from what the learner
     * actually has.
     */
    val dailyMinutes: Int = DEFAULT_DAILY_MINUTES,
    /**
     * Measured minutes per new ayah.
     *
     * Starts at [DEFAULT_MINUTES_PER_AYAH] and is replaced from real completed
     * lessons ([learnedMinutesPerAyah]), so the daily estimate calibrates to this
     * learner's pace instead of an average stranger's.
     */
    val minutesPerAyah: Double = DEFAULT_MINUTES_PER_AYAH,
    val style: LearningStyle = LearningStyle.DEEP_FOCUS,
    val guide: StudyGuide = StudyGuide.USTADH,
) {
    val dailyAyahTarget: Int get() = estimateAyahs(dailyMinutes, minutesPerAyah)
}

/**
 * How many new ayat fit in [dailyMinutes] at [minutesPerAyah].
 *
 * Clamped to at least one: a timetable that says "0 ayat today" is a refusal,
 * not a plan. The upper bound only guards against nonsense input (a ten-hour
 * commitment at one minute an ayah); the real Quran has 6,236 ayat, and no
 * daily sitting is going to cover a meaningful share of them.
 */
fun estimateAyahs(dailyMinutes: Int, minutesPerAyah: Double): Int {
    val perAyah = minutesPerAyah.coerceIn(MIN_MINUTES_PER_AYAH, MAX_MINUTES_PER_AYAH)
    return (dailyMinutes.coerceIn(1, MAX_DAILY_MINUTES) / perAyah).toInt().coerceIn(1, 50)
}

/** `90` -> `"1 h 30 min"`, `45` -> `"45 min"`, `120` -> `"2 h"`. */
fun formatDailyMinutes(total: Int): String {
    val minutes = total.coerceAtLeast(0)
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> "$rest min"
        rest == 0 -> "$hours h"
        else -> "$hours h $rest min"
    }
}

/**
 * Deep Focus reveals an ayah in three passes before asking for a full recital.
 *
 * The fractions are the share of words that remain **visible**; the last pass
 * hides everything.
 */
val HIDE_TEST_STAGES: List<Float> = listOf(0.7f, 0.4f, 0f)

/** Score at or above which a hidden-words recital counts as passed. */
const val HIDE_TEST_PASS_MARK: Double = 0.8
