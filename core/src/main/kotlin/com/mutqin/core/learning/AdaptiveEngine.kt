package com.mutqin.core.learning

import com.mutqin.core.hifz.FocusStage

/**
 * The adaptive Hifz engine: pure, deterministic, and free of I/O.
 *
 * Given a passage and one event, it returns the new passage state and the single
 * next thing to do. There is no clock inside — every timestamp comes from the
 * event — so the same sequence of events always produces the same decisions, and
 * a test can replay a month in microseconds.
 *
 * ## What it adapts
 *
 * The ladder itself is fixed (Listen → Echo → Fill → Recall), and passing is not
 * negotiable. What changes is **where attention goes**: every mistake, hesitation
 * and failed attempt adds to an ayah's [PassageState.weakness], and once an ayah
 * is weak enough the engine pulls it back for repair before allowing new
 * material. Clean passes decay the weakness, so a repaired ayah stops being an
 * interruption. The passage's review date then expands as it is reviewed
 * successfully — see [SpacedReview].
 *
 * ## What it does not do
 *
 * It does not grade. Scores arrive on [LearningEvent.AyahRecited] already
 * computed by the existing recogniser; this engine only decides what they mean
 * for the plan. Nothing here changes `GoldenParityTest`'s behaviour.
 */

/** Milliseconds in a day, used only to turn an instant into an epoch day. */
const val MILLIS_PER_DAY = 86_400_000L

/**
 * The epoch day containing [epochMillis].
 *
 * Deliberately a plain floor division: the engine has no timezone. A caller that
 * wants local calendar days passes an instant already shifted to local midnight,
 * which keeps the DST and timezone decisions where they belong — in the platform
 * adapter, next to the clock.
 */
fun dayOf(epochMillis: Long): Long = Math.floorDiv(epochMillis, MILLIS_PER_DAY)

/** A new state and the decision that follows from it. */
data class LearningOutcome(
    val state: PassageState,
    val action: NextAction,
)

/**
 * Apply one [event] to [state] and report what to do next.
 *
 * The returned state is a new value; [state] itself is never modified.
 */
fun advance(
    state: PassageState,
    event: LearningEvent,
    config: AdaptiveConfig = AdaptiveConfig(),
    review: SpacedReview = ExpandingReview,
): LearningOutcome {
    val day = dayOf(event.at)
    return when (event) {
        is LearningEvent.AttemptStarted -> {
            val next = state.ensureSession(event.at).copy(lastEventAt = event.at)
            LearningOutcome(next, adviceForDay(next, config, day, review))
        }

        is LearningEvent.AyahRecited -> {
            if (event.ayah != state.currentAyah) {
                ignored(state, event.at, config, review)
            } else {
                recitalOutcome(state, event.ayah, event.accuracy, event.at, config, review, day)
            }
        }

        is LearningEvent.StageCompleted -> {
            if (event.ayah != state.currentAyah) {
                ignored(state, event.at, config, review)
            } else {
                stageOutcome(state, event.ayah, event.accuracy, event.at, config, review, day)
            }
        }

        is LearningEvent.ErrorRecorded -> errorOutcome(state, event, config, review)

        is LearningEvent.WordError -> wordErrorOutcome(state, event, config, review)

        is LearningEvent.Hesitation -> hesitationOutcome(state, event, config, review)

        is LearningEvent.SessionEnded -> {
            val covered = state.ayahsInSession
            val next = state.copy(
                sessionStartedAt = null,
                ayahsInSession = 0,
                lastEventAt = event.at,
            )
            LearningOutcome(
                next,
                NextAction.SessionComplete(
                    ayahsCovered = covered,
                    atDailyLimit = state.completed || covered >= config.ayahsPerSession,
                ),
            )
        }
    }
}

/**
 * The decision half of [advance], for callers that already persisted the state.
 *
 * Kept as a function of its own because it is the API the runbook names, and
 * because a screen that reloads a passage needs the decision without inventing a
 * synthetic event.
 */
fun nextAction(
    state: PassageState,
    event: LearningEvent,
    config: AdaptiveConfig = AdaptiveConfig(),
    review: SpacedReview = ExpandingReview,
): NextAction = advance(state, event, config, review).action

/**
 * What to do with [state] right now, without a new event.
 *
 * Used when a passage is opened: a finished passage that has come due asks for a
 * review, a weak ayah asks for repair, and otherwise the current rung of the
 * ladder is the answer. [now] is a caller-supplied instant, never a clock read.
 */
fun advice(
    state: PassageState,
    config: AdaptiveConfig = AdaptiveConfig(),
    now: Long,
    review: SpacedReview = ExpandingReview,
): NextAction = adviceForDay(state, config, dayOf(now), review)

// --- events ---------------------------------------------------------------

private fun recitalOutcome(
    state: PassageState,
    ayah: Int,
    rawAccuracy: Double,
    at: Long,
    config: AdaptiveConfig,
    review: SpacedReview,
    day: Long,
): LearningOutcome {
    // A graded recital of a finished passage is a review, whatever rung the
    // state claims to be on.
    if (state.completed) return reviewOutcome(state, rawAccuracy, at, config, review, day)

    val base = state.ensureSession(at)
    val accuracy = rawAccuracy.coerceIn(0.0, 1.0)
    return if (accuracy < config.passMark) {
        val next = base.fail(ayah, accuracy, at, config)
        LearningOutcome(next, NextAction.Repeat(ayah, RepeatReason.BELOW_PASS_MARK))
    } else {
        val next = base.pass(ayah, accuracy, at, config)
        promote(next, config, day, review)
    }
}

private fun stageOutcome(
    state: PassageState,
    ayah: Int,
    accuracy: Double?,
    at: Long,
    config: AdaptiveConfig,
    review: SpacedReview,
    day: Long,
): LearningOutcome {
    // The whole passage is being reviewed: the score is judged against the
    // review pass mark, not the ladder's.
    if (state.completed) {
        return reviewOutcome(state, accuracy ?: 1.0, at, config, review, day)
    }

    val base = state.ensureSession(at)
    if (accuracy != null && accuracy.coerceIn(0.0, 1.0) < config.passMark) {
        val next = base.fail(ayah, accuracy.coerceIn(0.0, 1.0), at, config)
        return LearningOutcome(next, NextAction.Repeat(ayah, RepeatReason.BELOW_PASS_MARK))
    }

    // An ungraded completion (Listen, Echo) moves the ladder on without touching
    // weakness: it is not evidence either way about how well the ayah is held.
    val next = if (accuracy == null) {
        base.copy(failedAttempts = 0, lastEventAt = at)
    } else {
        base.pass(ayah, accuracy.coerceIn(0.0, 1.0), at, config)
    }
    return promote(next, config, day, review)
}

private fun errorOutcome(
    state: PassageState,
    event: LearningEvent.ErrorRecorded,
    config: AdaptiveConfig,
    review: SpacedReview,
): LearningOutcome {
    // An error on a verse outside the passage is not this passage's business.
    if (event.ayah !in state.verses) return ignored(state, event.at, config, review)

    val base = state.ensureSession(event.at)
    val weight = when (event.kind) {
        ErrorKind.WORD -> config.weaknessPerError
        ErrorKind.TAJWEED -> config.weaknessPerTajweedError
    }
    val weakness = base.weaknessOf(event.ayah) + weight
    val next = base.copy(
        weakness = base.weakness + (event.ayah to weakness),
        lastEventAt = event.at,
    )
    val action = if (weakness >= config.repairThreshold) {
        NextAction.Repair(event.ayah, weakness)
    } else {
        adviceForDay(next, config, dayOf(event.at), review)
    }
    return LearningOutcome(next, action)
}

/**
 * A mistake on one word: the word is marked at full weight, the ayah at a share
 * of it.
 *
 * Both maps are updated because they answer different questions — the heatmap
 * asks "which word", the repair policy asks "is this ayah worth interrupting
 * for" — and a single word error should rarely be enough for the latter.
 */
private fun wordErrorOutcome(
    state: PassageState,
    event: LearningEvent.WordError,
    config: AdaptiveConfig,
    review: SpacedReview,
): LearningOutcome {
    if (event.ayah !in state.verses || event.word < 0) {
        return ignored(state, event.at, config, review)
    }

    val base = state.ensureSession(event.at)
    val weight = when (event.kind) {
        ErrorKind.WORD -> config.weaknessPerError
        ErrorKind.TAJWEED -> config.weaknessPerTajweedError
    }
    val words = base.wordWeakness[event.ayah].orEmpty()
    val wordHeat = (words[event.word] ?: 0.0) + weight
    val ayahWeakness = base.weaknessOf(event.ayah) + weight * config.wordErrorAyahShare
    val next = base.copy(
        wordWeakness = base.wordWeakness + (event.ayah to (words + (event.word to wordHeat))),
        weakness = base.weakness + (event.ayah to ayahWeakness),
        lastEventAt = event.at,
    )
    val action = when {
        ayahWeakness >= config.repairThreshold -> NextAction.Repair(event.ayah, ayahWeakness)
        wordHeat >= config.wordRepairThreshold -> NextAction.Repeat(
            event.ayah,
            RepeatReason.BELOW_PASS_MARK,
        )
        else -> adviceForDay(next, config, dayOf(event.at), review)
    }
    return LearningOutcome(next, action)
}

private fun hesitationOutcome(
    state: PassageState,
    event: LearningEvent.Hesitation,
    config: AdaptiveConfig,
    review: SpacedReview,
): LearningOutcome {
    if (event.ayah !in state.verses) return ignored(state, event.at, config, review)

    val base = state.ensureSession(event.at)
    // A short pause is normal breath; only a real stall is evidence.
    if (event.millis < config.hesitationMillis) {
        val next = base.copy(lastEventAt = event.at)
        return LearningOutcome(next, adviceForDay(next, config, dayOf(event.at), review))
    }

    val weakness = base.weaknessOf(event.ayah) + config.weaknessPerHesitation
    val next = base.copy(
        weakness = base.weakness + (event.ayah to weakness),
        lastEventAt = event.at,
    )
    val action = when {
        weakness >= config.repairThreshold -> NextAction.Repair(event.ayah, weakness)
        // Being stuck on the ayah being worked on is a repeat, not a detour.
        event.ayah == state.currentAyah -> NextAction.Repeat(event.ayah, RepeatReason.HESITATED)
        else -> adviceForDay(next, config, dayOf(event.at), review)
    }
    return LearningOutcome(next, action)
}

/** A due review, passed or missed. A miss restarts the spacing from one day. */
private fun reviewOutcome(
    state: PassageState,
    rawAccuracy: Double,
    at: Long,
    config: AdaptiveConfig,
    review: SpacedReview,
    day: Long,
): LearningOutcome {
    val accuracy = rawAccuracy.coerceIn(0.0, 1.0)
    val passed = accuracy >= config.reviewPassMark
    val reviews = if (passed) state.reviews + 1 else 1
    val due = review.nextDueDay(day, reviews, config)
    val next = state.copy(
        reviews = reviews,
        reviewDueDay = due,
        accuracy = accuracy,
        sessionStartedAt = null,
        ayahsInSession = 0,
        lastEventAt = at,
    )
    return LearningOutcome(next, NextAction.Review(reviews, due))
}

// --- ladder ---------------------------------------------------------------

/**
 * Move up one rung, or credit the ayah when Recall is passed.
 *
 * Crediting is the only place the cursor moves, and the only place a session's
 * ayah count grows: a half-remembered ayah is not half-credited, exactly as the
 * Focus lesson's ladder already insists.
 */
private fun promote(
    state: PassageState,
    config: AdaptiveConfig,
    day: Long,
    review: SpacedReview,
): LearningOutcome {
    if (state.stage != FocusStage.RECALL) {
        val next = when (state.stage) {
            FocusStage.LISTEN -> state.copy(stage = FocusStage.ECHO)
            FocusStage.ECHO -> state.copy(stage = FocusStage.FILL, fillStep = 0)
            FocusStage.FILL ->
                if (state.fillStep < config.fillRounds - 1) {
                    state.copy(fillStep = state.fillStep + 1)
                } else {
                    state.copy(stage = FocusStage.RECALL)
                }
            // Guarded above; listed so the `when` stays exhaustive if the
            // ladder ever gains a rung.
            FocusStage.RECALL -> state
        }
        return LearningOutcome(next, adviceForDay(next, config, day, review))
    }

    val isLast = state.cursor >= state.verses.lastIndex
    val next = state.copy(
        cursor = if (isLast) state.cursor else state.cursor + 1,
        stage = FocusStage.LISTEN,
        fillStep = 0,
        failedAttempts = 0,
        ayahsInSession = state.ayahsInSession + 1,
        completed = isLast || state.completed,
    )

    if (next.completed) {
        val reviews = next.reviews + 1
        val due = review.nextDueDay(day, reviews, config)
        val finished = next.copy(
            reviews = reviews,
            reviewDueDay = due,
            sessionStartedAt = null,
        )
        val action = if (next.ayahsInSession >= config.ayahsPerSession) {
            NextAction.SessionComplete(next.ayahsInSession, atDailyLimit = true)
        } else {
            NextAction.PassageComplete(reviews, due)
        }
        return LearningOutcome(finished, action)
    }

    if (next.ayahsInSession >= config.ayahsPerSession) {
        return LearningOutcome(next, NextAction.SessionComplete(next.ayahsInSession, atDailyLimit = true))
    }

    // Repair before new material: an ayah that has faded is worth more than the
    // next one, and the learner is already warmed up on this passage.
    weakest(next, config)?.let { (ayah, weakness) ->
        return LearningOutcome(next, NextAction.Repair(ayah, weakness))
    }

    return LearningOutcome(next, adviceForDay(next, config, day, review))
}

// --- helpers --------------------------------------------------------------

private fun adviceForDay(
    state: PassageState,
    config: AdaptiveConfig,
    day: Long,
    review: SpacedReview,
): NextAction {
    if (state.completed) {
        val due = state.reviewDueDay ?: day
        return if (review.isDue(state.reviewDueDay, day)) {
            NextAction.Review(state.reviews, due)
        } else {
            NextAction.PassageComplete(state.reviews, due)
        }
    }
    // Only between ayat: mid-ladder the learner is where they are, and pulling
    // them to a different ayah would abandon a half-finished rung.
    if (state.stage == FocusStage.LISTEN) {
        weakest(state, config)?.let { (ayah, weakness) -> return NextAction.Repair(ayah, weakness) }
    }
    return when (state.stage) {
        FocusStage.LISTEN -> NextAction.Listen(state.currentAyah)
        FocusStage.ECHO -> NextAction.Echo(state.currentAyah)
        FocusStage.FILL -> NextAction.Fill(
            ayah = state.currentAyah,
            round = state.fillStep + 1,
            rounds = config.fillRounds,
            hiddenShare = config.fillShare(state.fillStep),
        )
        FocusStage.RECALL -> NextAction.Recall(state.currentAyah)
    }
}

/** The credited ayah most in need of repair, or null when none is above the mark. */
private fun weakest(state: PassageState, config: AdaptiveConfig): Pair<Int, Double>? {
    var best: Pair<Int, Double>? = null
    for (index in 0 until state.cursor) {
        val ayah = state.verses[index]
        val weight = state.weaknessOf(ayah)
        if (weight < config.repairThreshold) continue
        val current = best
        if (current == null || weight > current.second || (weight == current.second && ayah < current.first)) {
            best = ayah to weight
        }
    }
    return best
}

private fun PassageState.ensureSession(at: Long): PassageState =
    if (sessionStartedAt == null) copy(sessionStartedAt = at) else this

/** Record a failed attempt: more weakness, and the attempt counted. */
private fun PassageState.fail(
    ayah: Int,
    accuracy: Double,
    at: Long,
    config: AdaptiveConfig,
): PassageState = copy(
    accuracy = accuracy,
    failedAttempts = failedAttempts + 1,
    weakness = weakness + (ayah to (weaknessOf(ayah) + config.weaknessPerFailedAttempt)),
    lastEventAt = at,
)

/** Record a clean pass: the ayah's weakness decays and the miss count resets. */
private fun PassageState.pass(
    ayah: Int,
    accuracy: Double,
    at: Long,
    config: AdaptiveConfig,
): PassageState = copy(
    accuracy = accuracy,
    failedAttempts = 0,
    weakness = decayed(ayah, config),
    lastEventAt = at,
)

/**
 * An event the engine cannot place is ignored, but the state still records that
 * it arrived — enough for a caller to tell "nothing new" from "nothing happened".
 */
private fun ignored(
    state: PassageState,
    at: Long,
    config: AdaptiveConfig,
    review: SpacedReview,
): LearningOutcome {
    val next = state.copy(lastEventAt = at)
    return LearningOutcome(next, adviceForDay(next, config, dayOf(at), review))
}
