/**
 * The four-stage memorisation ladder, as a state machine.
 *
 * Both memorisation flows share this, and that is the point: Deep Focus runs it
 * over one ayah, Full Flow runs it over a group sized by the learner's daily
 * time. The only difference between the flows is the number of ayat in
 * [FocusLesson.verses] — the order the learner moves through is identical.
 *
 * The sequence is pedagogical, not cosmetic:
 *
 * 1. **Listen** — hear the Qari. At least three plays, because one pass teaches
 *    the melody, not the words.
 * 2. **Echo** — the Qari stops and the learner recites the same ayat alone,
 *    mic open. No pass mark: this stage exists to move the words from the ear
 *    to the mouth. Nothing plays underneath, so the mic hears only the learner.
 * 3. **Fill** — part of the text is hidden and the learner completes it. The
 *    hidden share rises 30% → 60% before the final stage.
 * 4. **Recall** — the whole text is hidden. Only a passed Recall is credited.
 *
 * Keeping this out of Compose means the rules can be tested without a device,
 * and the same machine can drive a different UI later.
 */
package com.mutqin.core.hifz

/** Which stage of the ladder the learner is on. */
enum class FocusStage(val title: String) {
    LISTEN("Listen"),
    ECHO("Echo"),
    FILL("Fill"),
    RECALL("Recall"),
}

/** Share of words hidden during the Fill stage, in order. Recall hides all. */
val FOCUS_FILL_STEPS: List<Float> = listOf(0.3f, 0.6f)

/** Plays required before Listen unlocks. */
const val FOCUS_MIN_LISTEN_PLAYS = 3

/** Score (0..1) at or above which a Fill round or the Recall passes. */
const val FOCUS_PASS_MARK: Double = 0.8

/**
 * One lesson: a group of verse **indices** moving through the ladder together.
 *
 * For Deep Focus the group is a single index. For Full Flow it is the run of
 * ayat the daily estimate says fit in one sitting.
 */
data class FocusLesson(
    val verses: List<Int>,
    val stage: FocusStage = FocusStage.LISTEN,
    val fillStep: Int = 0,
    val plays: Int = 0,
    val credited: Boolean = false,
) {
    init {
        require(verses.isNotEmpty()) { "A focus lesson needs at least one ayah." }
        require(verses.all { it >= 0 }) { "Verse indices cannot be negative." }
    }

    /** 0 = nothing hidden, 1 = the whole group hidden. */
    val hiddenShare: Float
        get() = when (stage) {
            FocusStage.FILL -> FOCUS_FILL_STEPS[fillStep.coerceIn(0, FOCUS_FILL_STEPS.lastIndex)]
            FocusStage.RECALL -> 1f
            FocusStage.LISTEN, FocusStage.ECHO -> 0f
        }

    /** Fill and Recall are gated by a score; Listen and Echo by the learner. */
    val graded: Boolean get() = stage == FocusStage.FILL || stage == FocusStage.RECALL

    val playsRemaining: Int get() = (FOCUS_MIN_LISTEN_PLAYS - plays).coerceAtLeast(0)

    val canAdvance: Boolean
        get() = !credited && (stage != FocusStage.LISTEN || plays >= FOCUS_MIN_LISTEN_PLAYS)

    val isComplete: Boolean get() = credited

    /** Round within Fill, for the "round 2 of 2" caption. */
    val fillRound: Int get() = fillStep + 1
}

/** Count one play of the Qari. Capped, so the UI cannot show "7 of 3". */
fun FocusLesson.listened(): FocusLesson =
    if (stage == FocusStage.LISTEN && !credited) {
        copy(plays = (plays + 1).coerceAtMost(FOCUS_MIN_LISTEN_PLAYS))
    } else {
        this
    }

/**
 * The learner-driven move: Listen → Echo → Fill.
 *
 * Fill and Recall cannot be skipped by tapping: they need [grade], because the
 * whole point of the ladder is that the last stage is earned.
 */
fun FocusLesson.advance(): FocusLesson = when {
    credited || !canAdvance -> this
    stage == FocusStage.LISTEN -> copy(stage = FocusStage.ECHO)
    stage == FocusStage.ECHO -> copy(stage = FocusStage.FILL, fillStep = 0)
    else -> this
}

/**
 * A graded attempt.
 *
 * Below the pass mark the lesson is unchanged — no partial progress, because a
 * half-remembered ayah is not half-credited. A passed Fill moves up the ladder;
 * a passed Recall credits the whole group.
 */
fun FocusLesson.grade(score: Double): FocusLesson {
    if (credited || score < FOCUS_PASS_MARK) return this
    return when (stage) {
        FocusStage.FILL ->
            if (fillStep < FOCUS_FILL_STEPS.lastIndex) {
                copy(fillStep = fillStep + 1)
            } else {
                copy(stage = FocusStage.RECALL)
            }
        FocusStage.RECALL -> copy(credited = true)
        FocusStage.LISTEN, FocusStage.ECHO -> this
    }
}

/** Back to Listen with the same group, for another run at it. */
fun FocusLesson.restart(): FocusLesson = FocusLesson(verses)

/**
 * The adaptive engine's REPAIR verdict, as a ladder state.
 *
 * Repair is not a restart: the learner keeps the ayah in front of them and goes
 * back to hearing and echoing it before the text is hidden again. Starting from
 * Listen is deliberate — the failing segment is re-taught, not re-tested.
 */
fun FocusLesson.repair(): FocusLesson =
    if (credited) this else copy(stage = FocusStage.ECHO, fillStep = 0)

/**
 * The share of words still visible, given a hidden share and a number of words.
 *
 * At least one word stays visible while anything is hidden: a fill round with
 * every word gone is Recall, and the learner needs an anchor to know which ayah
 * they are on.
 */
fun visibleWordCount(words: Int, hiddenShare: Float): Int {
    if (words <= 0) return 0
    if (hiddenShare <= 0f) return words
    if (hiddenShare >= 1f) return 0
    return kotlin.math.round(words * (1f - hiddenShare)).toInt().coerceIn(1, words)
}
