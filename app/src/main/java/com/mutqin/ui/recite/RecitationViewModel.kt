package com.mutqin.ui.recite

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mutqin.core.quran.Surah
import com.mutqin.core.recite.RecitationConfig
import com.mutqin.core.recite.RecitationEffect
import com.mutqin.core.recite.RecitationSession
import com.mutqin.core.recite.SpeechError
import com.mutqin.core.recite.SpeechErrorCode
import com.mutqin.core.recite.SpeechRecognizer
import com.mutqin.core.recite.SurahAlignment
import com.mutqin.core.recite.WordStatus
import com.mutqin.core.recite.arabicLetterShare
import com.mutqin.core.recite.looksLikeNonArabicGibberish
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mutqin.core.ustadh.UstadhComment
import com.mutqin.core.ustadh.UstadhComposer

/**
 * UI state for the recitation screen.
 *
 * [wordStatuses] is the flattened, index-parallel view the mushaf renders:
 * `wordStatuses[verseIdx][wordIdx]`.
 */
data class RecitationUiState(
    val surah: Surah,
    val wordStatuses: List<List<WordStatus>> = emptyList(),
    val currentVerseIdx: Int = 0,
    val currentWordIdx: Int = 0,
    val isReciting: Boolean = false,
    /** Frozen for the Ustadh's review; the transcript is settled and stable. */
    val isPaused: Boolean = false,
    /** True while the Ustadh's voice is playing. */
    val ustadhSpeaking: Boolean = false,
    /** The current spoken remark, also shown on screen. */
    val ustadhComment: UstadhComment? = null,
    /** First word of the next ayah — what to carry on from. */
    val resumeWord: String? = null,
    /** Ayah number the learner should resume at. */
    val resumeAyahNumber: Int? = null,
    /** Live (uncommitted) transcript shown while listening. */
    val transcript: String = "",
    /** Transcript handed to the aligner, used for the Tajweed report. */
    val settledTranscript: String = "",
    /** Ayah numbers (not indices) containing at least one missed word. */
    val mistakes: Set<Int> = emptySet(),
    val error: String? = null,
    /**
     * The phone has no English text-to-speech voice, so the Ustadh cannot speak.
     *
     * Without this the app looked broken rather than unequipped: the mic closed
     * for the Ustadh's turn and nothing followed.
     */
    val ustadhVoiceMissing: Boolean = false,
    /** The stall prompt is shown briefly when the reciter goes quiet. */
    val stallPrompt: Boolean = false,
    /**
     * The recogniser is decoding the closing utterance.
     *
     * `stop()` is where the last words are decoded, and that can take a second
     * or two. The screen shows "Checking…" and disables Check until this falls,
     * so a tap is never mistaken for a failed grade.
     */
    val isDecoding: Boolean = false,
)

/**
 * Drives a [RecitationSession] from the Android platform.
 *
 * The split follows AGENTS.md: all rules live in `core`'s
 * [RecitationSession]; this class only supplies a clock, a recognizer, and a
 * ticking loop. Swapping Android's recognizer for something else (or moving
 * this to another platform) requires no change to the domain rules.
 */
class RecitationViewModel(
    surah: Surah,
    val recognizer: SpeechRecognizer,
    private val config: RecitationConfig = RecitationConfig(),
) : ViewModel() {

    private val session = RecitationSession(surah, config)

    private val _state = MutableStateFlow(RecitationUiState(surah = surah))
    val state: StateFlow<RecitationUiState> = _state.asStateFlow()

    private var tickJob: Job? = null
    private var alignment: SurahAlignment = session.alignment()
    /** True from the moment a Stop is requested until the tail decode settles. */
    private var stopping = false

    /**
     * Delivers a finished chunk's transcript to the main thread for grading.
     *
     * The chunked recogniser calls back on its own decode thread. The session is
     * otherwise driven by the tick loop on the main thread, and grading the same
     * session from two threads can credit an ayah twice or move the cursor
     * backwards — a race that shows up as a flickering highlight, not a crash,
     * which makes it far worse to find later.
     */
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * True while the memorisation ladder owns the turn-taking.
     *
     * Revision follows the recitation continuously and pauses at each ayah so
     * the Ustadh can comment. A lesson cannot: the learner recites one rung,
     * taps Check, and the screen decides what the round means. Letting the
     * revision loop fire here used to pause the mic mid-echo and speak a
     * "carry on from ayah..." remark that had nothing to do with the ladder.
     */
    @Volatile
    private var lessonMode = false

    fun setLessonMode(enabled: Boolean) {
        lessonMode = enabled
        if (enabled) {
            voice?.stop()
            _state.update { it.copy(ustadhSpeaking = false) }
        }
    }

    fun toggle() {
        if (stopping) return
        if (session.isPaused) resumeReciting() else if (session.isReciting) pauseReciting() else startReciting()
    }

    /**
     * Freeze for the Ustadh's review.
     *
     * The transcript, the graded ayat and the mistakes all stay exactly as they
     * were, so the teacher is commenting on a settled result rather than a live
     * one that keeps changing underneath them.
     */
    fun pauseReciting(onSettled: (() -> Unit)? = null) {
        if (stopping) return

        // Nothing is open on the engine: the caller still gets its settled
        // callback, because Check must grade what is already in the transcript
        // (including "nothing was said") instead of silently doing nothing.
        if (!session.isReciting || session.isPaused) {
            onSettled?.invoke()
            return
        }

        // A pause the learner asked for. They expect to come back to it
        // themselves, so the Ustadh's turn must not reopen the mic behind
        // their back.
        pausedAutomatically = false
        stopping = true

        // Stop the tick loop now, but leave the session un-paused until the
        // engine has decoded its closing utterance.
        //
        // Mutqin decodes the utterance that was still open when the mic stops,
        // inside stop(). Pausing first meant the transcript callback was dropped
        // by the `isPaused` guard below, and the closing ayah was graded without
        // its last words — which is exactly the hang this button used to have.
        // The decode itself is blocking (up to ~2 s), so it must not run on the
        // frame thread; that was the "AI is slow" lag on Check/Pause.
        tickJob?.cancel()
        tickJob = null
        _state.update { it.copy(isDecoding = true) }

        viewModelScope.launch {
            withContext(Dispatchers.IO) { recognizer.stop() }

            // Close out an ayah the learner finished and then stopped talking on.
            //
            // The pointer only advances when the *next* ayah starts matching, so the
            // closing ayah of a sitting was never graded: no colour, no comment, and
            // the last word appeared to hang. Pressing Pause is the learner saying
            // "that ayah is done" — and every word of it is already credited, so it
            // can be judged now.
            val finishedAyah = session.finishAyahIfComplete(session.alignment())

            session.pause()
            stopping = false
            publish()
            _state.update { it.copy(isDecoding = false) }

            // The Ustadh reviews on a manual pause too. Pausing is the learner
            // saying "I want feedback now" — staying silent would make the pause
            // button look broken, which is exactly what it did before.
            beginUstadhTurn(justGradedAyah = finishedAyah)

            // Only now does the screen grade: the tail is in the transcript and
            // the Ustadh's remark is composed, which is the order the old
            // synchronous pause produced.
            onSettled?.invoke()
        }
    }

    /** Carry on from where the pause happened, without re-grading anything. */
    fun resumeReciting() {
        if (!session.isPaused || stopping) return
        session.resume()
        _state.update { it.copy(ustadhSpeaking = false) }
        startTicking()
        // NOTE: `fresh = false`, and deliberately NOT calling recognizer.reset().
        //
        // reset() clears the recogniser's cumulative buffer, so the first
        // callback after a resume carries only the words spoken since the pause.
        // The surah aligner re-derives everything from the full transcript, so
        // losing the history made it jump forward, "complete" an ayah that had
        // already been graded, and re-trigger the Ustadh — an endless
        // pause/speak/resume cycle with audio. The cumulative contract has to
        // survive a pause, so the resume passes fresh = false.
        recognizer.start(
            onTranscript = { text ->
                if (session.isPaused) return@start
                session.onTranscriptChanged(text, SystemClock.elapsedRealtime())
                _state.update { it.copy(transcript = text) }
                // A chunk closed on a pause, so it is final: grade it now
                // rather than waiting for a debounce meant for streaming
                // revisions that this engine never sends.
                mainHandler.post { gradeFinishedChunk() }
            },
            onInterim = { text ->
                if (session.isPaused) return@start
                session.onTranscriptChanged(text, SystemClock.elapsedRealtime())
                _state.update { it.copy(transcript = text) }
                mainHandler.post { fastHighlight() }
            },
            onError = ::handleSpeechError,
            fresh = false,
        )
    }

    private fun startReciting() {
        if (!recognizer.isAvailable) {
            _state.update { it.copy(error = "No speech recognition service is available on this device.") }
            return
        }

        val now = SystemClock.elapsedRealtime()
        stopping = false
        session.start(now)
        _state.update { it.copy(error = null, mistakes = emptySet(), isDecoding = false) }

        recognizer.start(
            onTranscript = { text ->
                if (session.isPaused) return@start
                session.onTranscriptChanged(text, SystemClock.elapsedRealtime())
                _state.update { it.copy(transcript = text) }
                guardAgainstNonArabic(text)
                mainHandler.post { gradeFinishedChunk() }
            },
            // Interims only move the transcript label; grading waits for the
            // debounce so colours don't flicker on every syllable.
            onInterim = { text ->
                if (session.isPaused) return@start
                session.onTranscriptChanged(text, SystemClock.elapsedRealtime())
                _state.update { it.copy(transcript = text) }
                mainHandler.post { fastHighlight() }
            },
            onError = ::handleSpeechError,
        )

        startTicking()
    }

    /**
     * Refuse to grade a transcript the engine could not hear Arabic.
     *
     * A device with no Arabic speech model still reports itself available and
     * then returns Latin gibberish for Quranic recitation. The aligner matches
     * that against the mushaf and produces confident, authoritative nonsense —
     * which is precisely the "it colours before I read" symptom, now known to
     * have a hardware cause rather than only a logic one.
     *
     * Stops the session once rather than nagging: the state does not come back
     * until the learner installs an Arabic model or restarts.
     */
    private fun guardAgainstNonArabic(text: String) {
        if (_state.value.error != null) return
        if (!looksLikeNonArabicGibberish(text)) return

        Log.w(TAG, "transcript is not Arabic (share=${arabicLetterShare(text)}): '$text'")
        session.stop()
        tickJob?.cancel()
        tickJob = null
        recognizer.stop()
        _state.update {
            it.copy(
                isReciting = false,
                transcript = text,
                error = "This device's speech recogniser returned \"$text\" instead of " +
                    "Arabic, so it cannot hear your recitation.\n\n" +
                    "Android's Arabic speech model is not installed. Install Google's " +
                    "Arabic language pack (Settings → Apps → Google Speech Services → " +
                    "Languages), then try again.",
            )
        }
    }

    private fun stopReciting() {
        session.stop()
        tickJob?.cancel()
        tickJob = null
        recognizer.stop()
        publish()
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            while (session.isReciting && !session.isPaused) {
                val now = SystemClock.elapsedRealtime()

                // Order matters: settle first, then align exactly once, then let
                // onTick judge completion against that fresh alignment. Doing it
                // the other way round grades completion one tick late — visible
                // as a delay at the exact moment the recitation finishes.
                session.settleIfDue(now)
                alignment = session.alignment()

                // Ayah-level grading. Deliberately one ayah at a time and only
                // on evidence — see RecitationSession.gradeNextVerse for why
                // grading "whatever the pointer moved past" revealed colours
                // for ayat the learner had not reached.
                if (session.isReciting) {
                    val decision = session.gradeNextVerse(alignment)
                    if (decision is RecitationSession.GradeDecision.Graded) {
                        // Reaching the end of an ayah is the waqf: freeze, let
                        // the Ustadh speak, then reopen the mic. This is the
                        // whole loop, and it has to happen in that order or the
                        // learner talks over their own teacher.
                        onAyahGraded(decision.verseIdx)
                    }
                }

                val effects = session.onTick(now, alignment)

                session.collectMistakes(alignment)
                publish()

                var wait = config.stallCheckIntervalMillis
                for (effect in effects) {
                    when (effect) {
                        // A stall nudge is spoken Arabic over a learner who is
                        // still reciting — the interruption the Ustadh is not
                        // supposed to make. The tick loop carries on silently.
                        is RecitationEffect.Speak -> wait = config.stallCheckIntervalMillis
                        RecitationEffect.Finished -> {
                            // Finishing is one of the two moments a review is
                            // wanted, so the teacher gets the floor now.
                            recognizer.stop()
                            session.pause()
                            publish()
                            beginUstadhTurn(justGradedAyah = null)
                            tickJob = null
                        }
                    }
                }
                if (_state.value.stallPrompt) {
                    _state.update { it.copy(stallPrompt = false) }
                }
                delay(wait)
            }
            publish()
        }
    }

    /**
     * Grade the ayah whose chunk just finished, without waiting for the debounce.
     *
     * Called on the main thread for every finished chunk.
     * [RecitationSession.settleNow] commits the transcript the moment it
     * arrives, then the same one-ayah-at-a-time rule the tick loop uses decides
     * whether anything is ready — so a chunk that only finished half an ayah
     * changes nothing, and a chunk that completed one shows its result while the
     * learner is drawing breath for the next.
     */
    /**
     * Move the highlight with the voice, not with the 500ms debounce.
     *
     * Grading keeps its chunked, debounced rules; this only republishes the
     * cursor from the interim transcript. Throttled so a burst of partial
     * results cannot queue more alignment work than the screen can show; the
     * window is deliberately short, because a highlight that trails the voice by
     * a fifth of a second reads as "it is not following me".
     */
    private var lastFastHighlightAt = 0L

    private fun fastHighlight() {
        if (!session.isReciting || session.isPaused) return
        val now = SystemClock.elapsedRealtime()
        // 60 ms, not 180. The aligner is memoised and the surah is already in
        // memory, so the throttle was the largest single delay between a word
        // being recognised and its highlight moving. Sixteen frames a second is
        // still well under anything the eye can use, and it keeps a burst of
        // interim results from queueing work the learner will never see.
        if (now - lastFastHighlightAt < 60) return
        lastFastHighlightAt = now
        if (!session.settleNow()) return
        alignment = session.alignment()
        publish()
    }

    private fun gradeFinishedChunk() {
        if (!session.isReciting || session.isPaused) return
        if (!session.settleNow()) return

        alignment = session.alignment()
        val decision = session.gradeNextVerse(alignment)
        publish()
        if (decision is RecitationSession.GradeDecision.Graded) {
            onAyahGraded(decision.verseIdx)
        }
    }

    private fun publish() {
        // liveCursor=false when idle or paused: with no active recitation there is no
        // position to indicate, so everything ungraded reads as plain text.
        val display = session.displayStatuses(alignment, liveCursor = session.isReciting)
        // `realAyahOf`, not `verse.number`. The Bismillah occupies slot 0 so the
        // stored number runs exactly one ahead of the index, and `mistakes` is a
        // set of INDICES — reading `.number` here listed every skipped ayah one
        // higher than it actually was.
        val mistakeAyahs = session.mistakes
            .mapNotNull { idx -> idx.takeIf { session.surah.isBismillah(it).not() } }
            .map { session.surah.realAyahOf(it) }
            .toSet()
        _state.update {
            it.copy(
                wordStatuses = display,
                currentVerseIdx = alignment.currentVerseIdx,
                currentWordIdx = alignment.currentWordIdx,
                isReciting = session.isReciting,
                isPaused = session.isPaused,
                resumeWord = session.resumeWord(),
                resumeAyahNumber = session.resumeAyahNumber(),
                transcript = session.transcript,
                settledTranscript = session.settledTranscript,
                mistakes = mistakeAyahs,
            )
        }
    }

    private fun handleSpeechError(error: SpeechError) {
        val base = when (error.code) {
            SpeechErrorCode.INSUFFICIENT_PERMISSIONS ->
                "Microphone permission is required to recite."
            SpeechErrorCode.UNAVAILABLE ->
                "No speech recognition service is available on this device. " +
                    "Install Google's speech services and the Arabic language pack."
            SpeechErrorCode.LANGUAGE_UNAVAILABLE ->
                "Arabic is not installed as a speech-recognition language on this device. " +
                    "This is the usual cause of the mic doing nothing. Install Google's " +
                    "Arabic language pack."
            SpeechErrorCode.CANNOT_CHECK_SUPPORT ->
                "This device cannot report its speech languages, so Arabic support is unknown."
            SpeechErrorCode.AUDIO ->
                "The microphone is unavailable — another app may be using it."
            SpeechErrorCode.NETWORK ->
                "Speech recognition needs a connection. For offline use, install an " +
                    "Arabic language pack in your keyboard/voice settings."
            SpeechErrorCode.RECOGNIZER_BUSY ->
                "The recognizer is busy. Try again in a moment."
            SpeechErrorCode.CLIENT ->
                "The speech engine rejected the request (Android ERROR_CLIENT) " +
                    "and did not recover. This is an engine bug, not yours."
            else -> error.message ?: "Speech recognition failed."
        }
        // The raw number, so a user reporting a problem can give something
        // specific without needing adb attached.
        val message = error.platformCode
            ?.let { "$base\n\nAndroid error code: $it" }
            ?: base

        Log.w(TAG, "speech error ${error.code} (platform=${error.platformCode}): $base")

        // AUDIO means the microphone is gone. Retryable or not, a session left
        // ticking against a dead recogniser is a zombie: it stays "reciting",
        // the pointer never moves, and the learner is told nothing. End it and
        // say why.
        val fatal = error.code == SpeechErrorCode.AUDIO ||
            (!error.retryable && error.code != SpeechErrorCode.RECOGNIZER_BUSY)
        if (fatal) {
            session.stop()
            pausedAutomatically = false
            tickJob?.cancel()
            tickJob = null
        }
        publish()
        _state.update { it.copy(error = message) }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    /** Called by the platform layer when the Ustadh has finished their turn. */
    fun onUstadhFinished() = afterUstadhTurn()

    /**
     * Wire the phone's text-to-speech in as the Ustadh's voice.
     *
     * Passed in rather than constructed here so the ViewModel stays free of
     * Android framework types, and so tests can drive the same loop with a stub.
     */
    fun attachVoice(voice: VoicePort?) {
        this.voice = voice
    }

    /** The slice of the TTS engine the recitation loop needs. */
    interface VoicePort {
        fun speak(text: String)
        fun stop()

        /** True when this phone has no voice able to read the script. */
        val isVoiceMissing: Boolean
            get() = false
    }

    private var voice: VoicePort? = null
    private var lastUstadhTurnAt: Long = 0

    /**
     * True when the session paused itself at the end of an ayah rather than on
     * the learner's instruction.
     *
     * This is the difference between "the teacher has the floor for a moment"
     * and "I stopped, I'll come back to it". The first must hand the microphone
     * back when the teacher finishes; the second must not. Without the
     * distinction every completed ayah left the learner paused with a closed
     * mic, and the only way onward was to tap play before every single ayah.
     */
    private var pausedAutomatically = false

    private companion object {
        const val TAG = "MutqinRecite"

        /**
         * Floor on how often an **automatic** pause may fire.
         *
         * A reciting ayah takes several seconds, so this never delays a
         * genuine waqf. It exists purely so that a transient aligner glitch
         * cannot start a pause → speak → resume → pause cycle with audio. The
         * manual pause is not rate-limited; the learner asked for it.
         */
        const val MIN_MS_BETWEEN_USTADH_TURNS = 3_000L
    }

    /**
     * One completed ayah: pause, compose the remark, speak it, then resume.
     *
     * Deliberately synchronous in ordering and asynchronous in time: the mic is
     * closed *before* the voice starts, so the recogniser can never pick up the
     * Ustadh speaking and grade the teacher as the reciter.
     */
    private fun onAyahGraded(verseIdx: Int) {
        // The Ustadh reviews at the end of a sitting, or when the learner asks
        // for a pause — not at every ayah boundary. Cutting the microphone to
        // comment after each ayah interrupted a recitation that was going well,
        // which is the opposite of what a teacher in the room would do.
        Log.i(TAG, "ayah $verseIdx graded; the mic stays open")
    }

    /**
     * Compose the Ustadh's turn and speak it. Shared by auto-pause at the end
     * of an ayah and by a manual pause, so both behave identically.
     *
     * @param justGradedAyah verse index when an ayah just completed, or null for
     *   a manual pause where no new ayah boundary was crossed.
     */
    private fun beginUstadhTurn(justGradedAyah: Int?) {
        // The lesson knows which rung the learner is on and what the score
        // means; the revision composer does not. Stay silent here and let the
        // screen speak its own line through [speakCoaching].
        if (lessonMode) {
            _state.update { it.copy(isPaused = true, ustadhSpeaking = false) }
            return
        }

        val missedWords = justGradedAyah
            ?.let { verseIdx ->
                session.mistakes
                    .filter { it == verseIdx }
                    .mapNotNull { session.surah.verses.getOrNull(it) }
                    .map { it.text }
            }
            .orEmpty()

        // Ayat already flagged earlier in the run, so the Ustadh can send the
        // learner back to them. `mistakes` holds INDICES, so this converts with
        // realAyahOf and skips the Bismillah slot. Capped by the composer so the
        // list stays speakable.
        val outstanding = session.mistakes
            .filterNot { session.surah.isBismillah(it) }
            .map { session.surah.realAyahOf(it) }
            .distinct()

        val comment = UstadhComposer.compose(
            // Index, not `verse.number` — the Bismillah occupies slot 0, so
            // the stored number runs one ahead. Same off-by-one as the resume
            // hint; using it here would announce the wrong ayah.
            ayahJustGraded = justGradedAyah?.let { session.surah.realAyahOf(it) },
            // Previously hard-coded to null, which made the composer's entire
            // Tajweed branch unreachable: the Ustadh could never mention a
            // letter-level problem, only missed words and where to resume.
            // This is the only thing that feeds it.
            report = justGradedAyah?.let { session.tajweedFor(it) },
            mistakesInThisAyah = missedWords,
            resumeWord = session.resumeWord(),
            resumeAyahNumber = session.resumeAyahNumber(),
            atEndOfSurah = session.resumeWord() == null,
            previouslyMistaken = outstanding,
        )

        val engine = voice
        _state.update {
            it.copy(
                isPaused = true,
                ustadhComment = comment,
                resumeWord = comment.resumeWord,
                resumeAyahNumber = comment.resumeAyahNumber,
                ustadhVoiceMissing = engine?.isVoiceMissing == true,
            )
        }

        if (engine == null || !comment.hasSomethingToSay) {
            // Nothing to say, or no voice to say it with. Waiting on silence is
            // the worst of both worlds, so an automatic turn immediately hands
            // the mic back; a manual pause stays paused because the learner
            // asked for it.
            _state.update { it.copy(ustadhSpeaking = false) }
            resumeIfPausedAutomatically()
            return
        }

        _state.update { it.copy(ustadhSpeaking = true) }
        engine.speak(comment.speech)
    }

    /**
     * Speak one lesson-specific line.
     *
     * Used by the memorisation ladder and its revision gate after they have
     * graded a round. The generic revision commentary is suppressed in lesson
     * mode, so this is the only voice the learner hears there, and it is chosen
     * from [com.mutqin.core.hifz.LessonCoach] by stage, score and ayah.
     */
    fun speakCoaching(text: String) {
        if (text.isBlank()) return
        val engine = voice
        _state.update {
            it.copy(
                ustadhComment = UstadhComment(speech = text),
                ustadhSpeaking = engine != null,
                ustadhVoiceMissing = engine?.isVoiceMissing == true,
            )
        }
        if (engine != null) engine.speak(text)
    }

    /**
     * The Ustadh has finished (or was interrupted). Reopen the microphone.
     *
     * Also reached when the learner taps the button mid-sentence, which is how
     * they skip a remark they have heard enough of.
     */
    private fun afterUstadhTurn() {
        if (!session.isPaused) return
        _state.update { it.copy(ustadhSpeaking = false) }
        resumeIfPausedAutomatically()
    }

    /**
     * Hand the microphone back after a turn the loop itself started.
     *
     * Called from the TTS completion callback, which runs on a binder thread —
     * `session` and `_state` are safe there, and [startTicking] launches on the
     * view-model scope rather than the caller's thread.
     */
    private fun resumeIfPausedAutomatically() {
        if (!pausedAutomatically) return
        pausedAutomatically = false
        if (!session.isPaused) return
        Log.i(TAG, "Ustadh turn over; reopening the microphone")
        resumeReciting()
    }

    /** Tapping while the Ustadh talks: stop them and carry on now. */
    fun skipUstadh() {
        voice?.stop()
        _state.update { it.copy(ustadhSpeaking = false) }
        afterUstadhTurn()
    }

    /**
     * Called when the user declines the microphone permission.
     *
     * Note the recognizer must never be started in this case: some OEM engines
     * throw rather than reporting `INSUFFICIENT_PERMISSIONS`.
     */
    fun reportPermissionDenied() {
        _state.update { it.copy(isReciting = false, error = "Microphone permission is required to recite.") }
        tickJob?.cancel()
        tickJob = null
        recognizer.stop()
    }

    /**
     * Self-paced practice: the user says an ayah aloud and taps "Done".
     *
     * No microphone and no speech recognition, so nothing is *heard* and nothing
     * is graded. It exists because Arabic ASR is missing on plenty of real
     * devices and every emulator, and a memorisation app that refuses to work
     * without it is useless to those people. Position and mistake tracking still
     * work, because that logic lives in the domain and needs no audio.
     */
    fun advanceSelfPaced(surah: Surah, verseIdx: Int) {
        if (_state.value.isReciting) return
        session.reset()
        // Treat the ayah as recited cleanly by feeding the aligner the words
        // the user just said. This is deliberately NOT presented as a
        // correctness judgement anywhere in the UI.
        session.onTranscriptChanged(surah.verses[verseIdx].text, SystemClock.elapsedRealtime())
        session.settleIfDue(SystemClock.elapsedRealtime() + config.debounceMillis)
        alignment = session.alignment()
        session.collectMistakes(alignment)
        publish()
    }

    /**
     * The Ustadh screen needs to say "these rules cannot be checked" even
     * before the learner has recited anything, otherwise the honest part of the
     * report only appears after a run.
     */
    fun reportNotMeasurable(surah: Surah) {
        _state.update { it.copy(surah = surah) }
    }

    fun reset() {
        session.reset()
        // Also clear the engine's cumulative buffer. `session.reset()` alone
        // left the decoded words in place, so the next `resumeReciting()`
        // replayed the previous attempt into the fresh session and graded it
        // instantly. Only the lesson calls this, and always after a pause.
        recognizer.reset()
        alignment = session.alignment()
        _state.update { it.copy(transcript = "", settledTranscript = "") }
        publish()
    }

    override fun onCleared() {
        recognizer.release()
        super.onCleared()
    }
}
