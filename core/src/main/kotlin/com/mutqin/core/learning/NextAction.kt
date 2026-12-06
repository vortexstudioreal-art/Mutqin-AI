package com.mutqin.core.learning

/**
 * The engine's verdict: the one thing the UI should do next.
 *
 * The engine decides; the UI obeys. There is no "maybe" branch and no screen-side
 * arithmetic — a screen that wants to know what to show asks for a [NextAction]
 * and renders it. That is what keeps the pedagogy testable off-device and stops
 * two screens drifting into two different definitions of "passed".
 *
 * Every variant that is about a verse carries it, so a renderer never has to look
 * back at the state to know which ayah to highlight.
 */
sealed interface NextAction {

    /** Play the Qari for [ayah]; the learner is listening, not reciting. */
    data class Listen(val ayah: Int) : NextAction

    /** The Qari is silent: the learner recites [ayah] with the text visible. */
    data class Echo(val ayah: Int) : NextAction

    /** Part of [ayah] is hidden: [round] of [rounds], with [hiddenShare] gone. */
    data class Fill(
        val ayah: Int,
        val round: Int,
        val rounds: Int,
        val hiddenShare: Float,
    ) : NextAction

    /** The whole of [ayah] is hidden. Only a pass here credits it. */
    data class Recall(val ayah: Int) : NextAction

    /** Go over [ayah] again before moving on, for the stated reason. */
    data class Repeat(val ayah: Int, val reason: RepeatReason) : NextAction

    /** A previously credited ayah has faded and is pulled back before new work. */
    data class Repair(val ayah: Int, val weakness: Double) : NextAction

    /** The passage is due: recite it whole. [dueDay] is the epoch day it fell on. */
    data class Review(val reviews: Int, val dueDay: Long) : NextAction

    /**
     * Stop for now.
     *
     * [atDailyLimit] distinguishes "you have done the sitting's worth" from
     * "you ended early"; both are legitimate, and saying which one it is stops
     * the screen congratulating a learner who simply quit.
     */
    data class SessionComplete(
        val ayahsCovered: Int,
        val atDailyLimit: Boolean,
    ) : NextAction

    /** The whole passage is memorised. Come back on [dueDay] for the review. */
    data class PassageComplete(val reviews: Int, val dueDay: Long) : NextAction
}

/** Why the engine is asking for another attempt. */
enum class RepeatReason {
    /** The graded score was below the pass mark. */
    BELOW_PASS_MARK,

    /** The learner paused long enough that the ayah is not yet secure. */
    HESITATED,
}
