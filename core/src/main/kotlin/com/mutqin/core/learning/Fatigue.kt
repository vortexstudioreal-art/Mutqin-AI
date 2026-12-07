package com.mutqin.core.learning

/**
 * How tired the sitting looks, from its own recent attempts.
 *
 * Fatigue is inferred from behaviour, not asked for: learners push through a
 * sitting long after the words stop going in, and the evidence is in the
 * attempts — more of them, and more of them missing, inside a short window. The
 * engine uses this to suggest stopping while the passage is still clean rather
 * than after a run of failures has been recorded against it.
 */
enum class FatigueLevel {
    /** Within the learner's normal rhythm. */
    FRESH,

    /** Enough attempts and misses that the next round is unlikely to pass. */
    TIRING,

    /** A run of misses in a short window: stop and come back to it. */
    FATIGUED,
}

/**
 * The fatigue level of [events] as seen at [now].
 *
 * Only graded events count, and only those inside [AdaptiveConfig.fatigueWindowMillis]
 * — an old sitting's misses say nothing about this one. [now] is supplied by the
 * caller, never read here, so the verdict is reproducible from a saved log.
 */
fun fatigueOf(
    events: List<LearningEvent>,
    now: Long,
    config: AdaptiveConfig = AdaptiveConfig(),
): FatigueLevel {
    val since = now - config.fatigueWindowMillis
    val graded = events.filter { it.at in since..now }
    val scored = graded.mapNotNull { event ->
        when (event) {
            is LearningEvent.AyahRecited -> event.accuracy
            is LearningEvent.StageCompleted -> event.accuracy
            else -> null
        }
    }
    val attempts = scored.size
    val misses = scored.count { it.coerceIn(0.0, 1.0) < config.passMark }
    val missRate = if (attempts == 0) 0.0 else misses.toDouble() / attempts
    return when {
        attempts >= config.fatigueAttempts && missRate >= config.fatigueMissRate ->
            FatigueLevel.FATIGUED
        misses >= config.fatigueMisses || attempts >= config.fatigueAttempts ->
            FatigueLevel.TIRING
        else -> FatigueLevel.FRESH
    }
}
