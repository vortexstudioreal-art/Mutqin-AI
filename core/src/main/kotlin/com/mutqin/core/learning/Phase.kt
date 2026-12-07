package com.mutqin.core.learning

import com.mutqin.core.hifz.FocusStage

/**
 * The seven phases of the adaptive ladder, in the order the learner meets them.
 *
 * The memorisation ladder proper is the first four: listen, echo, guided recall
 * (part of the text hidden), independent recall (all of it hidden). The last
 * three are what the *adaptive* layer adds around it — pulling a faded ayah back
 * for repair, and, once the passage is complete, holding it: mastery while it is
 * secure, spaced review when it comes due.
 *
 * This is a read-only projection of [PassageState], not a second state machine.
 * The state and the engine's [NextAction] stay the single truth about what
 * happens next; a screen that wants to label where the learner is asks for a
 * phase rather than re-deriving it from weakness and review counters itself.
 */
enum class LearningPhase(val title: String) {
    /** Hearing the Qari, not reciting yet. */
    LISTEN("Listen"),

    /** Reciting along with the text, mic open, nothing graded. */
    ECHO("Echo"),

    /** Part of the ayah hidden, [com.mutqin.core.hifz.FocusStage.FILL]. */
    GUIDED_RECALL("Guided recall"),

    /** The whole ayah hidden; only a pass here credits it. */
    INDEPENDENT_RECALL("Recall"),

    /** A credited ayah has faded and is pulled back before new material. */
    REPAIR("Repair"),

    /** Complete and holding, but not yet due for a spaced review. */
    MASTERY("Mastery"),

    /** Complete and due: recite it whole. */
    SPACED_REVIEW("Review"),
}

/**
 * The phase [state] is in at [now].
 *
 * A completed passage is never "on the ladder" again: it is either due for
 * review or being held, whatever its stale cursor says. Below completion the
 * ordering is deliberate — an ayah weak enough for repair is reported as such
 * only between ayat, matching [advice], so the phase cannot claim a detour the
 * engine would not actually make mid-rung.
 */
fun phaseOf(
    state: PassageState,
    config: AdaptiveConfig = AdaptiveConfig(),
    now: Long,
    review: SpacedReview = ExpandingReview,
): LearningPhase {
    if (state.completed) {
        val day = dayOf(now)
        return if (review.isDue(state.reviewDueDay, day)) {
            LearningPhase.SPACED_REVIEW
        } else {
            LearningPhase.MASTERY
        }
    }
    if (state.stage == FocusStage.LISTEN) {
        val weakest = state.weakestAyah(config)
        if (weakest != null) return LearningPhase.REPAIR
    }
    return when (state.stage) {
        FocusStage.LISTEN -> LearningPhase.LISTEN
        FocusStage.ECHO -> LearningPhase.ECHO
        FocusStage.FILL -> LearningPhase.GUIDED_RECALL
        FocusStage.RECALL -> LearningPhase.INDEPENDENT_RECALL
    }
}

/**
 * The credited ayah most in need of repair, or null when none is above the mark.
 *
 * Only ayat behind the cursor are candidates: an ayah that has not been credited
 * yet is being learned, not repaired.
 */
fun PassageState.weakestAyah(config: AdaptiveConfig = AdaptiveConfig()): Int? {
    var best: Int? = null
    var bestWeight = 0.0
    for (index in 0 until cursor) {
        val ayah = verses[index]
        val weight = weaknessOf(ayah)
        if (weight < config.repairThreshold) continue
        if (best == null || weight > bestWeight) {
            best = ayah
            bestWeight = weight
        }
    }
    return best
}
