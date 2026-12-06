package com.mutqin.core.learning

/**
 * When a memorised passage should come back.
 *
 * The only piece of the engine that is allowed to be swapped. Everything else
 * decides *what to do in this attempt*; this decides *when the next attempt
 * happens*, and it is the piece most likely to be replaced — an SM-2 style
 * scheduler, a teacher's own cadence, or a halaqa's fixed weekly sitting all
 * satisfy this interface without the engine changing.
 *
 * Days are epoch days (see [dayOf]), not calendar strings: the caller has already
 * decided what "today" means in the learner's own timezone.
 */
interface SpacedReview {

    /**
     * The epoch day the passage is next due.
     *
     * @param completedDay the day the pass happened.
     * @param reviews how many successful reviews the passage has had, at least 1.
     */
    fun nextDueDay(completedDay: Long, reviews: Int, config: AdaptiveConfig): Long

    /** Whether a passage due on [dueDay] should be shown on [today]. */
    fun isDue(dueDay: Long?, today: Long): Boolean
}

/**
 * Expanding intervals: 1, 3, 7, 14, 30, then every 60 days.
 *
 * The same ladder the Hifz plan uses for Manzil ([AdaptiveConfig.reviewGapsDays]
 * defaults to it), read from the config rather than repeated here so the two
 * schedules cannot diverge. Expanding rather than fixed because reviews should be
 * spaced, and the gap should grow as retention lengthens.
 */
object ExpandingReview : SpacedReview {

    override fun nextDueDay(completedDay: Long, reviews: Int, config: AdaptiveConfig): Long {
        val gaps = config.reviewGapsDays
        if (gaps.isEmpty()) return completedDay + 1
        // reviews = 1 (the first completion) takes the first gap; later reviews go
        // further out and then stay at the longest interval.
        val index = (reviews.coerceAtLeast(1) - 1).coerceAtMost(gaps.lastIndex)
        return completedDay + gaps[index]
    }

    /** Never reviewed means due now; otherwise due on or after the day itself. */
    override fun isDue(dueDay: Long?, today: Long): Boolean = dueDay == null || today >= dueDay
}
