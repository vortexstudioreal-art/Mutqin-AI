package com.mutqin.audio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * Reads a hadith or a dua aloud with the device's own voice.
 *
 * Not a reciter and not pretending to be one: the Arabic is left silent on
 * purpose, because a synthesised reading of a supplication is neither the dua
 * nor a recitation of it. What this does is read the *English* the learner is
 * studying, so a long narration can be listened to on a walk.
 *
 * One instance per screen. [speakingKey] is the id of the entry currently being
 * read, which is what makes the same button stop what it started instead of
 * stacking utterances.
 *
 * ## Tapping before the voice engine is ready
 *
 * `TextToSpeech` initialises asynchronously, and on a cold start that can take
 * a second or two. A tap in that window used to hide the LISTEN pill entirely,
 * which read as "this hadith has no audio". Instead the tap is **queued**: the
 * pill stays on screen, lights up as if playing, and the utterance begins the
 * moment the engine reports ready. Only a genuine engine failure — no voice at
 * all, or no callback within [READY_TIMEOUT_MS] — removes the control.
 */
class NarrationVoice(context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null

    /** False only when the device has no usable voice at all. */
    var available by mutableStateOf(true)
        private set

    /** The entry being read — or waiting to be read — or null. */
    var speakingKey by mutableStateOf<String?>(null)
        private set

    private var ready = false
    private var pendingKey: String? = null
    private var pendingText: String? = null

    /**
     * A tap that is never answered must not look like playback forever.
     *
     * Eight seconds is well past a cold engine start on a slow device, and the
     * only thing that happens when it fires is that the pill disappears — the
     * entry is still readable, just not listenable.
     */
    private val giveUp = Runnable {
        if (ready) return@Runnable
        Log.w(TAG, "voice engine did not report ready")
        pendingKey = null
        pendingText = null
        speakingKey = null
        available = false
    }

    init {
        main.postDelayed(giveUp, READY_TIMEOUT_MS)
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS) {
                Log.w(TAG, "TTS init failed with status $status")
                main.post {
                    pendingKey = null
                    pendingText = null
                    speakingKey = null
                    available = false
                }
                return@TextToSpeech
            }
            val engine = engine ?: return@TextToSpeech
            val language = engine.setLanguage(Locale.UK)
            if (language == TextToSpeech.LANG_MISSING_DATA ||
                language == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                engine.setLanguage(Locale.US)
            }
            // Slightly under natural speed: these are read to be followed, and
            // a narration has names in it that the voice will otherwise run
            // together.
            engine.setSpeechRate(0.94f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) = finish(utteranceId)

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = finish(utteranceId)

                override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)

                private fun finish(utteranceId: String?) {
                    // Callbacks arrive on a binder thread; snapshot state must
                    // be written on the main one.
                    main.post {
                        if (speakingKey == utteranceId) speakingKey = null
                    }
                }
            })
            ready = true
            main.removeCallbacks(giveUp)
            // The learner tapped while this was still starting up.
            main.post { drainPending() }
        }
    }

    /** Start reading [text] for [key], or stop if that entry is already being read. */
    fun toggle(key: String, text: String) {
        if (speakingKey == key) {
            stop()
            return
        }
        pendingKey = key
        pendingText = text
        // Show the listening state immediately. If the engine is not up yet the
        // pill reads STOP while the utterance waits, which is truthful: the tap
        // was accepted and can be cancelled.
        speakingKey = key
        if (ready) {
            pendingKey = null
            pendingText = null
            speakNow(key, text)
        }
    }

    private fun drainPending() {
        val key = pendingKey ?: return
        val text = pendingText ?: return
        pendingKey = null
        pendingText = null
        speakNow(key, text)
    }

    private fun speakNow(key: String, text: String) {
        val engine = engine
        if (!ready || engine == null) {
            // Still starting, or never started. Hold the request rather than
            // dropping it; `giveUp` is the only thing that ends the wait.
            pendingKey = key
            pendingText = text
            if (engine == null) available = false
            return
        }
        speakingKey = key
        val code = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, key)
        if (code != TextToSpeech.SUCCESS) {
            // A refused utterance is not a missing voice: keep the control so
            // the learner can try again after the engine settles.
            Log.w(TAG, "speak() returned $code")
            speakingKey = null
            pendingKey = null
            pendingText = null
        }
    }

    fun stop() {
        pendingKey = null
        pendingText = null
        speakingKey = null
        engine?.stop()
    }

    fun release() {
        pendingKey = null
        pendingText = null
        speakingKey = null
        main.removeCallbacks(giveUp)
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
    }

    private companion object {
        const val TAG = "NarrationVoice"
        const val READY_TIMEOUT_MS = 8_000L
    }
}

/** A narration voice scoped to the composition, shut down when the screen leaves. */
@Composable
fun rememberNarrationVoice(): NarrationVoice {
    val context = LocalContext.current
    val voice = remember { NarrationVoice(context) }
    DisposableEffect(voice) {
        onDispose { voice.release() }
    }
    return voice
}
