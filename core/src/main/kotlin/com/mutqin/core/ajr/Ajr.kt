/**
 * Ajr: what the learner has earned, and how long they have kept at it.
 *
 * ## Why this lives in `core`
 *
 * The three numbers on the Home screen — Ajr, streak, this week's ayat — are not
 * decoration. They decide what the mascot says and whether a Halaqa leaderboard
 * row is honest, and a rule that wrong is worse than no rule at all. Keeping it
 * here means it is a pure function of a credit list, testable on the JVM without
 * an emulator, and identical on any platform that ports the app.
 *
 * ## What counts
 *
 * `10 Ajr per ayah`, credited **once per ayah ever**. Re-memorising Al-Fatiha
 * for the tenth time is a good habit, but it is not ten new ayat, and a score
 * that keeps climbing for the same work stops meaning anything. The streak is
 * different: it asks "did you sit today", so it counts the *days* on which at
 * least one new ayah was credited, and a repeat of an old ayah still keeps the
 * chain alive — which is exactly the behaviour a learner needs on a revision day.
 *
 * ## Recall passes
 *
 * A recall pass over ayat already held is marked `recalled`. It pays
 * [AJR_PER_RECALL] — half rate, once per ayah per day — and it does **not** keep
 * the streak alive. That is the one deliberate exception to "a repeat keeps the
 * chain": the warm-up before a lesson is not the lesson, and a learner who only
 * did the warm-up should not be told their chain is intact.
 *
 * ## Why the streak forgives today
 *
 * A streak that dies at 00:00 is a streak that punishes sleep. Until the day is
 * over there is still time to sit, so the count runs back from today when today
 * has credit and from yesterday when it does not. Only two empty days in a row
 * can end a chain.
 */
package com.mutqin.core.ajr

import java.time.LocalDate

/** Ajr awarded for one memorised ayah. */
const val AJR_PER_AYAH = 10

/**
 * Ajr for one recalled ayah.
 *
 * A recall pass runs over ayat the learner already holds, so it cannot pay the
 * memorisation rate without paying twice for the same work — the rule the whole
 * ledger exists to protect. It is still work: five ayat retrieved from memory
 * before a new lesson is the difference between memorising and remembering. Half
 * rate, once a day, is the honest middle.
 */
const val AJR_PER_RECALL = AJR_PER_AYAH / 2

/** Ajr for one obligatory prayer marked as prayed, once per day. */
const val AJR_PER_SALAH = 5

/** Ajr for finishing a user-created Quran goal, once per goal. */
const val AJR_PER_GOAL = 10

/** Flat bonus for a lesson recited with no mistakes. */
const val PERFECT_LESSON_BONUS = 5

/** Most a run of consecutive days can add to a single lesson. */
const val MAX_CONSISTENCY_BONUS = 5

/** Kinds of credit that are not tied to an ayah. */
enum class ExtraKind { SALAH, GOAL, LESSON }

/**
 * A credit that is not an ayah: a prayer, a finished goal, or the accuracy
 * adjustment on a lesson.
 *
 * [ref] is the prayer name, the goal id, or a stable lesson key. It is part of
 * the identity, so a recomposition or a retry cannot pay the same thing twice.
 * [points] may be negative for a lesson adjustment; the base ayah credit was
 * already paid when the learner passed each ayah, and the adjustment brings the
 * lesson total to the accuracy-scaled figure.
 */
data class ExtraCredit(
    val date: String,
    val kind: ExtraKind,
    val ref: String,
    val points: Int,
)

/**
 * What one finished lesson pays, split into the parts the UI can name.
 *
 * [base] is what the per-ayah credits already paid. [accuracyAdjustment] is
 * signed: a clean lesson tops the base up, a shaky one gives some back.
 * [extraPoints] is therefore the only part that still has to be written, which
 * is what stops a replay of the same lesson from paying the base twice.
 */
data class LessonAward(
    val ayahs: Int,
    val base: Int,
    val accuracyAdjustment: Int,
    val perfectBonus: Int,
    val consistencyBonus: Int,
) {
    /** What the lesson is worth in total. */
    val total: Int get() = base + accuracyAdjustment + perfectBonus + consistencyBonus

    /** The adjustment to persist; the base was paid ayah by ayah. */
    val extraPoints: Int get() = accuracyAdjustment + perfectBonus + consistencyBonus
}

/**
 * Score a finished lesson.
 *
 * The base rate stays [AJR_PER_AYAH] per ayah, but the lesson only pays the
 * full base when it was recited cleanly: `0.5 + 0.5 × accuracy` scales it, so a
 * lesson at 80% pays 90% of the base and one at 50% pays three quarters. On top
 * of that, a flawless run adds [PERFECT_LESSON_BONUS], and turning up on
 * consecutive days adds up to [MAX_CONSISTENCY_BONUS] — the two behaviours the
 * learner can actually control.
 *
 * Recall passes keep the flat [AJR_PER_RECALL] rate. They are retrieval
 * practice rather than new ground, and scaling them by accuracy would make an
 * honestly graded revision day worth less than a generous one.
 *
 * @param accuracyPercent 0..100, as the recogniser measures it.
 * @param streak the learner's current day streak.
 */
fun lessonAward(
    ayahs: Int,
    accuracyPercent: Double,
    streak: Int,
    recalled: Boolean = false,
): LessonAward {
    val count = ayahs.coerceAtLeast(0)
    val base = count * if (recalled) AJR_PER_RECALL else AJR_PER_AYAH
    if (recalled || count == 0) return LessonAward(count, base, 0, 0, 0)
    val accuracy = (if (accuracyPercent.isNaN()) 0.0 else accuracyPercent)
        .coerceIn(0.0, 100.0) / 100.0
    val scaled = kotlin.math.round(count * AJR_PER_AYAH * (0.5 + 0.5 * accuracy)).toInt()
    return LessonAward(
        ayahs = count,
        base = base,
        accuracyAdjustment = scaled - base,
        perfectBonus = if (accuracy >= 1.0) PERFECT_LESSON_BONUS else 0,
        consistencyBonus = streak.coerceIn(0, MAX_CONSISTENCY_BONUS),
    )
}

/**
 * One ayah credited to the learner.
 *
 * [date] is the device-local day, the same `yyyy-MM-dd` key the hifz log and the
 * prayer checklist use, so all three can be compared without conversion.
 *
 * [recalled] marks a warm-up pass over ayat already held rather than the reciting
 * of new material. It changes two rules and nothing else: the chain ignores it,
 * and it pays [AJR_PER_RECALL] instead of [AJR_PER_AYAH].
 */
data class AyahCredit(
    val date: String,
    val surahId: Int,
    val ayah: Int,
    val recalled: Boolean = false,
) {
    /** Identity of the ayah itself, independent of the day it was recited. */
    val ayahKey: String get() = "$surahId:$ayah"
}

/**
 * The learner's credits, queried rather than mutated.
 *
 * A list, not a map, because it is also the storage shape: one row per credit is
 * what a table (or a line in a preferences file) holds, and the grouping is
 * cheap at the scale of a lifetime of memorisation — a hafiz who completes the
 * whole Quran has 6,236 rows.
 */
data class AjrLedger(
    val credits: List<AyahCredit> = emptyList(),
    val extras: List<ExtraCredit> = emptyList(),
) {

    /** Distinct ayat ever memorised. This is what full Ajr pays for. */
    val totalAyahs: Int get() = credits.asSequence()
        .filter { !it.recalled }
        .map { it.ayahKey }
        .distinct()
        .count()

    /** Recall passes, one per ayah per day. */
    val recallCount: Int get() = credits.count { it.recalled }

    val ajrPoints: Int get() =
        totalAyahs * AJR_PER_AYAH + recallCount * AJR_PER_RECALL +
            extras.sumOf { it.points }

    /** Distinct ayat credited on [date], memorised or recalled. */
    fun ayatOn(date: String): Int =
        credits.asSequence().filter { it.date == date }.map { it.ayahKey }.distinct().count()

    /** Actual Ajr earned on [date], including recall, Salah and goal credits. */
    fun ajrOn(date: String): Int {
        val ayahPoints = credits.asSequence()
            .filter { it.date == date }
            .distinctBy { it.ayahKey to it.recalled }
            .sumOf { if (it.recalled) AJR_PER_RECALL else AJR_PER_AYAH }
        return ayahPoints + extrasOn(date)
    }

    /** Non-ayah credits on [date], including a negative lesson adjustment. */
    fun extrasOn(date: String): Int =
        extras.asSequence().filter { it.date == date }.sumOf { it.points }

    /**
     * Distinct ayat credited on each day in [from]..[to], inclusive.
     *
     * Distinct **within the day**: reciting Al-Ikhlas three times on Tuesday is
     * three ayat of work, not nine.
     */
    fun ayatBetween(from: String, to: String): Int =
        credits.asSequence()
            .filter { it.date in from..to }
            .groupBy { it.date }
            .values
            .sumOf { day -> day.asSequence().map { it.ayahKey }.distinct().count() }

    /**
     * Consecutive days ending today (or yesterday) on which at least one ayah was
     * **memorised**.
     *
     * Returns 0 when neither today nor yesterday has credit — the chain is
     * broken, and pretending otherwise would make the number a lie the learner
     * could check against their own memory.
     *
     * Recall passes are excluded on purpose. A warm-up over old ayat is not the
     * day's work, and letting it hold the chain open would mean a learner who
     * skipped the lesson could still show a streak. Their Ajr is already
     * acknowledged at [AJR_PER_RECALL]; the chain stays about new ground.
     */
    fun streak(today: String): Int {
        val todayDate = parseDay(today) ?: return 0
        val daysWithCredit = credits
            .filter { !it.recalled }
            .mapNotNull { parseDay(it.date) }
            .toHashSet()

        var cursor = todayDate
        if (cursor !in daysWithCredit) {
            // Today is not over yet. Yesterday keeps the chain alive.
            cursor = cursor.minusDays(1)
            if (cursor !in daysWithCredit) return 0
        }

        var count = 0
        while (cursor in daysWithCredit) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }

    /** Longest chain ever recorded, for a milestone worth mentioning. */
    fun bestStreak(): Int {
        val days = credits
            .filter { !it.recalled }
            .mapNotNull { parseDay(it.date) }
            .distinct()
            .sorted()
        if (days.isEmpty()) return 0
        var best = 1
        var run = 1
        for (i in 1 until days.size) {
            run = if (days[i] == days[i - 1].plusDays(1)) run + 1 else 1
            if (run > best) best = run
        }
        return best
    }

    /**
     * Add a credit, ignoring one that is already recorded for that day.
     *
     * The [recalled] flag is part of the identity: a warm-up pass and a lesson on
     * the same ayah are two different rows, because the day they belong to has to
     * be able to tell whether the learner actually memorised something.
     */
    fun credit(surahId: Int, ayah: Int, date: String, recalled: Boolean = false): AjrLedger {
        if (credits.any {
                it.date == date && it.surahId == surahId && it.ayah == ayah &&
                    it.recalled == recalled
            }
        ) {
            return this
        }
        return copy(credits = credits + AyahCredit(date, surahId, ayah, recalled))
    }

    /** Mark a prayer as prayed, paying [AJR_PER_SALAH] once per day. */
    fun creditSalah(date: String, prayer: String): AjrLedger =
        creditExtra(date, ExtraKind.SALAH, prayer, AJR_PER_SALAH)

    /** Pay the one-time reward for finishing a goal. */
    fun creditGoal(date: String, goalId: String): AjrLedger =
        creditExtra(date, ExtraKind.GOAL, goalId, AJR_PER_GOAL, onceEver = true)

    /**
     * Record a lesson's accuracy and consistency adjustment.
     *
     * The base was already paid ayah by ayah, so only [LessonAward.extraPoints]
     * is written. The key makes a replay idempotent: the same session cannot be
     * paid twice by a recomposition or a retry.
     */
    fun creditLesson(date: String, lessonKey: String, award: LessonAward): AjrLedger =
        creditExtra(date, ExtraKind.LESSON, lessonKey, award.extraPoints)

    private fun creditExtra(
        date: String,
        kind: ExtraKind,
        ref: String,
        points: Int,
        onceEver: Boolean = false,
    ): AjrLedger {
        if (points == 0) return this
        val alreadyPaid = extras.any {
            it.kind == kind && it.ref == ref && (onceEver || it.date == date)
        }
        if (alreadyPaid) return this
        return copy(extras = extras + ExtraCredit(date, kind, ref, points))
    }

    /**
     * Drop credits older than [keepDays] before [today].
     *
     * The streak and the lifetime total are the only things that need history,
     * and both survive trimming as long as the window is longer than any streak
     * worth honouring. Keeps an install used for years from growing a list
     * without limit.
     */
    fun trimmed(today: String, keepDays: Long = KEEP_DAYS): AjrLedger {
        val cutoff = parseDay(today)?.minusDays(keepDays) ?: return this
        fun keep(date: String): Boolean {
            val day = parseDay(date) ?: return true
            return !day.isBefore(cutoff)
        }
        val keptCredits = credits.filter { keep(it.date) }
        val keptExtras = extras.filter { keep(it.date) }
        return if (keptCredits.size == credits.size && keptExtras.size == extras.size) {
            this
        } else {
            copy(credits = keptCredits, extras = keptExtras)
        }
    }

    companion object {
        /** Just over a year: long enough that no honest streak is ever cut. */
        const val KEEP_DAYS: Long = 400L

        fun parseDay(key: String): LocalDate? = runCatching { LocalDate.parse(key) }.getOrNull()
    }
}

// --- the week -----------------------------------------------------------------

/**
 * Monday of [today]'s week, as a `yyyy-MM-dd` key.
 *
 * Monday, not Sunday, because the Halaqa sitting this leaderboard is for is a
 * weekday commitment, and because ISO weeks avoid the "which Sunday" confusion
 * a Sunday-start rule creates across time zones.
 */
fun weekStart(today: String): String {
    val date = AjrLedger.parseDay(today) ?: return today
    return date.minusDays((date.dayOfWeek.value - 1).toLong()).toString()
}

/** Sunday of [today]'s week. */
fun weekEnd(today: String): String {
    val start = AjrLedger.parseDay(weekStart(today)) ?: return today
    return start.plusDays(6).toString()
}

/** One row of the Halaqa weekly leaderboard. */
data class LeaderRow(
    val userId: String,
    val name: String,
    val ayat: Int,
) {
    val ajr: Int get() = ayat * AJR_PER_AYAH
}

/**
 * Rank a circle's week, highest first.
 *
 * Ties share a rank and are ordered by name so the list does not reshuffle
 * between two refreshes of the same data — a leaderboard that moves while you
 * look at it reads as a bug.
 */
fun rankWeek(rows: List<LeaderRow>): List<LeaderRow> =
    rows.sortedWith(compareByDescending<LeaderRow> { it.ayat }.thenBy { it.name.lowercase() })
