package com.mutqin.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * Spoken voice for the Ustadh.
 *
 * Uses the phone's own text-to-speech, so it works offline once the English
 * voice is present — no network round-trip per ayah, and nothing the reciter
 * has to pay for in data while they are reciting.
 *
 * The only thing this wrapper adds over the platform API is a completion
 * callback, because the recitation loop needs to know when the Ustadh has
 * *finished* before reopening the microphone. Polling `isSpeaking` would be
 * guesswork; the utterance listener tells us exactly.
 */
class UstadhVoice(
    private val context: Context,
    private val onFinished: () -> Unit,
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ready = false
    private var failed = false

    /**
     * True when the phone has no English voice installed.
     *
     * The Ustadh's script is English, so a missing English voice is the
     * difference between "the teacher is quiet" and "the teacher is broken".
     * The screen uses this to offer the install instead of saying nothing.
     */
    @Volatile
    var voiceMissing: Boolean = false
        private set

    /** True while the Ustadh is mid-sentence; drives the button animation. */
    @Volatile
    var isSpeaking: Boolean = false
        private set

    init {
        tts = TextToSpeech(context, this)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.w(TAG, "TTS init failed with status $status")
            failed = true
            // Never strand the learner: if there is no voice, get on with it.
            onFinished()
            return
        }
        val engine = tts ?: return
        // The script is English, so the voice must be English.
        //
        // This used to call `setLanguage(Locale.getDefault())`, which on an
        // Arabic (or Urdu, or Hausa) phone handed English sentences to a
        // non-English voice: the Ustadh either read gibberish or said nothing
        // at all, and the learner heard silence after every ayah.
        val english = firstUsableEnglish(engine)
        if (english == null) {
            Log.w(TAG, "no English TTS voice installed; the Ustadh cannot speak")
            voiceMissing = true
            ready = false
            onFinished()
            return
        }
        Log.i(TAG, "using English TTS voice $english")
        engine.setLanguage(english)
        // Slightly under default rate: this is instruction, and clarity matters
        // more than sounding brisk.
        engine.setSpeechRate(0.92f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { isSpeaking = true }

            /**
             * The plain-id callback is deprecated in favour of the overload that
             * also reports an error code, but it is abstract on the base class, so
             * it must be implemented and is still what some devices call. Both
             * paths end the turn.
             */
            @Suppress("OVERRIDE_DEPRECATION")
            @android.annotation.SuppressLint("MissingSuperCall")
            override fun onError(utteranceId: String?) {
                isSpeaking = false
                onFinished()
            }

            override fun onDone(utteranceId: String?) {
                isSpeaking = false
                onFinished()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.w(TAG, "TTS error $errorCode on utterance $utteranceId")
                isSpeaking = false
                onFinished()
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                isSpeaking = false
                onFinished()
            }
        })
        ready = true
    }

    /**
     * Speak the Ustadh's turn, then invoke [onFinished].
     *
     * If the engine is unavailable or the text is empty, [onFinished] fires
     * immediately — the recitation loop must never stall waiting for a voice.
     */
    fun speak(text: String) {
        Log.i(TAG, "speak() called with text: '$text', ready=$ready, failed=$failed")
        if (text.isBlank() || this.failed || !ready) {
            Log.w(TAG, "speak() early return: blank=${text.isBlank()}, failed=$failed, ready=$ready")
            onFinished()
            return
        }
        val engine = tts ?: run { onFinished(); return }
        val spoken = spokenText(text)
        isSpeaking = true
        val code = engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
        if (code != TextToSpeech.SUCCESS) {
            Log.w(TAG, "speak() returned $code; continuing without audio")
            isSpeaking = false
            onFinished()
            return
        }
    }

    /** Cut the Ustadh off — used when the learner starts reciting again. */
    fun stop() {
        tts?.stop()
        isSpeaking = false
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }

    /**
     * The first English voice this device can actually speak with.
     *
     * `isLanguageAvailable` returns a status code, not a boolean: 0, 1 and 2 all
     * mean "usable at some level of regional specificity", while negatives mean
     * missing or unsupported. Comparing against `LANG_AVAILABLE` alone rejects
     * working UK voices, which report `LANG_COUNTRY_AVAILABLE`.
     */
    private fun firstUsableEnglish(engine: TextToSpeech): Locale? =
        listOf(Locale.UK, Locale.US, Locale.ENGLISH).firstOrNull {
            engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE
        }

    private companion object {
        const val TAG = "MutqinVoice"
        const val UTTERANCE_ID = "ustadh-turn"
    }
}

/**
 * Make a line safe for the platform voice.
 *
 * Android TTS treats a bare hyphen or apostrophe inside a transliterated name
 * as a separator and can fall back to spelling the letters: "Al-Faatiha" comes
 * out as "A L F A A T I H A". The Ustadh is meant to sound like a teacher, not
 * a spelling drill, so hyphenated names become two spoken words and the
 * apostrophe is dropped. Camel-cased dhikr is split for the same reason.
 */
internal fun spokenText(text: String): String = text
    .replace(Regex("(?<=\\p{L})[-\u2010\u2011\u2012\u2013](?=\\p{L})"), " ")
    .replace(Regex("[\u2018\u2019']"), "")
    .replace("MashaAllah", "Mashallah")
    .replace("InshaAllah", "Inshallah")
    .replace("SubhanAllah", "Subhanallah")
    .replace(Regex("\\s+"), " ")
    .trim()
