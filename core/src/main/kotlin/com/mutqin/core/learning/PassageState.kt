package com.mutqin.core.learning

import com.mutqin.core.hifz.FocusStage

/**
 * Everything the engine knows about one passage.
 *
 * A passage is a contiguous run of verse **indices** (the same indexing the
 * persisted plan uses — see `HifzRange`), moving through the memorisation ladder
 * one ayah at a time. The state is immutable: the engine returns a new copy for
 * every event, so a caller can keep the old one, diff it, or persist it without
 * defensive copying.
 *
 * [stage] is `FocusStage` rather than a parallel enum because the ladder is a
 * promise to the learner, not an implementation detail: Listen → Echo → Fill →
 * Recall is the same ladder the Focus lesson runs, and there must be one truth
 * about what comes after Listen. What the adaptive engine adds is *when* to
 * repeat, repair or stop — which is exactly what [weakness] and the review
 * fields hold.
 */
data class PassageState(
    /** Stable identity of this passage, e.g. `"112:1-4"`. */
    val passageId: String,
    val surahId: Int,
    /** Verse indices, ascending, as stored by the plan. */
    val verses: List<Int>,
    /** Index into [verses] of the ayah being worked on. */
    val cursor: Int = 0,
    val stage: FocusStage = FocusStage.LISTEN,
    /** Zero-based Fill round; ignored outside [FocusStage.FILL]. */
    val fillStep: Int = 0,
    /** The last graded score, if anything has been graded yet. */
    val accuracy: Double? = null,
    /** Graded attempts below the pass mark on the current ayah. */
    val failedAttempts: Int = 0,
    /**
     * Per-ayah weakness, keyed by verse index.
     *
     * Not a grade: nothing here is ever shown to the learner. It is the engine's
     * memory of which ayat need pulling back, and it decays as they are passed
     * cleanly, so a passage that has been repaired stops being interrupted.
     */
    val weakness: Map<Int, Double> = emptyMap(),
    /** Successful reviews since the passage was first completed. */
    val reviews: Int = 0,
    /** Epoch day the next review is due, once [completed]. */
    val reviewDueDay: Long? = null,
    /** When the current sitting began, or null when no sitting is open. */
    val sessionStartedAt: Long? = null,
    /** Ayat credited in the current sitting. */
    val ayahsInSession: Int = 0,
    /** Instant of the last event applied, for ordering and diagnostics. */
    val lastEventAt: Long? = null,
    /** True once every ayah in [verses] has been credited at least once. */
    val completed: Boolean = false,
) {
    init {
        require(passageId.isNotBlank()) { "A passage needs an id." }
        require(verses.isNotEmpty()) { "A passage needs at least one ayah." }
        require(verses.all { it >= 0 }) { "Verse indices cannot be negative." }
        require(verses == verses.sorted()) { "A passage's ayat must be in order." }
        require(verses.distinct().size == verses.size) { "A passage cannot repeat an ayah." }
        require(cursor in verses.indices) { "The cursor must point at an ayah in the passage." }
        require(fillStep >= 0) { "Fill rounds cannot be negative." }
        require(ayahsInSession >= 0) { "The session count cannot be negative." }
    }

    /** The ayah the learner is on now. */
    val currentAyah: Int get() = verses[cursor]

    /** The ayah after [currentAyah], or null at the end of the passage. */
    val nextAyah: Int? get() = verses.getOrNull(cursor + 1)

    /** How many ayat have been credited: the whole passage once [completed]. */
    val credits: Int get() = if (completed) verses.size else cursor

    /** Share of the passage credited, 0..1. */
    val progress: Float get() = credits.toFloat() / verses.size

    /** True when every ayah has been credited and nothing is left to learn. */
    val isLearned: Boolean get() = completed

    /** Weakness of [ayah], or 0 when it has never been marked. */
    fun weaknessOf(ayah: Int): Double = weakness[ayah] ?: 0.0

    /**
     * Whether a completed passage is due for review on [today].
     *
     * Delegates to [SpacedReview] so the schedule can be swapped in one place;
     * a passage that has never been reviewed is due immediately, which is what
     * makes "completed yesterday" come back the next day rather than vanish.
     */
    fun isDue(
        today: Long,
        review: SpacedReview = ExpandingReview,
    ): Boolean = completed && review.isDue(reviewDueDay, today)
}
