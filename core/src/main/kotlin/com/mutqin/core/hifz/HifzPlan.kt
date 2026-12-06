/**
 * Platform-independent Hifz daily-plan rules and storage contract.
 *
 * Ported 1:1 from the web app's `src/lib/hifz-plan.ts`.
 *
 * This file is deliberately free of Android, Java I/O, and UI references so the
 * same rules drive the native app, the web app, and any future platform.
 * Persistence adapters (DataStore on Android, localStorage on web) live
 * outside this module and only store/retrieve the serialized [HifzPlanState].
 */
package com.mutqin.core.hifz

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException

/**
 * One of the three classical Hifz revision blocks.
 *
 * Serialized by [wireId] (`sabaq` / `sabqi` / `manzil`), NOT by Kotlin enum
 * name (`SABAQ`), because the persisted `Mutqin.hifz.daily-plan.v1` contract
 * uses lowercase and must stay readable by the web app.
 */
@Serializable(with = HifzBlockIdSerializer::class)
enum class HifzBlockId {
    /** New memorization. */
    SABAQ,

    /** Recent revision. */
    SABQI,

    /** Long-term revision, on a weekly cadence. */
    MANZIL,
    ;

    /** Stable lowercase wire id, matching the persisted `Mutqin.hifz.daily-plan.v1` contract. */
    val wireId: String
        get() = name.lowercase()
}

/** Maps [HifzBlockId] to and from its lowercase wire id. */
object HifzBlockIdSerializer : kotlinx.serialization.KSerializer<HifzBlockId> {
    override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
        "Mutqin.hifz.BlockId",
        kotlinx.serialization.descriptors.PrimitiveKind.STRING,
    )

    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: HifzBlockId) =
        encoder.encodeString(value.wireId)

    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): HifzBlockId {
        val raw = decoder.decodeString()
        return HIFZ_BLOCK_IDS.firstOrNull { it.wireId == raw }
            ?: throw kotlinx.serialization.SerializationException("Unknown Hifz block id '$raw'")
    }
}

/**
 * An inclusive ayah range within a single surah.
 *
 * IMPORTANT (data contract): [fromVerse] and [toVerse] are indices into
 * [com.mutqin.core.quran.Surah.verses], **not** real ayah numbers. The web app
 * stores the Bismillah at `verses[0]`, so real ayah N is always
 * `verses[N]` — see `Surah.realAyahOf`. Do not "fix" this by subtracting one.
 */
@Serializable
data class HifzRange(
    val surahId: Int,
    val fromVerse: Int,
    val toVerse: Int,
)

/**
 * One completed practice run.
 *
 * @param date device-LOCAL calendar day in `YYYY-MM-DD` form, see [localDateKey].
 * @param completedAt ISO-8601 instant of when the run finished.
 * @param accuracy 0..100, inclusive.
 * @param durationSeconds how long the lesson took, or `0` for sessions written
 *   before timing existed. Used to calibrate the daily ayah estimate.
 */
@Serializable
data class HifzPracticeSession(
    val blockId: HifzBlockId,
    val surahId: Int,
    val fromVerse: Int,
    val toVerse: Int,
    val date: String,
    val completedAt: String,
    val accuracy: Double,
    val totalWords: Int,
    val durationSeconds: Int = 0,
) {
    val range: HifzRange
        get() = HifzRange(surahId, fromVerse, toVerse)
}

/** The full persisted plan. Bump [version] and migrate if this shape changes. */
@Serializable
data class HifzPlanState(
    val version: Int = HIFZ_PLAN_VERSION,
    val ranges: Map<HifzBlockId, HifzRange>,
    val sessions: List<HifzPracticeSession> = emptyList(),
)

/**
 * Minimal surah shape the plan rules need in order to validate ranges.
 *
 * @param firstAyahIndex the first index a plan may point at. 0 for Al-Fatiha,
 *   whose Bismillah is ayah 1, and 1 for the surahs that open with a Bismillah
 *   heading — memorising a heading is not memorising an ayah.
 */
data class SurahRangeInfo(
    val id: Int,
    val verses: List<VerseNumber>,
    val firstAyahIndex: Int = 0,
)

@Serializable
data class VerseNumber(val number: Int)

const val HIFZ_PLAN_VERSION = 1
const val HIFZ_PLAN_STORAGE_KEY = "Mutqin.hifz.daily-plan.v1"
const val MANZIL_INTERVAL_DAYS = 7

/**
 * How long to wait before the next long-term review, by consecutive successes.
 *
 * The fixed seven-day manzil was the weakest part of the schedule. Learning
 * science is clear on the direction — reviews should be spaced, and the gap
 * should grow as retention lengthens — even though no study fixes the exact
 * numbers for Qur'an. Cepeda et al. (2006) found that longer retention horizons
 * want longer gaps; Latimier et al. (2020) found a large advantage for spaced
 * over massed retrieval (g = 0.74) but no reliable advantage for "expanding"
 * over equal spacing, so this is a defensible ladder rather than a proven
 * optimum.
 *
 * One day is short on purpose: it is the first review after a passage is
 * credited, and the evidence says the earliest review matters most. Each
 * subsequent pass roughly doubles the gap, and a failed pass resets it.
 */
val MANZIL_REVIEW_GAPS_DAYS: List<Int> = listOf(1, 3, 7, 14, 30, 60)

/** A review counts as a success at or above this accuracy. */
const val REVIEW_PASS_MARK: Double = 80.0

/**
 * The gap before the next long-term review.
 *
 * @param consecutivePasses passing reviews in a row, most recent last; 0 or a
 *   failed last attempt means the passage is due again tomorrow.
 */
fun reviewGapDays(consecutivePasses: Int): Int =
    MANZIL_REVIEW_GAPS_DAYS[
        (consecutivePasses - 1).coerceIn(0, MANZIL_REVIEW_GAPS_DAYS.lastIndex)
    ]

val HIFZ_BLOCK_IDS: List<HifzBlockId> = listOf(
    HifzBlockId.SABAQ,
    HifzBlockId.SABQI,
    HifzBlockId.MANZIL,
)

data class HifzBlockInfo(val title: String, val subtitle: String)

val HIFZ_BLOCK_INFO: Map<HifzBlockId, HifzBlockInfo> = mapOf(
    HifzBlockId.SABAQ to HifzBlockInfo("Sabaq", "New memorization"),
    HifzBlockId.SABQI to HifzBlockInfo("Sabqi", "Recent revision"),
    HifzBlockId.MANZIL to HifzBlockInfo("Manzil", "Long-term revision"),
)

/**
 * Device-local calendar day as `YYYY-MM-DD`.
 *
 * Deliberately NOT UTC. A learner in Karachi at 00:30 on the 8th has done
 * today's practice on the 8th, not the 7th.
 */
fun localDateKey(date: java.util.Date = java.util.Date()): String {
    val localDate = Instant.ofEpochMilli(date.time).atZone(ZoneId.systemDefault()).toLocalDate()
    return formatDateKey(localDate)
}

/** [localDateKey] overload for callers that already hold a [LocalDate]. */
fun localDateKey(date: LocalDate): String = formatDateKey(date)

private fun formatDateKey(date: LocalDate): String = buildString {
    append(date.year.toString().padStart(4, '0'))
    append('-')
    append(date.monthValue.toString().padStart(2, '0'))
    append('-')
    append(date.dayOfMonth.toString().padStart(2, '0'))
}

private fun makeDefaultRange(surah: SurahRangeInfo, offset: Int): HifzRange {
    val firstMemorizationVerse = if (surah.verses.size > 1) 2 else 1
    val lastVerse = surah.verses.lastOrNull()?.number ?: firstMemorizationVerse
    return HifzRange(
        surahId = surah.id,
        fromVerse = firstMemorizationVerse,
        toVerse = minOf(lastVerse, firstMemorizationVerse + offset),
    )
}

/**
 * Build a starter plan across the first three available surahs.
 *
 * @throws IllegalArgumentException when fewer than three surahs are available,
 *   matching the web app's `throw new Error("A Hifz plan needs at least three available surahs.")`.
 */
fun createDefaultHifzPlan(surahs: List<SurahRangeInfo>): HifzPlanState {
    val first = surahs.getOrNull(0)
    val second = surahs.getOrNull(1)
    val third = surahs.getOrNull(2)
    require(first != null && second != null && third != null) {
        "A Hifz plan needs at least three available surahs."
    }
    return HifzPlanState(
        version = HIFZ_PLAN_VERSION,
        ranges = mapOf(
            HifzBlockId.SABAQ to makeDefaultRange(first, 1),
            HifzBlockId.SABQI to makeDefaultRange(second, 1),
            HifzBlockId.MANZIL to makeDefaultRange(third, 2),
        ),
        sessions = emptyList(),
    )
}

private fun isValidRange(range: HifzRange?, surahs: List<SurahRangeInfo>): Boolean {
    if (range == null) return false
    val verses = surahs.firstOrNull { it.id == range.surahId }?.verses
    val first = verses?.firstOrNull()?.number ?: return false
    val last = verses.last().number
    return range.fromVerse >= first && range.toVerse <= last && range.fromVerse <= range.toVerse
}

private val DATE_KEY_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

/** True when [value] parses as an ISO-8601 instant. Mirrors `Number.isFinite(Date.parse(v))`. */
private fun isParseableIsoInstant(value: String): Boolean =
    try {
        Instant.parse(value)
        true
    } catch (_: DateTimeParseException) {
        false
    }

private fun isValidSession(session: HifzPracticeSession?, surahs: List<SurahRangeInfo>): Boolean {
    if (session == null) return false
    if (HIFZ_BLOCK_IDS.none { it == session.blockId }) return false
    if (!isValidRange(session.range, surahs)) return false
    if (!DATE_KEY_REGEX.matches(session.date)) return false
    if (!isParseableIsoInstant(session.completedAt)) return false
    if (session.accuracy.isNaN() || session.accuracy.isInfinite()) return false
    if (session.accuracy < 0.0 || session.accuracy > 100.0) return false
    return session.totalWords >= 0
}

private val hifzPlanJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Parse persisted plan JSON, falling back to [createDefaultHifzPlan] on ANY
 * malformation rather than throwing.
 *
 * Note the asymmetry, preserved from the web app: a bad *range* discards the
 * whole plan, but a bad *session* is merely dropped from the list. Losing one
 * practice record is recoverable; silently reshuffling a learner's three
 * revision blocks is not.
 */
fun parseHifzPlan(raw: String?, surahs: List<SurahRangeInfo>): HifzPlanState {
    val defaults = createDefaultHifzPlan(surahs)
    if (raw.isNullOrBlank()) return defaults
    return try {
        val decoded = hifzPlanJson.decodeFromString<PersistedPlan>(raw)
        if (decoded.version != HIFZ_PLAN_VERSION) return defaults
        val ranges = LinkedHashMap<HifzBlockId, HifzRange>(HIFZ_BLOCK_IDS.size)
        for (blockId in HIFZ_BLOCK_IDS) {
            val range = decoded.ranges[blockId] ?: return defaults
            if (!isValidRange(range, surahs)) return defaults
            ranges[blockId] = range
        }
        return defaults.copy(
            ranges = ranges,
            sessions = decoded.sessions.filter { isValidSession(it, surahs) },
        )
    } catch (_: Exception) {
        defaults
    }
}

/** Serialized shape. Kept separate so a malformed `blockId` can't poison deserialization. */
@Serializable
private data class PersistedPlan(
    val version: Int,
    val ranges: Map<HifzBlockId, HifzRange> = emptyMap(),
    val sessions: List<HifzPracticeSession> = emptyList(),
)

/** Serialize for persistence. Storage adapters own the actual write. */
fun HifzPlanState.toJson(): String = hifzPlanJson.encodeToString(PersistedPlan.serializer(), PersistedPlan(version, ranges, sessions))

fun recordHifzSession(state: HifzPlanState, session: HifzPracticeSession): HifzPlanState =
    state.copy(sessions = state.sessions + session)

/**
 * Replace one block's range — what a learner does when the starter plan is not
 * their plan.
 *
 * The seeded Sabaq/Sabqi/Manzil ranges are a starting point, not a decision the
 * learner made. Without this the three blocks were fixed for the life of the
 * install: the hub named "Al-Ikhlas 2–3" to someone memorising Al-Mulk.
 *
 * @param fromVerse/toVerse verse **indices**, the same contract as [HifzRange].
 * @return the updated plan, or null when the range does not exist in [surahs]
 *   (unknown surah, past the last ayah, or starting on a Bismillah heading).
 *   Nothing is written when the answer is null.
 */
fun setHifzBlockRange(
    state: HifzPlanState,
    blockId: HifzBlockId,
    surahId: Int,
    fromVerse: Int,
    toVerse: Int,
    surahs: List<SurahRangeInfo>,
): HifzPlanState? {
    val info = surahs.firstOrNull { it.id == surahId } ?: return null
    if (fromVerse < info.firstAyahIndex) return null
    if (toVerse > info.verses.lastIndex) return null
    if (fromVerse > toVerse) return null
    val range = HifzRange(surahId, fromVerse, toVerse)
    if (!isValidRange(range, surahs)) return null
    return state.copy(ranges = state.ranges + (blockId to range))
}

fun isBlockCompleteToday(
    sessions: List<HifzPracticeSession>,
    blockId: HifzBlockId,
    today: String,
): Boolean = sessions.any { it.blockId == blockId && it.date == today }

/**
 * Whole days between two `YYYY-MM-DD` keys, floored at 0.
 *
 * Ordinal math uses UTC purely as a timezone-free day counter. That is safe
 * *only* because both inputs are already local calendar days (see
 * [localDateKey]); feeding it a UTC-derived key reintroduces the off-by-one
 * this function exists to avoid.
 */
private fun dateOrdinal(dateKey: String): Long? =
    try {
        val date = LocalDate.parse(dateKey, java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
        date.toEpochDay()
    } catch (_: DateTimeParseException) {
        null
    }

fun daysSinceDate(dateKey: String?, today: String): Int? {
    if (dateKey.isNullOrEmpty()) return null
    val then = dateOrdinal(dateKey) ?: return null
    val now = dateOrdinal(today) ?: return null
    return maxOf(0L, now - then).toInt()
}

/**
 * Sabaq and Sabqi are due every day until practised; Manzil comes round
 * every [MANZIL_INTERVAL_DAYS] days.
 */
fun isBlockDue(
    sessions: List<HifzPracticeSession>,
    blockId: HifzBlockId,
    today: String,
): Boolean {
    if (isBlockCompleteToday(sessions, blockId, today)) return false
    if (blockId != HifzBlockId.MANZIL) return true

    val manzil = sessions
        .filter { it.blockId == blockId }
        .sortedBy { it.date }
    val latest = manzil.lastOrNull()?.date ?: return true
    val daysSince = daysSinceDate(latest, today) ?: return true

    // Consecutive passes at the end of the history decide the gap. A weak
    // attempt breaks the run, so a fading passage comes back tomorrow instead
    // of waiting out a gap it no longer deserves.
    var streak = 0
    for (session in manzil.asReversed()) {
        if (session.accuracy < REVIEW_PASS_MARK) break
        streak++
    }
    return daysSince >= reviewGapDays(streak)
}

data class HifzRetentionSummary(
    val practicedDays: Int,
    val recentSessions: Int,
    val accuracy: Int?,
    val dueBlocks: Int,
)

/** Rolling seven-day window ending on (and including) [today]. */
fun summarizeHifzRetention(
    sessions: List<HifzPracticeSession>,
    today: String,
): HifzRetentionSummary {
    val recent = sessions.filter { session ->
        val age = daysSinceDate(session.date, today)
        age != null && age >= 0 && age < 7
    }
    val practicedDays = recent.map { it.date }.toSet().size
    val accuracy = if (recent.isEmpty()) {
        null
    } else {
        // Math.round semantics: ties away from zero. Accuracy is always non-negative.
        kotlin.math.round(recent.sumOf { it.accuracy } / recent.size).toInt()
    }
    val dueBlocks = HIFZ_BLOCK_IDS.count { isBlockDue(sessions, it, today) }
    return HifzRetentionSummary(
        practicedDays = practicedDays,
        recentSessions = recent.size,
        accuracy = accuracy,
        dueBlocks = dueBlocks,
    )
}