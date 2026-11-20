package com.mutqin.core.tajweed

/**
 * A single Tajweed rule the Ustadh can teach and grade.
 *
 * ## Why [detectability] is part of the rule definition
 * Most Tajweed is an acoustic property of the *sound* — how long a madd is
 * held, whether a ghunnah is nasal, whether a qalqalah echoed. A text-based
 * analyzer cannot observe any of that, and an app that guesses anyway is worse
 * than one that stays quiet: a learner who is told "your madd is wrong" when
 * the app simply could not hear it will stop trusting every other message.
 *
 * So each rule declares up front how it can be known, and findings carry a
 * [TajweedConfidence] that says whether this is an observation or an inference.
 * Rules marked [TajweedDetectability.ACOUSTIC_ONLY] are reported as explicitly
 * unmeasured rather than silently omitted.
 */
enum class TajweedRule(
    val id: String,
    val title: String,
    val category: TajweedCategory,
    val detectability: TajweedDetectability,
    val guidance: String,
) {
    // ---- Articulation: inferable from which letters actually came out ----
    SILENT_HA_VOCALISED(
        "silent_ha",
        "Silent ha at pause",
        TajweedCategory.ARTICULATION,
        TajweedDetectability.TEXT,
        "A final ha (ة / ه) that should be silent. Clear it from the throat; it is not a full letter sound.",
    ),
    HAMZA_DROPPED(
        "hamza_dropped",
        "Hamza omitted",
        TajweedCategory.ARTICULATION,
        TajweedDetectability.TEXT,
        "A hamza (ء) that carries the meaning of the word was swallowed. The word changes if you drop it.",
    ),
    HAMZA_ADDED(
        "hamza_added",
        "Spurious hamza",
        TajweedCategory.ARTICULATION,
        TajweedDetectability.TEXT,
        "A hamza was sounded where the written text has none.",
    ),
    ALEF_MAQSURA_CONFUSION(
        "alef_maqsura",
        "Alif maqsura read as ya",
        TajweedCategory.ARTICULATION,
        TajweedDetectability.TEXT,
        "Final ى is an alif maqsura, not a ya. Let the sound end on the throat, not the tongue.",
    ),
    SHADDA_OMITTED(
        "shadda_omitted",
        "Shadda or tanween dropped",
        TajweedCategory.IDGHAM,
        TajweedDetectability.TEXT,
        "A doubled letter read as a single one, or a nunation heard as a plain letter.",
    ),
    LETTER_OMITTED(
        "letter_omitted",
        "Letter omitted",
        TajweedCategory.ARTICULATION,
        TajweedDetectability.TEXT,
        "A letter present in the ayah did not make it into the recitation.",
    ),
    LETTER_ADDED(
        "letter_added",
        "Extra letter",
        TajweedCategory.ARTICULATION,
        TajweedDetectability.TEXT,
        "A letter was recited that is not in the ayah.",
    ),

    // ---- Lengths and resonance: need the audio signal ----
    MUDD_TABI(
        "mudd_tabi",
        "Natural length (2 counts)",
        TajweedCategory.MADD,
        TajweedDetectability.ACOUSTIC_ONLY,
        "Hold the madd letter two counts. Too short sounds clipped.",
    ),
    MUDD_WAJIB(
        "mudd_wajib",
        "Required length (4-5 counts)",
        TajweedCategory.MADD,
        TajweedDetectability.ACOUSTIC_ONLY,
        "Hold four to five counts. Needs a trained ear or audio measurement.",
    ),
    MUDD_LAZIM(
        "mudd_lazim",
        "Obligatory length (6 counts)",
        TajweedCategory.MADD,
        TajweedDetectability.ACOUSTIC_ONLY,
        "Six counts, no shortcuts. The single biggest marker of a trained reciter.",
    ),
    GHUNNAH(
        "ghunnah",
        "Ghunnah (nasal hold)",
        TajweedCategory.NASALISATION,
        TajweedDetectability.ACOUSTIC_ONLY,
        "Hum through the nose for two counts without letting the airflow escape.",
    ),
    QALQALAH(
        "qalqalah",
        "Qalqalah (echo)",
        TajweedCategory.EMPHATICS,
        TajweedDetectability.ACOUSTIC_ONLY,
        "An echo on the resting of ق ط ب ج د. The bounce is the letter, not an extra sound.",
    ),
    IKHFA(
        "ikhfa",
        "Ikhfa (hidden)",
        TajweedCategory.HIDDEN,
        TajweedDetectability.ACOUSTIC_ONLY,
        "Between a silent nun and its partner: hide the nun, do not say it.",
    ),
    IQLAB(
        "iqlab",
        "Iqlab (nasal conversion)",
        TajweedCategory.HIDDEN,
        TajweedDetectability.ACOUSTIC_ONLY,
        "A silent nun before ba becomes a meem: two counts of ghunnah on the meem.",
    ),
    IDGHAM_WITHOUT_GHUNNAH(
        "idgham_izhar",
        "Idgham / Izhar",
        TajweedCategory.HIDDEN,
        TajweedDetectability.ACOUSTIC_ONLY,
        "Merge with or clearly articulate a silent nun. Needs an ear.",
    ),
    ;
}

enum class TajweedCategory { ARTICULATION, MADD, NASALISATION, EMPHATICS, HIDDEN, IDGHAM }

/**
 * What kind of evidence a rule needs.
 *
 * This drives the UI contract: [ACOUSTIC_ONLY] rules must never be presented as
 * pass or fail, only as "not measured yet".
 */
enum class TajweedDetectability {
    /** Observable by comparing the recited text with the written ayah. */
    TEXT,

    /** Requires analysis of the audio signal. Not implemented yet. */
    ACOUSTIC_ONLY,

    /** Needs a human teacher's judgement, not an algorithm. */
    TEACHER,
}

/**
 * How much to trust a finding.
 *
 * The whole point of this enum is that "we could not check" is a first-class
 * answer, distinct from "you got it right".
 */
enum class TajweedConfidence {
    /** Directly observed: the recited text demonstrably lacks/has the thing. */
    CERTAIN,

    /** Inferred from a near-match; could also be an ASR artefact. */
    LIKELY,

    /** Possible, but the evidence is weak enough to be a guess. */
    POSSIBLE,

    /** The rule exists and applies here, but this build cannot measure it. */
    NOT_MEASURED,
}
