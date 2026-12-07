package com.mutqin.core.learning

/**
 * What happened, in the order it happened.
 *
 * These are the engine's only input besides the passage state. Every event
 * carries the instant it occurred: the engine never reads a clock, so replaying
 * a saved event list produces exactly the same decisions, and a test can move a
 * week forward by passing a larger number.
 *
 * The recognizer and the UI translate their own vocabulary into these; nothing
 * in this file knows what a `SpeechRecognizer` or a Compose screen is.
 */
sealed interface LearningEvent {

    /** When it happened, as epoch milliseconds from the caller. */
    val at: Long

    /** The learner opened the passage, or explicitly started a sitting. */
    data class AttemptStarted(override val at: Long) : LearningEvent

    /**
     * A graded recital of [ayah] was scored.
     *
     * @param accuracy 0..1, the grader's score. Values outside that range are
     *   clamped by the engine rather than rejected: a caller that reports
     *   percentages is a caller bug, not a reason to lose a lesson.
     */
    data class AyahRecited(
        val ayah: Int,
        val accuracy: Double,
        override val at: Long,
    ) : LearningEvent

    /** A specific mistake inside [ayah], reported separately from the score. */
    data class ErrorRecorded(
        val ayah: Int,
        val kind: ErrorKind,
        override val at: Long,
    ) : LearningEvent

    /**
     * A mistake on one word inside [ayah].
     *
     * The ayah-level [accuracy] says how the whole recitation went; this says
     * which word failed, which is the only way to build a word-level heatmap
     * instead of colouring a whole ayah red for one dropped letter.
     */
    data class WordError(
        val ayah: Int,
        val word: Int,
        val kind: ErrorKind = ErrorKind.WORD,
        override val at: Long,
    ) : LearningEvent

    /** The learner stopped for [millis] in the middle of [ayah]. */
    data class Hesitation(
        val ayah: Int,
        val millis: Long,
        override val at: Long,
    ) : LearningEvent

    /**
     * The current stage of [ayah] is finished.
     *
     * Listen and Echo are learner-driven, so they arrive with no score. Fill and
     * Recall are graded, so they carry one; a null score there means the caller
     * is confirming a completion it has already judged itself.
     */
    data class StageCompleted(
        val ayah: Int,
        val accuracy: Double? = null,
        override val at: Long,
    ) : LearningEvent

    /** The sitting is over, whether by the learner leaving or by a session cap. */
    data class SessionEnded(override val at: Long) : LearningEvent
}

/**
 * The kind of mistake, which only decides its weight in the weakness map.
 *
 * Two kinds, not a taxonomy: the grader already reports *where* an error was, and
 * the only decision the engine makes from the kind is how hard it counts.
 */
enum class ErrorKind {
    /** A missing, wrong or out-of-order word. */
    WORD,

    /** The words were right; a rule of recitation was not. */
    TAJWEED,
}
