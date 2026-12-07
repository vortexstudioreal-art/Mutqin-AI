package com.mutqin.core.learning

/**
 * How securely a passage is held, as four tiers.
 *
 * Mastery is not a second grade: it is the passage's history read back — how
 * often it has been reviewed successfully and whether the last attempt still
 * passed. A single score says how one attempt went; this says whether the ayah
 * is likely to still be there next month.
 *
 * The order is the order of confidence, so a caller may compare tiers with
 * `ordinal` when it wants "at least mastered".
 */
enum class MasteryTier(val title: String) {
    /** Still on the ladder, or the last attempt fell below the review pass mark. */
    LEARNING("Learning"),

    /** Completed, but not reviewed enough times to trust yet. */
    CONSOLIDATING("Consolidating"),

    /** Completed and reviewed repeatedly, with a clean last attempt. */
    MASTERED("Mastered"),

    /** Reviewed well past mastery: the spacing is long and it still holds. */
    LONG_TERM("Long-term"),
}

/**
 * The tier [state] has reached.
 *
 * A completed passage whose last graded attempt missed drops back to
 * [MasteryTier.LEARNING]: a passage you have just failed is not still
 * "mastered", whatever its review count says. Everything else is the review
 * count read against the config, so the thresholds are tunable in one place.
 */
fun masteryTier(
    state: PassageState,
    config: AdaptiveConfig = AdaptiveConfig(),
): MasteryTier {
    if (!state.completed) return MasteryTier.LEARNING
    val accuracy = state.accuracy
    if (accuracy != null && accuracy < config.reviewPassMark) return MasteryTier.LEARNING
    return when {
        state.reviews >= config.longTermReviews -> MasteryTier.LONG_TERM
        state.reviews >= config.masteredReviews -> MasteryTier.MASTERED
        else -> MasteryTier.CONSOLIDATING
    }
}
