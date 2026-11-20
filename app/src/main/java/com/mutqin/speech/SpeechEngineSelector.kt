package com.mutqin.speech

import android.content.Context
import com.mutqin.core.recite.SpeechRecognizer

/**
 * Builds the recogniser a recitation session runs on.
 *
 * There is exactly one engine now — Mutqin AI — so this is no longer a choice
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
        if (!MutqinModel.isInstalled(context)) {
            return Selection(
                recognizer = null,
                warning = "Mutqin AI needs its Arabic model. Set it up once in Settings — " +
                    "after that it works with no connection and no Arabic language pack.",
            )
        }

        val recognizer = MutqinSpeechRecognizer(context)
        // Deliberately *not* preloading here.
        //
        // Opening a revision or recitation screen used to load the 99 MB model
        // immediately, whether or not the learner ever touched the mic. On a
        // small-heap phone that is enough to put the process over the edge
        // while the screen is simply sitting there — the "it crashes after a
        // while without doing anything" report. The load now happens on the
        // first tap, off the main thread, and only for someone who actually
        // recites. `start()` already opens the microphone before loading, so no
        // speech is lost while the model warms.
        return Selection(recognizer = recognizer, warning = null)
    }

    /** The recogniser, plus why it could not be built. */
    data class Selection(
        /** null when the model is missing. */
        val recognizer: SpeechRecognizer?,
        val warning: String?,
    )
}
