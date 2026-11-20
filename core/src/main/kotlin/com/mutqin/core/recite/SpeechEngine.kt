/**
 * Which speech engine the app should use.
 *
 * Lives in `core` alongside the other persisted contracts per AGENTS.md, so the
 * preference has one definition and the platform layer only decides how to
 * satisfy it.
 */
package com.mutqin.core.recite

/**
 * ## One engine: Mutqin AI
 *
 * The app used to offer Android's built-in recogniser and Vosk as alternatives.
 * Both were removed:
 *
 * - **Phone recogniser.** It reports itself available with no Arabic pack
 *   installed, then returns Latin gibberish for Quranic recitation. The aligner
 *   matches that against the mushaf and produces confident, wrong grades. A
 *   learner cannot tell that apart from a broken app, and the fix (installing a
 *   system language pack) is somewhere they would never look.
 * - **Vosk.** 318 MB of an older broadcast-Arabic model, which is more storage
 *   than the audio it grades and still not trained on recitation. Keeping it as
 *   a second radio button also made the engine screen look like a configuration
 *   puzzle rather than a working feature.
 *
 * Mutqin AI is Whisper Tiny fine-tuned by Tarteel AI on Quranic recitation
 * (Apache-2.0), exported to sherpa-onnx and quantised to int8. ~99 MB, runs
 * entirely on the device, and is the only engine the app ships.
 */
enum class RecognitionEngine(val label: String) {
    Mutqin_AI("Mutqin AI (offline)");

    companion object {
        /** Offline first, and there is nothing else to fall back to. */
        val DEFAULT = Mutqin_AI
    }
}

/**
 * Resolve the engine to actually use.
 *
 * @param modelInstalled whether the Mutqin AI model is present and complete.
 * @return the engine, or null when the model is missing. The caller refuses
 *   rather than substituting: a learner told they are being graded by an engine
 *   that cannot hear Arabic is better off knowing, and a silent substitution
 *   would attribute a transcript to an engine that never produced it.
 */
fun resolveEngine(modelInstalled: Boolean): RecognitionEngine? =
    if (modelInstalled) RecognitionEngine.Mutqin_AI else null
