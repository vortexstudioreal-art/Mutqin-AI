package com.mutqin.core.hifz

/**
 * What the Ustadh says during memorisation, as opposed to during revision.
 *
 * Revision has a teacher listening to a whole passage and picking one tajweed
 * fault to name. A lesson is different: the learner is on a ladder, one rung at
 * a time, and the useful remark is about that rung — did it pass, what happens
 * next, and which ayah it was. Saying "carry on from ayah 4" here, the way the
 * revision composer does, would be wrong: the lesson is already scoped to its
 * own ayat and the next step is a stage, not a place.
 *
 * Every sentence is chosen from a fixed set by a rule, for the same reason as
 * [com.mutqin.core.ustadh.UstadhComposer]: the app must never invent a claim
 * about what it heard. [speech] is English because the bundled voice is an
 * English one; the ayah text itself is never spoken here.
 */
data class LessonRemark(
    /** Spoken text. Short enough to say twice without becoming a lecture. */
    val speech: String,
    /** Whether this attempt cleared the pass mark. */
    val passed: Boolean,
)

object LessonCoach {

    /**
     * A remark for a graded ladder round.
     *
     * @param nextStage the stage a pass moves to, so the coach can name the next
     *   step instead of saying "carry on" into nothing. Null on a failed attempt.
     */
    fun ladder(
        stage: FocusStage,
        score: Int,
        surahName: String,
        fromAyah: Int,
        toAyah: Int = fromAyah,
        nextStage: FocusStage? = null,
        passMark: Int = (FOCUS_PASS_MARK * 100).toInt(),
    ): LessonRemark {
        val passed = score >= passMark
        val subject = if (fromAyah == toAyah) {
            "Ayah $fromAyah of $surahName"
        } else {
            "Ayat $fromAyah to $toAyah of $surahName"
        }

        val speech = if (!passed) {
            when {
                stage == FocusStage.RECALL && score >= 60 ->
                    "Close. $subject is nearly there; it is the ending that faded. " +
                        "Listen once, then recall it whole."
                stage == FocusStage.RECALL ->
                    "Not yet. $subject is still forming. Listen twice, then build it " +
                        "back word by word."
                score >= 60 ->
                    "$score percent. $subject is close. Hear it once more, then fill " +
                        "the gaps again."
                else ->
                    "$score percent. $subject needs another listen. Play it, follow " +
                        "the words, then try again."
            }
        } else {
            when (stage) {
                FocusStage.FILL ->
                    if (nextStage == FocusStage.RECALL) {
                        "Good. $subject is filling in. Now every word comes away — " +
                            "recall it whole."
                    } else {
                        "Good. $subject is solid. One more pass hides a little more."
                    }
                FocusStage.RECALL ->
                    "MashaAllah. $subject is yours. Say it once more tomorrow before " +
                        "it cools."
                FocusStage.ECHO ->
                    "Good. $subject came back clean. Now we hide some words."
                FocusStage.LISTEN ->
                    "Good. You have heard $subject. Now recite it with the Qari silent."
            }
        }

        return LessonRemark(speech = speech, passed = passed)
    }

    /**
     * A remark for the revision gate before a new ayah.
     *
     * Green means the old ayah is still held and the new one may start; red
     * means the sitting begins with a repair, not with new material.
     */
    fun revision(
        surahName: String,
        ayahNumber: Int,
        score: Int,
        passMark: Int = (FOCUS_PASS_MARK * 100).toInt(),
    ): LessonRemark {
        val passed = score >= passMark
        val speech = if (passed) {
            "MashaAllah. Ayah $ayahNumber of $surahName is still solid. Carry on to " +
                "the next ayah."
        } else {
            "Ayah $ayahNumber of $surahName needs a little work. $score percent. " +
                "Read it once more with the text, then check again."
        }
        return LessonRemark(speech = speech, passed = passed)
    }
}
