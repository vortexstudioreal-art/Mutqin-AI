/**
 * Which ayat to go back over.
 *
 * Two surfaces need the same decision and must not disagree: *Keep it fresh* on
 * Home (a short pass over old memorisation) and the recall gate before a new
 * lesson. Both ask "what has this learner held longest, and can they still say
 * it?" — so the rule lives here, off-device, with the rest of the hifz logic.
 *
 * ## Why consecutive ayat
 *
 * Four ayat from four different surahs is a quiz, not a revision. The memory of
 * a passage is a memory of its order, and recalling ayat 3 then ayat 7 then ayat
 * 2 trains nothing that survives. So the pass prefers the longest unbroken run
 * of memorised ayat in one surah and takes its opening — the way a teacher says
 * "go back to the top of that one".
 */
package com.mutqin.core.hifz

import com.mutqin.core.ajr.AyahCredit
import com.mutqin.core.quran.Surah

/** A short pass over ayat already held, ready to display. */
data class RecallPass(
    val surahId: Int,
    val surahName: String,
    /** Real ayah numbers, ascending, at most [RECALL_LIMIT]. */
    val ayat: List<Int>,
) {
    val count: Int get() = ayat.size

    /** "Al-Ikhlas 1–5", or a single number when there is only one. */
    val rangeLabel: String get() = when (ayat.size) {
        0 -> surahName
        1 -> "$surahName ${ayat.first()}"
        else -> "$surahName ${ayat.first()}–${ayat.last()}"
    }
}

/** How many ayat a pass covers. Below four it is a token; above five it drags. */
const val RECALL_LIMIT = 5

/**
 * The ayat to revisit in [surah].
 *
 * Falls back to the opening of the surah when nothing in it has been credited —
 * a learner who opens *Keep it fresh* from a plan block that has not been
 * practised yet should still get a pass rather than an empty screen. The caller
 * can tell the difference because the fallback is the surah's first ayat.
 */
fun freshPass(
    credits: List<AyahCredit>,
    surah: Surah,
    limit: Int = RECALL_LIMIT,
): List<Int> {
    if (limit <= 0) return emptyList()
    val owned = credits.asSequence()
        .filter { it.surahId == surah.id }
        .map { it.ayah }
        .filter { surah.indexOfRealAyah(it) >= 0 }
        .toSortedSet()
        .toList()
    if (owned.isEmpty()) {
        return (1..minOf(limit, surah.ayahCount)).toList()
    }
    return longestRun(owned, limit)
}

/**
 * The ayat to recall before starting something new.
 *
 * [excludeSurah] is the surah about to be memorised: recalling the passage the
 * learner is about to learn would test the wrong thing. The pass comes from
 * whichever *other* surah has been held longest, because age is the best signal
 * this app has for what is closest to slipping.
 *
 * @return null when nothing has been memorised yet, which is the honest answer
 *   on a fresh install: there is no old ground to walk back over.
 */
fun recallGate(
    credits: List<AyahCredit>,
    surahs: List<Surah>,
    excludeSurah: Int?,
    limit: Int = RECALL_LIMIT,
): RecallPass? {
    if (limit <= 0) return null
    val candidates = credits.asSequence()
        .filter { !it.recalled }
        .filter { it.surahId != excludeSurah }
        .groupBy { it.surahId }
        .mapNotNull { (surahId, rows) ->
            val surah = surahs.firstOrNull { it.id == surahId } ?: return@mapNotNull null
            val owned = rows.asSequence()
                .map { it.ayah }
                .filter { surah.indexOfRealAyah(it) >= 0 }
                .toSortedSet()
                .toList()
            if (owned.isEmpty()) null else Triple(surah, owned, rows.minOf { it.date })
        }
        // Oldest first; surah order breaks a tie so the choice is stable.
        .sortedWith(compareBy({ it.third }, { it.first.id }))
        .toList()

    val pick = candidates.firstOrNull() ?: return null
    return RecallPass(
        surahId = pick.first.id,
        surahName = pick.first.name,
        ayat = longestRun(pick.second, limit),
    )
}

/**
 * The first [limit] ayah numbers of the longest consecutive run in [sorted].
 *
 * Ties go to the earlier run: ayat near the start of a surah are the ones a
 * learner is most likely to have memorised first, and revising them first keeps
 * the pass predictable from one sitting to the next.
 */
private fun longestRun(sorted: List<Int>, limit: Int): List<Int> {
    if (sorted.isEmpty()) return emptyList()
    var bestStart = 0
    var bestLength = 1
    var runStart = 0
    for (i in 1 until sorted.size) {
        if (sorted[i] == sorted[i - 1] + 1) {
            val length = i - runStart + 1
            if (length > bestLength) {
                bestLength = length
                bestStart = runStart
            }
        } else {
            runStart = i
        }
    }
    return sorted.subList(bestStart, minOf(bestStart + limit, bestStart + bestLength))
}
