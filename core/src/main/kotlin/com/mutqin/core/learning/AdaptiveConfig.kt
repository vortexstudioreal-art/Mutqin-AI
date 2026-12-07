package com.mutqin.core.learning

import com.mutqin.core.hifz.MANZIL_REVIEW_GAPS_DAYS

/**
 * Every number the adaptive engine acts on, in one place.
 *
 * The engine is deliberately arithmetic-only: it decides *what to do next* from
 * the passage's state, never from a hard-coded `0.8` buried in a branch. That
 * makes the policy inspectable, tunable without touching decision logic, and —
 * the reason this is a class with defaults rather than a set of constants —
 * testable: a test can shrink the session limit or the pass mark and reach the
 * branch it wants, instead of constructing a passage long enough to get there.
 *
 * Defaults are defensible, not proven. The pass mark matches the memorisation
 * ladder's existing 80%; the review ladder is the Manzil ladder already in use,
 * reused rather than re-derived so a passage reviewed from the Hifz tab and from
 * the adaptive engine cannot fall out of step.
 */
data class AdaptiveConfig(
    /** Accuracy at or above which an attempt counts as a pass. */
    val passMark: Double = 0.80,

    /** Accuracy at or above which a due review keeps the passage's spacing. */
    val reviewPassMark: Double = 0.80,

    /** Weakness added for a word error. */
    val weaknessPerError: Double = 0.6,

    /**
     * Weakness added for a tajweed error.
     *
     * Lower than a word error on purpose: a wrong word is a hole in the text, a
     * clipped ghunnah is a blemish on it, and the repair they need differs.
     */
    val weaknessPerTajweedError: Double = 0.4,

    /** Weakness added for a stall long enough to count as hesitation. */
    val weaknessPerHesitation: Double = 0.4,

    /** Weakness added for a graded attempt below [passMark]. */
    val weaknessPerFailedAttempt: Double = 1.0,

    /** Weakness removed from an ayah each time it is passed cleanly. */
    val weaknessDecayPerPass: Double = 0.5,

    /**
     * Weakness at which an ayah is pulled back for repair.
     *
     * Between one and two failed attempts: a single miss is normal and should not
     * derail a new ayah, but a second is a pattern worth interrupting.
     */
    val repairThreshold: Double = 1.5,

    /**
     * Failed attempts on the same ayah before the lesson stops re-testing it.
     *
     * Distinct from [repairThreshold]: that is weakness accumulated across a
     * passage, this is a single round that keeps failing. Two identical attempts
     * are the point where teaching stops happening, so the lesson sends the
     * learner back to hear and echo the ayah instead of a third test.
     */
    val repairAfterFailedAttempts: Int = 2,

    /**
     * Weakness at which a single word is hot in the word-level heatmap.
     *
     * Lower than [repairThreshold] on purpose: a word is a much smaller unit
     * than an ayah, so it takes less evidence to say which word is the trouble.
     */
    val wordRepairThreshold: Double = 1.0,

    /**
     * Share of a word error's weight that also lands on the whole ayah.
     *
     * Under 1 so the ayah is pulled back for repair only when the errors add up
     * to a real pattern, while the word itself is marked immediately.
     */
    val wordErrorAyahShare: Double = 0.5,

    /**
     * Successful reviews at which a completed passage counts as mastered.
     *
     * The first review is the completion itself, so three means two deliberate
     * recalls after it — enough to see the spacing take hold.
     */
    val masteredReviews: Int = 3,

    /** Successful reviews at which a passage is held long-term. */
    val longTermReviews: Int = 5,

    /** Graded attempts inside [fatigueWindowMillis] before a sitting looks tiring. */
    val fatigueAttempts: Int = 8,

    /** Misses inside the window that mean the learner is losing the thread. */
    val fatigueMisses: Int = 3,

    /** Share of recent attempts that may miss before the sitting is called fatigued. */
    val fatigueMissRate: Double = 0.4,

    /** How far back fatigue looks, in milliseconds. */
    val fatigueWindowMillis: Long = 15 * 60 * 1000L,

    /** A pause at least this long during a recital counts as hesitation. */
    val hesitationMillis: Long = 1_500L,

    /**
     * Share of words hidden in each Fill round, in order.
     *
     * Also defines how many rounds there are: the ladder moves to Recall after
     * the last entry, so adding a round is a data change, not a code change.
     */
    val fillShares: List<Float> = listOf(0.3f, 0.6f),

    /** Credit at most this many ayat before the engine calls the sitting done. */
    val ayahsPerSession: Int = 5,

    /** Days until the next review, by review count. See [ExpandingReview]. */
    val reviewGapsDays: List<Int> = MANZIL_REVIEW_GAPS_DAYS,
) {
    init {
        require(passMark in 0.0..1.0) { "passMark must be between 0 and 1." }
        require(reviewPassMark in 0.0..1.0) { "reviewPassMark must be between 0 and 1." }
        require(weaknessPerError >= 0.0) { "weaknessPerError cannot be negative." }
        require(weaknessPerTajweedError >= 0.0) { "weaknessPerTajweedError cannot be negative." }
        require(weaknessPerHesitation >= 0.0) { "weaknessPerHesitation cannot be negative." }
        require(weaknessPerFailedAttempt >= 0.0) { "weaknessPerFailedAttempt cannot be negative." }
        require(weaknessDecayPerPass >= 0.0) { "weaknessDecayPerPass cannot be negative." }
        require(repairThreshold > 0.0) { "repairThreshold must be positive." }
        require(repairAfterFailedAttempts >= 1) {
            "repairAfterFailedAttempts must allow at least one attempt."
        }
        require(hesitationMillis >= 0) { "hesitationMillis cannot be negative." }
        require(wordRepairThreshold > 0.0) { "wordRepairThreshold must be positive." }
        require(wordErrorAyahShare in 0.0..1.0) {
            "wordErrorAyahShare must be a fraction between 0 and 1."
        }
        require(masteredReviews >= 1) { "masteredReviews must allow at least one review." }
        require(longTermReviews > masteredReviews) {
            "longTermReviews must be above masteredReviews."
        }
        require(fatigueAttempts >= 1) { "fatigueAttempts must allow at least one attempt." }
        require(fatigueMisses >= 1) { "fatigueMisses must allow at least one miss." }
        require(fatigueMissRate in 0.0..1.0) { "fatigueMissRate must be between 0 and 1." }
        require(fatigueWindowMillis > 0) { "fatigueWindowMillis must be positive." }
        require(fillShares.isNotEmpty()) { "The Fill stage needs at least one round." }
        require(fillShares.all { it in 0f..1f }) { "Fill shares are fractions between 0 and 1." }
        require(ayahsPerSession >= 1) { "A session must allow at least one ayah." }
        require(reviewGapsDays.isNotEmpty() && reviewGapsDays.all { it > 0 }) {
            "Review gaps must be a non-empty list of positive days."
        }
    }

    /** Hidden share for a zero-based Fill [round], clamped to the last entry. */
    fun fillShare(round: Int): Float = fillShares[round.coerceIn(0, fillShares.lastIndex)]

    /** How many Fill rounds the ladder runs before Recall. */
    val fillRounds: Int get() = fillShares.size
}
