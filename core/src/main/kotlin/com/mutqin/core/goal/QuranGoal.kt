/**
 * A Quran goal the learner creates for themselves.
 *
 * ## Why this is in `core`
 *
 * A goal is a rule, not a screen: which ayat a Juz page range actually covers,
 * whether a goal is due on a Wednesday, and whether the learner has finished it
 * are all decisions that must be identical on any platform. Keeping them here
 * also means the Home list and the Quran tab cannot disagree about what "today's
 * goal" means.
 *
 * The model deliberately stores **real ayah numbers**, not verse indices. The
 * Bismillah heading is not part of a surah's ayah count, and a goal that says
 * "Al-Mulk 1–30" must mean the thirty ayat a learner can point at in the mushaf.
 * [com.mutqin.core.quran.QuranPages] owns the translation from page/juz space to
 * that same pair of numbers.
 */
package com.mutqin.core.goal

import com.mutqin.core.quran.QuranPages
import com.mutqin.core.quran.bundledSurahs
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What the learner intends to do with the range. */
@Serializable
enum class GoalType(val label: String) {
    RECITE("Recite"),
    MEMORIZE("Memorize"),
    REVISE("Revise"),
}

/** How the range is addressed. */
@Serializable
enum class GoalScope(val label: String) {
    SURAH("Surah"),
    JUZ("Juz"),
}

/** Whether the goal appears every day, one day a week, or only until a date. */
@Serializable
enum class GoalSchedule(val label: String) {
    ONE_OFF("One-off"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
}

/** Unit for the optional daily pace. */
@Serializable
enum class PaceUnit(val label: String) {
    AYAH("ayat"),
    PAGE("pages"),
}

/**
 * The exact portion a goal covers.
 *
 * For [GoalScope.SURAH], [from] and [to] are real ayah numbers inside
 * [surahId]. For [GoalScope.JUZ], they are **global mushaf page numbers** inside
 * [juz] — the same numbers the reader's page footer shows. Storing global pages
 * rather than "page 3 of this juz" means the range can be laid out by the same
 * page index the mushaf already uses.
 */
@Serializable
data class GoalRange(
    val scope: GoalScope,
    val surahId: Int = 0,
    val juz: Int = 0,
    val from: Int = 1,
    val to: Int = 1,
) {
    /** Every real ayah in the range, in mushaf order. */
    fun ayat(): List<Pair<Int, Int>> {
        return when (scope) {
            GoalScope.SURAH -> {
                val surah = bundledSurahs.firstOrNull { it.id == surahId }
                    ?: return emptyList()
                val first = from.coerceIn(1, surah.ayahCount)
                val last = to.coerceIn(1, surah.ayahCount)
                if (last < first) emptyList() else (first..last).map { surahId to it }
            }

            GoalScope.JUZ -> {
                val pages = QuranPages.pagesOfJuz(juz)
                val first = from.coerceIn(pages.first, pages.last)
                val last = to.coerceIn(pages.first, pages.last)
                if (last < first) {
                    emptyList()
                } else {
                    // A juz rarely starts at the top of a page: page 582 opens
                    // with the end of Al-Mursalat before An-Naba. Filtering the
                    // juz's own ayat keeps a "Juz 30" goal at 564 ayat instead
                    // of silently including the tail of the previous juz.
                    val chosen = first..last
                    QuranPages.ayatInJuz(juz).filter { (surahId, ayah) ->
                        QuranPages.pageOf(surahId, ayah) in chosen
                    }
                }
            }
        }
    }

    /** A human label for cards and notifications. */
    fun label(): String = when (scope) {
        GoalScope.SURAH -> {
            val name = bundledSurahs.firstOrNull { it.id == surahId }?.name ?: "Surah"
            "$name $from–$to"
        }

        GoalScope.JUZ -> "Juz $juz · pages $from–$to"
    }

    /** Null when the range is valid; otherwise a sentence the UI can show. */
    fun validationError(): String? {
        return when (scope) {
            GoalScope.SURAH -> {
                val surah = bundledSurahs.firstOrNull { it.id == surahId }
                    ?: return "Choose a surah."
                when {
                    from < 1 || to > surah.ayahCount ->
                        "Ayat must be between 1 and ${surah.ayahCount}."
                    to < from -> "The end ayah must come after the start ayah."
                    else -> null
                }
            }

            GoalScope.JUZ -> {
                if (juz !in 1..QuranPages.juzCount) return "Choose a juz."
                val pages = QuranPages.pagesOfJuz(juz)
                when {
                    from !in pages || to !in pages ->
                        "Pages must be between ${pages.first} and ${pages.last} for Juz $juz."
                    to < from -> "The end page must come after the start page."
                    else -> null
                }
            }
        }
    }
}

/**
 * One persisted goal.
 *
 * [covered] is a set of `surahId:ayah` keys rather than a count. It survives a
 * change to the range (the intersection is re-computed), it lets a Juz goal span
 * surahs without a second table, and it makes completion a set comparison rather
 * than an arithmetic guess. A learner can cover the same ayah in two sessions
 * without paying twice.
 */
@Serializable
data class QuranGoal(
    val id: String,
    val type: GoalType,
    val range: GoalRange,
    /** Device-local day key, `yyyy-MM-dd`. */
    val startDate: String,
    /** Last intended day for a one-off; null means open-ended. */
    val targetDate: String? = null,
    val schedule: GoalSchedule = GoalSchedule.ONE_OFF,
    val reminderEnabled: Boolean = false,
    /** Minutes after local midnight, 0..1439. */
    val reminderMinute: Int = 0,
    /** Optional pace hint; 0 means "no pace set". */
    val dailyPace: Int = 0,
    val paceUnit: PaceUnit = PaceUnit.AYAH,
    /** Preferred reciter id, applied when the goal opens the reader. */
    val reciterId: String? = null,
    val covered: Set<String> = emptySet(),
    /** ISO instant; only used to keep the Home list stable. */
    val createdAt: String = "",
    val completedAt: String? = null,
) {
    /** The ayat this goal covers, as `surahId to ayah` pairs. */
    fun ayat(): List<Pair<Int, Int>> = range.ayat()

    /** How much of the range is covered. */
    fun progress(): GoalProgress {
        val all = ayat()
        if (all.isEmpty()) return GoalProgress(0, 0)
        val done = all.count { (surah, ayah) -> key(surah, ayah) in covered }
        return GoalProgress(done, all.size)
    }

    val isComplete: Boolean get() = completedAt != null || progress().isComplete

    /** True from the start date until completion, including off-schedule days. */
    fun isActiveOn(date: String): Boolean {
        if (completedAt != null) return false
        val start = parse(date = startDate) ?: return false
        val day = parse(date = date) ?: return false
        return !day.isBefore(start)
    }

    /** True when the goal should appear on Home on [date]. */
    fun isDueOn(date: String): Boolean {
        if (!isActiveOn(date)) return false
        val start = parse(startDate) ?: return false
        val day = parse(date) ?: return false
        return when (schedule) {
            GoalSchedule.ONE_OFF, GoalSchedule.DAILY -> true
            GoalSchedule.WEEKLY -> ChronoUnit.DAYS.between(start, day) % 7L == 0L
        }
    }

    /** A one-off whose target date has passed without completion. */
    fun isOverdueOn(date: String): Boolean {
        if (schedule != GoalSchedule.ONE_OFF) return false
        val target = targetDate?.let(::parse) ?: return false
        val day = parse(date) ?: return false
        return !isComplete && day.isAfter(target)
    }

    /**
     * Add the ayat just recited.
     *
     * Only ayat inside the goal's own range are stored, so a session that ran
     * past the end of a short goal cannot quietly inflate its progress. The
     * completion date is stamped here, once, so a second session on the same
     * goal cannot pay the completion reward twice.
     */
    fun withCovered(surahId: Int, fromAyah: Int, toAyah: Int, today: String): QuranGoal {
        if (completedAt != null || toAyah < fromAyah) return this
        val allowed = ayat().asSequence().map { (s, a) -> key(s, a) }.toHashSet()
        val added = (fromAyah..toAyah)
            .map { key(surahId, it) }
            .filter { it in allowed }
        if (added.isEmpty()) return this
        val next = copy(covered = covered + added)
        return if (next.progress().isComplete) next.copy(completedAt = today) else next
    }

    /** Status text for a goal card. */
    fun statusLabel(today: String): String = when {
        isComplete -> "Completed"
        isOverdueOn(today) -> "Overdue"
        schedule == GoalSchedule.WEEKLY -> "Weekly"
        schedule == GoalSchedule.DAILY -> "Daily"
        targetDate != null -> "By $targetDate"
        else -> "Active"
    }

    /** "5 ayat/day", or null when no pace was chosen. */
    fun paceLabel(): String? {
        if (dailyPace <= 0) return null
        return "$dailyPace ${paceUnit.label}/day"
    }

    private fun key(surahId: Int, ayah: Int): String = "$surahId:$ayah"

    private fun parse(date: String): LocalDate? =
        runCatching { LocalDate.parse(date) }.getOrNull()
}

/** Covered / total, with the fraction the progress bars need. */
data class GoalProgress(val covered: Int, val total: Int) {
    val fraction: Float
        get() = if (total <= 0) 0f else (covered.toFloat() / total).coerceIn(0f, 1f)

    val isComplete: Boolean get() = total > 0 && covered >= total
}

/** Goals that have started and are not finished, newest last. */
fun activeGoals(goals: List<QuranGoal>, today: String): List<QuranGoal> =
    goals.filter { it.isActiveOn(today) }
        .sortedWith(compareBy({ it.createdAt }, { it.id }))

/** Goals that belong on Home today. */
fun dueGoals(goals: List<QuranGoal>, today: String): List<QuranGoal> =
    goals.filter { it.isDueOn(today) }
        .sortedWith(compareBy({ it.createdAt }, { it.id }))

/**
 * Record a recitation against every active goal it touches.
 *
 * Returns the updated list and the goals that became complete on this call, so
 * the caller can pay the completion reward exactly once. Progress is recorded
 * on off-schedule days too: a learner who revises on a rest day has still done
 * the work, and throwing it away because the calendar says Wednesday would be
 * dishonest.
 */
fun recordGoalProgress(
    goals: List<QuranGoal>,
    surahId: Int,
    fromAyah: Int,
    toAyah: Int,
    today: String,
): Pair<List<QuranGoal>, List<QuranGoal>> {
    if (toAyah < fromAyah) return goals to emptyList()
    val completed = mutableListOf<QuranGoal>()
    val updated = goals.map { goal ->
        if (!goal.isActiveOn(today)) return@map goal
        val next = goal.withCovered(surahId, fromAyah, toAyah, today)
        if (next !== goal && next.completedAt != null && goal.completedAt == null) {
            completed += next
        }
        next
    }
    return updated to completed
}

// --- storage and reminders ----------------------------------------------------

private val goalsJson = Json {
    // A goal written by a newer build must not take the whole list down with it.
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** The persisted shape of the goal list, owned here rather than by the adapter. */
fun encodeGoals(goals: List<QuranGoal>): String = goalsJson.encodeToString(goals)

/** Read the goal list; an unreadable blob is empty rather than fatal. */
fun decodeGoals(raw: String?): List<QuranGoal> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching { goalsJson.decodeFromString<List<QuranGoal>>(raw) }
        .getOrDefault(emptyList())
}

/**
 * The next day on which [goal] should remind the learner, or null when it never
 * will again.
 *
 * Only the date is decided here; the time of day is the goal's
 * [QuranGoal.reminderMinute] and the platform's alarm scheduler. Keeping the
 * recurrence arithmetic in `core` means the reminder cannot disagree with the
 * Home list about whether a weekly goal is due.
 */
fun nextDueDate(goal: QuranGoal, from: String): String? {
    if (goal.completedAt != null) return null
    val day = runCatching { LocalDate.parse(from) }.getOrNull() ?: return null
    val start = runCatching { LocalDate.parse(goal.startDate) }.getOrNull() ?: return null
    val base = if (day.isBefore(start)) start else day
    val due = when (goal.schedule) {
        GoalSchedule.ONE_OFF, GoalSchedule.DAILY -> base
        GoalSchedule.WEEKLY -> {
            val elapsed = ChronoUnit.DAYS.between(start, base)
            val remainder = elapsed % 7L
            if (remainder == 0L) base else base.plusDays(7L - remainder)
        }
    }
    val target = goal.targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    if (goal.schedule == GoalSchedule.ONE_OFF && target != null && due.isAfter(target)) {
        return null
    }
    return due.toString()
}
