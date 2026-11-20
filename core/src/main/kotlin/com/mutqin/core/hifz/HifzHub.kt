/**
 * What to work on today — the hub shown before entering a surah.
 *
 * Lives in `core` rather than the UI because it is a rule, not a view: which
 * Sabaq/Sabqi/Manzil block is due, what range it covers, and what it means in
 * words are all decisions, and all of them are testable off-device.
 */
package com.mutqin.core.hifz

import com.mutqin.core.quran.Surah

/**
 * One block, resolved into something a learner can act on.
 *
 * @param rangeLabel "Al-Ikhlas 1–4", or null when the block has no range yet.
 */
data class HifzBlockSummary(
    val blockId: HifzBlockId,
    val title: String,
    val subtitle: String,
    val surahName: String?,
    val rangeLabel: String?,
    val surahId: Int?,
    val doneToday: Boolean,
    val due: Boolean,
) {
    val isComplete: Boolean get() = doneToday
}

/** Human-readable location of a range, e.g. "Al-Ikhlas 1–4". */
internal fun rangeLabel(surahs: List<Surah>, range: HifzRange?): Pair<String?, Int?> {
    if (range == null) return null to null
    val surah = surahs.firstOrNull { it.id == range.surahId } ?: return null to range.surahId
    // Indices, not ayah numbers — but they coincide here because the Bismillah
    // occupies slot 0, so real ayah N is index N. See Surah.realAyahOf.
    val from = surah.realAyahOf(range.fromVerse)
    val to = surah.realAyahOf(range.toVerse)
    val label = if (from == to) "${surah.name} $from" else "${surah.name} $from–$to"
    return label to surah.id
}

/**
 * Resolve every block into today's state.
 *
 * @param surahs the surahs the plan may reference, for resolving names.
 * @param today device-LOCAL day key, see [localDateKey].
 */
fun summarizeHifzToday(
    state: HifzPlanState,
    surahs: List<Surah>,
    today: String,
): List<HifzBlockSummary> = HIFZ_BLOCK_IDS.map { blockId ->
    val info = HIFZ_BLOCK_INFO.getValue(blockId)
    val range = state.ranges[blockId]
    val (label, surahId) = rangeLabel(surahs, range)
    val done = isBlockCompleteToday(state.sessions, blockId, today)
    HifzBlockSummary(
        blockId = blockId,
        title = info.title,
        subtitle = label ?: info.subtitle,
        surahName = label?.substringBefore(' '),
        rangeLabel = label,
        surahId = surahId,
        doneToday = done,
        due = isBlockDue(state.sessions, blockId, today),
    )
}