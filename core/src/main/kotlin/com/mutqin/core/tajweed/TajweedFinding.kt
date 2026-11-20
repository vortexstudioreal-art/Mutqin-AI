package com.mutqin.core.tajweed

/**
 * One thing the Ustadh should look at, with an honest statement of how it is
 * known.
 */
data class TajweedFinding(
    val rule: TajweedRule,
    val confidence: TajweedConfidence,
    /** Word index within the analysed passage. */
    val wordIndex: Int,
    /** The expected word as written, with diacritics. */
    val expectedWord: String,
    /** What the recogniser heard for that word, or null when nothing aligned. */
    val spokenWord: String?,
    /** Short, learner-facing explanation. Never empty. */
    val note: String,
) {
    val isMeasured: Boolean get() = confidence != TajweedConfidence.NOT_MEASURED
}

/** Aggregate view of a recitation for the post-run Ustadh screen. */
data class TajweedReport(
    val findings: List<TajweedFinding>,
    /** Rules that apply to this passage but could not be evaluated. */
    val notMeasured: List<TajweedRule>,
) {
    val measured: List<TajweedFinding> get() = findings.filter { it.isMeasured }
    val unmeasured: List<TajweedFinding> get() = findings.filterNot { it.isMeasured }

    /** Distinct measured rules that actually fired, most serious first. */
    val flaggedRules: List<TajweedRule>
        get() = measured
            .groupBy { it.rule }
            .keys
            // Ascending: severityRank() is 0 for the most serious, so a
            // descending sort would put the cosmetic issues at the top.
            .sortedBy { it.severityRank() }

    val isClean: Boolean get() = measured.isEmpty()

    /**
     * Rules worth surfacing as "we cannot check this yet".
     *
     * Only the categories whose whole point is acoustic, so the learner is not
     * shown an intimidating list of thirty things the app has no way to check.
     */
    companion object {
        fun notableUnmeasured(rules: List<TajweedRule>): List<TajweedRule> =
            rules.filter { it.detectability == TajweedDetectability.ACOUSTIC_ONLY }
    }
}

/** Ranking used to put the most meaningful problems first. */
private fun TajweedRule.severityRank(): Int = when (this) {
    TajweedRule.LETTER_OMITTED, TajweedRule.SHADDA_OMITTED -> 0
    TajweedRule.HAMZA_DROPPED, TajweedRule.MUDD_LAZIM -> 1
    TajweedRule.SILENT_HA_VOCALISED, TajweedRule.ALEF_MAQSURA_CONFUSION -> 2
    else -> 3
}
