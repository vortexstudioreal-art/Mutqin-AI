package com.mutqin.core.ustadh

import com.mutqin.core.tajweed.TajweedConfidence
import com.mutqin.core.tajweed.TajweedFinding
import com.mutqin.core.tajweed.TajweedReport
import com.mutqin.core.tajweed.TajweedRule

/**
 * What the Ustadh says when the reciter reaches a waqf.
 *
 * This is deliberately a **composed script**, not generated text. There is no
 * language model here and there should not be: a teacher gives the same short
 * remark every time, and anything that invents a fresh sentence risks saying
 * something it did not actually check. Every clause is chosen from a fixed set
 * by a rule, and the finding it refers to is one the analyzer really observed.
 */
data class UstadhComment(
    /** Spoken text. Kept short — a teacher interrupts, they do not lecture. */
    val speech: String,
    /** Rules actually measured this turn, for the on-screen summary. */
    val measured: List<TajweedFinding> = emptyList(),
    /** Rules that exist but could not be checked, so the user is not misled. */
    val unmeasured: List<TajweedRule> = emptyList(),
    /** Where to carry on from, or null at the end of the surah. */
    val resumeWord: String? = null,
    val resumeAyahNumber: Int? = null,
) {
    val hasSomethingToSay: Boolean get() = speech.isNotBlank()
}

object UstadhComposer {

    /**
     * Compose the Ustadh's turn.
     *
     * Order matters and is deliberate:
     * 1. confirm what went right, if anything;
     * 2. the specific problem, most serious first;
     * 3. where to continue.
     *
     * Corrections come before the praise, because that is the order a real
     * teacher uses and it is the part the learner most needs to hear.
     */
    fun compose(
        ayahJustGraded: Int?,
        report: TajweedReport?,
        mistakesInThisAyah: List<String>,
        resumeWord: String?,
        resumeAyahNumber: Int?,
        atEndOfSurah: Boolean,
        previouslyMistaken: List<Int> = emptyList(),
    ): UstadhComment {
        val parts = mutableListOf<String>()

        // 1. The correction, if the analyzer measured something this ayah.
        val worst = report?.measured
            ?.filter { it.rule.detectability == com.mutqin.core.tajweed.TajweedDetectability.TEXT }
            ?.minByOrNull { confidenceRank(it.confidence) }

        when {
            !mistakesInThisAyah.isEmpty() -> parts +=
                "In ayah $ayahJustGraded you missed " +
                    mistakesInThisAyah.joinToString(", ") { ArabicSpeech.speakableWord(it) } + "."

            worst != null -> parts += "${spokenRuleName(worst.rule)}. ${worst.note}"

            ayahJustGraded != null -> parts += "Ayah $ayahJustGraded is good."
        }

        // 2. What to come back and fix. Spoken, not just shown: the whole point
        //    of a teacher saying it is that the learner hears which ayat to
        //    revisit while their memory of the mistake is still fresh.
        if (mistakesInThisAyah.isNotEmpty()) {
            // already mentioned inline; do not repeat
        }

        // 3. Ayat still outstanding from earlier in the run. Said only when the
        //    list is short enough to be worth interrupting for — a teacher who
        //    recites back a long list every ayah is tedious to listen to.
        val outstanding = previouslyMistaken.sorted()
        if (outstanding.size in 1..4) {
            val spoken = when (outstanding.size) {
                1 -> "ayah ${outstanding[0]}"
                else -> "ayat " + outstanding.dropLast(1).joinToString(", ") + " and ${outstanding.last()}"
            }
            parts += "Come back to $spoken before you move on."
        }

        // 4. Where to go next. Said even when everything was clean, because a
        //    learner who has just been praised still needs to know their place.
        parts += when {
            atEndOfSurah -> "You have reached the end of the surah."
            resumeWord != null ->
                "Carry on from ayah $resumeAyahNumber, beginning with " +
                    ArabicSpeech.speakableWord(resumeWord) + "."
            else -> "Carry on."
        }

        return UstadhComment(
            speech = parts.joinToString(" "),
            measured = report?.measured.orEmpty(),
            unmeasured = report?.notMeasured.orEmpty(),
            resumeWord = resumeWord,
            resumeAyahNumber = resumeAyahNumber,
        )
    }

    /**
     * Confident findings outrank speculative ones when choosing which single
     * fault to say out loud. Speaking every finding would be exhausting, and
     * leading with a guess undermines the ones that are solid.
     */
    private fun confidenceRank(c: TajweedConfidence): Int = when (c) {
        TajweedConfidence.CERTAIN -> 0
        TajweedConfidence.LIKELY -> 1
        TajweedConfidence.POSSIBLE -> 2
        TajweedConfidence.NOT_MEASURED -> 3
    }

    /**
     * A plain-English name for the rule.
     *
     * Deliberately not the technical Arabic terminology: a beginner cannot act
     * on "madd lazim", and the short phrase plus the guidance text is what
     * actually changes how they recite next time.
     */
    private fun spokenRuleName(rule: TajweedRule): String = when (rule) {
        TajweedRule.HAMZA_DROPPED -> "You dropped a hamza."
        TajweedRule.HAMZA_ADDED -> "You added a hamza that is not written."
        TajweedRule.SILENT_HA_VOCALISED -> "That final ha should be silent."
        TajweedRule.ALEF_MAQSURA_CONFUSION -> "That ends on an alif maqsura, not a ya."
        TajweedRule.SHADDA_OMITTED -> "You did not hold the doubled letter."
        TajweedRule.LETTER_OMITTED -> "A letter was left out."
        TajweedRule.LETTER_ADDED -> "There was a letter that is not in the ayah."
        else -> rule.title
    }
}
