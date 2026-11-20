package com.mutqin.core.recite

/**
 * Platform-independent contract for a speech recognizer.
 *
 * This is the seam the web app got for free from the browser's Web Speech API
 * and that ElevenLabs' React SDK provided in the browser. On Android there is
 * no such thing, so the contract is declared explicitly and the platform
 * implementation lives in the app module.
 *
 * ## Cumulative transcript contract
 * Both callbacks receive the **entire session transcript so far**, space-joined
 * — never just the newly recognized chunk. The aligner treats the surah as one
 * lattice, so it re-derives everything from the full text on each call. An
 * implementation that emitted only deltas would silently break grading.
 */
interface SpeechRecognizer {

    /** True when this device can actually perform recognition. */
    val isAvailable: Boolean

    /** True between [start] and [stop]. */
    val isListening: Boolean

    /**
     * Begin listening. Safe to call when already listening.
     *
     * @param onTranscript invoked with the full cumulative transcript on every
     *   finalized recognition result.
     * @param onInterim invoked with the full cumulative transcript including
     *   in-progress words.
     * @param fresh true to discard any accumulated transcript and start a new
     *   session. **false to resume an interrupted one with its history intact.**
     *
     *   This distinction is load-bearing. The recite loop pauses between every
     *   ayah for the Ustadh, then reopens the microphone. If resuming cleared
     *   the buffer, the aligner would lose the history and re-derive its
     *   position from a few words alone — jumping forward, "completing" an ayah
     *   that was already graded, and re-triggering the teacher in a loop.
     */
    fun start(
        onTranscript: (String) -> Unit,
        onInterim: (String) -> Unit,
        onError: (SpeechError) -> Unit,
        fresh: Boolean = true,
    )

    /** Stop listening. Does not clear accumulated state; see [reset]. */
    fun stop()

    /**
     * Clear the accumulated transcript so the next [start] begins fresh.
     *
     * Prefer `start(fresh = true)` — this exists for callers that want to clear
     * without immediately reopening the microphone.
     */
    fun reset()

    /** Release platform resources. The instance is unusable afterwards. */
    fun release()
}

/**
 * Why recognition stopped or failed.
 *
 * [RECOGNIZER_BUSY] and [INSUFFICIENT_PERMISSIONS] are the two users actually
 * hit in practice, and both need distinct handling: BUSY means "stop and retry",
 * while a permission denial needs a prompt.
 */
enum class SpeechErrorCode {
    /** No recognition service, or no on-device model installed. */
    UNAVAILABLE,

    /** `SpeechRecognizer.isRecognitionAvailable()` returned false. */
    RECOGNIZER_BUSY,

    /**
     * Arabic is not installed as a recognition language on this device.
     *
     * Very common: most devices ship with only their own locale, and the
     * Arabic pack is a separate download. This is the single most likely
     * reason the mic button appears to do nothing, so it gets its own code and
     * its own user-facing message.
     */
    LANGUAGE_UNAVAILABLE,

    /** The device cannot report which languages it supports. */
    CANNOT_CHECK_SUPPORT,

    /** `RECORD_AUDIO` not granted. */
    INSUFFICIENT_PERMISSIONS,

    /** The OS killed or disconnected the recognizer. */
    CLIENT,

    /** Audio capture failed (mic in use by another app). */
    AUDIO,

    /** No usable speech detected in the sample. */
    NO_MATCH,

    /** Underlying engine threw. */
    NETWORK,
    UNKNOWN,
}

data class SpeechError(
    val code: SpeechErrorCode,
    val message: String? = null,
    /** True when the engine's transient state means a retry is likely to work. */
    val retryable: Boolean = false,
    /**
     * The platform's raw error constant, when there is one.
     *
     * Carried through to the user-facing text on purpose. Android's
     * `ERROR_CLIENT` is a catch-all meaning "something about the request was
     * unacceptable to the engine", and it fires for several unrelated reasons.
     * Without the number there is no way to tell them apart from a bug report,
     * and the device is usually not attached to adb when it happens.
     */
    val platformCode: Int? = null,
)