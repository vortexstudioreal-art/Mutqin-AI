package com.itqan.speech

import android.content.Context
import com.itqan.core.recite.SpeechRecognizer

/**
 * Builds the recogniser a recitation session runs on.
 *
 * There is exactly one engine now — Itqan AI — so this is no longer a choice
 * between implementations, only between "ready" and "the model is not installed
 * yet". The distinction still matters: a session with no model must refuse,
 * not quietly fall back to the phone's recogniser, because that engine returns
 * Latin gibberish for Quranic recitation and the aligner would grade it as if
 * it were Arabic.
 */
class SpeechEngineSelector(private val context: Context) {

    /**
     * @return the engine, or a warning explaining why it cannot run. The caller
     *   surfaces the message rather than silently substituting.
     */
    fun create(): Selection {
        if (!ItqanModel.isInstalled(context)) {
            return Selection(
                recognizer = null,
                warning = "Itqan AI needs its Arabic model. Set it up once in Settings — " +
                    "after that it works with no connection and no Arabic language pack.",
            )
        }

        val recognizer = ItqanSpeechRecognizer(context)
        // Start reading the 99 MB of ONNX now, while the learner is still
        // reading the screen, rather than when they tap the mic. The tap then
        // opens the microphone instead of appearing to hang.
        recognizer.preload()
        return Selection(recognizer = recognizer, warning = null)
    }

    /** The recogniser, plus why it could not be built. */
    data class Selection(
        /** null when the model is missing. */
        val recognizer: SpeechRecognizer?,
        val warning: String?,
    )
}
