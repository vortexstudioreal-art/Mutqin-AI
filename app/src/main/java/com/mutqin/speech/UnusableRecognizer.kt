package com.mutqin.speech

import android.util.Log
import com.mutqin.core.recite.SpeechError
import com.mutqin.core.recite.SpeechErrorCode
import com.mutqin.core.recite.SpeechRecognizer

/**
 * A recogniser that always refuses.
 *
 * Exists for the case where the user asked for offline-only mode and the model
 * is not installed. Returning null from the factory would crash; returning the
 * phone's recogniser would quietly substitute an engine that may not understand
 * Arabic and attribute its transcript to a different one.
 *
 * So the session is created, it simply cannot listen, and the reason is on
 * screen.
 */
object UnusableRecognizer : SpeechRecognizer {
    override val isAvailable: Boolean get() = false
    override val isListening: Boolean get() = false

    /** Why it cannot listen, shown verbatim. */
    var reason: String? = "Speech recognition is unavailable."
        private set

    internal fun explain(message: String?) {
        if (message != null) reason = message
    }

    override fun start(
        onTranscript: (String) -> Unit,
        onInterim: (String) -> Unit,
        onError: (SpeechError) -> Unit,
        fresh: Boolean,
    ) {
        Log.w(TAG, "start() refused: $reason")
        onError(SpeechError(SpeechErrorCode.UNAVAILABLE, reason))
    }

    override fun stop() = Unit
    override fun reset() = Unit
    override fun release() = Unit

    private const val TAG = "MutqinEngine"
}