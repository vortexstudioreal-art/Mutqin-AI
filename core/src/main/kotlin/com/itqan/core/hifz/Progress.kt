/**
 * Today's progress, derived from the session log.
 *
 * The Deep Focus flow has to answer three questions on every recomposition —
 * which ayah is next, whether it may be unlocked, and whether the daily target is
 * already met — and all three are rules, not views. Keeping them here means the
 * same answers are available to the Full Flow screen, the Home dashboard and a
 * test, without any of them re-implementing the arithmetic.
 */
package com.itqan.core.hifz

/**
 * Verse **indices** of [surahId] practised in a completed session on [today].
 *
 * Indices, not ayah numbers: the persisted contract stores indices (see
 * [HifzRange]). The Deep Focus card compares against `verseIdx` directly, so
 * converting here would introduce the exact off-by-one the Bismillah slot causes.
 */
fun versesCompletedOn(
    sessions: List<HifzPracticeSession>,
    surahId: Int,
    today: String,
): Set<Int> = sessions
    .asSequence()
    .filter { it.surahId == surahId && it.date == today && it.toVerse >= it.fromVerse }
    .flatMap { (it.fromVerse..it.toVerse).asSequence() }
    .toSet()

/**
 * Distinct ayat (any surah) completed on [today].
 *
 * The daily target is a count of ayat, not of sessions: a learner who repeats the
 * same ayah five times has done one ayah of new memorisation, and counting it as
 * five would let them unlock the whole surah in an afternoon.
 */
fun ayahsCompletedOn(sessions: List<HifzPracticeSession>, today: String): Int = sessions
    .asSequence()
    .filter { it.date == today && it.toVerse >= it.fromVerse }
    .flatMap { session -> (session.fromVerse..session.toVerse).asSequence().map { session.surahId to it } }
    .distinct()
    .count()

/** True once today's new-memorisation allowance is spent. */
fun dailyTargetReached(
    sessions: List<HifzPracticeSession>,
    today: String,
    target: Int,
): Boolean = target <= 0 || ayahsCompletedOn(sessions, today) >= target

/**
 * The first ayah index in [surahId] that has not been completed today.
 *
 * Falls back to the first real ayah when everything visible is done, which is what
 * "daily target met, come back tomorrow" renders rather than an empty card.
 */
fun nextUnfinishedVerse(
    surah: com.itqan.core.quran.Surah,
    sessions: List<HifzPracticeSession>,
    today: String,
): Int {
    val done = versesCompletedOn(sessions, surah.id, today)
    return surah.verses.indices.firstOrNull { it >= surah.firstAyahIndex && it !in done }
        ?: surah.firstAyahIndex
}

/**
 * The first ayah of [surahId] this learner has never passed.
 *
 * "Passed" means any completed session, not just today's: tapping a surah in the
 * Memorize dashboard should resume where the memorisation actually stopped, not
 * restart from the first ayah because the learner came back after a week.
 *
 * When every ayah has been passed the first real ayah is returned, which is the
 * sensible place for a revision run.
 */
fun firstUnpassedVerse(
    surah: com.itqan.core.quran.Surah,
    sessions: List<HifzPracticeSession>,
): Int {
    val passed = sessions
        .asSequence()
        .filter { it.surahId == surah.id && it.toVerse >= it.fromVerse }
        .flatMap { (it.fromVerse..it.toVerse).asSequence() }
        .toSet()
    return surah.verses.indices
        .firstOrNull { it >= surah.firstAyahIndex && it !in passed }
        ?: surah.firstAyahIndex
}
