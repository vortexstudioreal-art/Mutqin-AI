package com.mutqin.speech

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import com.mutqin.core.recite.SpeechError
import com.mutqin.core.recite.SpeechErrorCode
import com.mutqin.core.recite.SpeechRecognizer as SpeechRecognizerContract
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Mutqin AI: offline Arabic recognition with the app's own Quran-tuned model.
 *
 * ## Why this engine
 *
 * Android's built-in recogniser needs an Arabic language pack that most phones
 * do not ship. It reports itself available anyway and returns Latin gibberish
 * for Quranic recitation, which the aligner then grades with total confidence
 * against the mushaf. Nothing in the aligner can fix that: the engine has to
 * actually hear Arabic.
 *
 * This recognises with Whisper Tiny fine-tuned by Tarteel AI on Quranic
 * recitation, exported to sherpa-onnx and quantised to int8 (~99 MB, Apache-2.0).
 * It carries its own Arabic and runs entirely on the device.
 *
 * ## Segmentation
 *
 * Whisper is an *offline* recogniser: it decodes a complete utterance, not a
 * stream, and sherpa caps a decode at 30 s. A learner reciting a surah may run
 * for minutes, so the microphone is cut into utterances here:
 *
 * - a segment closes after ~0.55 s of silence following real speech;
 * - a segment is force-closed at 8 s, snapped back to the quietest 100 ms inside
 *   the last 3 s so the cut lands between words rather than inside one;
 * - silence before any speech is discarded rather than decoded, because Whisper
 *   hallucinates text when handed a quiet room.
 *
 * The 8 s cap is not about sherpa's 30 s limit — it is about this model. It was
 * fine-tuned on single ayat and decodes **one ayah per window**: handed two, it
 * returns only the second one, or loops on a stock phrase. Measured on 46 s of
 * continuous Al-Fatiha, one 25 s segment recovered 34.5% of the words; 8 s
 * segments recovered 79.3%. A cap that is too short is also wrong (4 s segments
 * scored 51.7%) because there is not enough context left to decode a word.
 *
 * Closing a segment is **not** stopping the microphone. The assistant contract
 * forbids auto-stopping: only the learner's Pause/Stop closes the mic. A closed
 * segment is simply decoded and appended while capture continues.
 *
 * ## No partials
 *
 * Text appears when a segment closes, not while it is being spoken. Whisper
 * cannot emit partials, and faking them would mean colouring words the decoder
 * has not committed to yet — the exact "it colours before I read" failure this
 * engine exists to end.
 */
class MutqinSpeechRecognizer(
    private val context: Context,
) : SpeechRecognizerContract, CapturingRecognizer {

    private var record: AudioRecord? = null
    private var capture: Thread? = null

    /** The AAC mirror of the microphone, when a halaqa take is being recorded. */
    @Volatile
    private var audioCapture: AacFileWriter? = null

    @Volatile
    private var listening = false

    /** Committed text from closed segments, in order. */
    private val committed = StringBuilder()

    /** Bumped when a session is abandoned, so late decodes cannot leak into it. */
    @Volatile
    private var generation = 0

    private var onTranscript: ((String) -> Unit)? = null
    private var onInterim: ((String) -> Unit)? = null
    private var onError: ((SpeechError) -> Unit)? = null

    /** Utterance being captured. Touched only by the capture thread and stop(). */
    private val pending = SampleBuffer()

    private val decodeQueue = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, DECODE_THREAD).apply {
            isDaemon = true
            decodeThread = this
        }
    }

    /**
     * Whether the engine can run at all.
     *
     * Deliberately **not** gated on `RECORD_AUDIO`: the permission is requested
     * by the UI on the first mic tap, and reporting the engine unavailable
     * before that prompt meant a fresh install hid the microphone and the
     * learner could never trigger the request. Model presence is the real
     * question here; access to the microphone is a separate gate, and
     * [start] reports a refusal if the system denies it.
     */
    override val isAvailable: Boolean
        get() = MutqinModel.isInstalled(context)

    // --- halaqa take ---------------------------------------------------------

    override fun beginCapture(target: File): Boolean {
        cancelCapture()
        val writer = AacFileWriter(target)
        if (!writer.start()) return false
        audioCapture = writer
        return true
    }

    override fun endCapture(): Int {
        val writer = audioCapture ?: return 0
        audioCapture = null
        return writer.finish()
    }

    override fun cancelCapture() {
        val writer = audioCapture ?: return
        audioCapture = null
        writer.cancel()
    }

    override val isListening: Boolean
        get() = listening

    /**
     * Warm the model before the learner taps the mic.
     *
     * Loading reads 99 MB of ONNX and builds onnxruntime sessions — a second or
     * two. Doing that on the first tap made the button look dead, so the engine
     * selector calls this as soon as a recitation screen opens. Safe to call
     * repeatedly and safe on the main thread: the work goes to a background
     * thread.
     */
    fun preload() {
        warmUp(context)
    }

    override fun start(
        onTranscript: (String) -> Unit,
        onInterim: (String) -> Unit,
        onError: (SpeechError) -> Unit,
        fresh: Boolean,
    ) {
        this.onTranscript = onTranscript
        this.onInterim = onInterim
        this.onError = onError

        if (!MutqinModel.isInstalled(context)) {
            Log.w(TAG, "start() with no model installed")
            onError(
                SpeechError(
                    SpeechErrorCode.UNAVAILABLE,
                    "Mutqin AI's Arabic model is not downloaded yet. Set it up once in Settings.",
                ),
            )
            return
        }

        // `fresh = false` on resume is deliberate: the surah aligner re-derives
        // everything from the full transcript, so the history has to survive a
        // pause. Clearing it made the aligner jump forward and re-grade.
        if (fresh) {
            committed.setLength(0)
            pending.clear()
        }
        if (listening) return
        listening = true

        // Open the microphone *first*, then load the model if it is still
        // cold. Waiting for 99 MB of ONNX before capturing was the "AI is
        // slow" tap: the learner started reciting into a closed mic and the
        // first words were simply gone. Capture now, queue the audio, and let
        // the first decode wait for the model instead of dropping what was said.
        openMicrophone()
        if (!listening) return

        if (sharedRecognizer != null) return

        Thread({
            try {
                loadShared(context)
                Log.i(TAG, "model ready; buffered speech can decode")
            } catch (e: Throwable) {
                Log.e(TAG, "model load failed", e)
                MutqinStatus.error = e.message ?: e.javaClass.simpleName
                MutqinStatus.line = "Could not load the model"
                fail(e.message ?: "Mutqin AI failed to start.")
            }
        }, "mutqin-ai-load").apply {
            isDaemon = true
            start()
        }
    }

    private fun openMicrophone() {
        try {
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuffer <= 0) {
                fail("This device cannot record 16 kHz mono audio.")
                return
            }

            val audioRecord = AudioRecord(
                // VOICE_RECOGNITION disables the aggressive AGC and noise
                // suppression meant for phone calls, which mangle recitation.
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, CHUNK_SAMPLES * 4),
            )
            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                audioRecord.release()
                fail("Could not open the microphone.")
                return
            }
            record = audioRecord
            audioRecord.startRecording()
            capture = Thread({ pump(audioRecord) }, "mutqin-ai-capture").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "listening (model=${MutqinModel.TOTAL_MB}MB, threads=$THREADS)")
        } catch (e: Throwable) {
            Log.e(TAG, "start failed", e)
            fail(e.message ?: "Mutqin AI failed to start.")
        }
    }

    /**
     * Read the microphone, cut utterances, hand each to the decoder.
     *
     * Runs until the learner presses Pause/Stop. Silence *closes a segment*; it
     * never closes the microphone.
     */
    private fun pump(audio: AudioRecord) {
        val buffer = ShortArray(CHUNK_SAMPLES)
        var speechMs = 0
        var silenceMs = 0
        var peak = 0
        var lastLevelLog = 0L

        try {
            while (listening) {
                val read = audio.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                // Tee the same samples the model hears into the take, before
                // segmentation moves them out of `pending`.
                audioCapture?.feed(buffer, read)

                var chunkPeak = 0
                for (i in 0 until read) {
                    val value = kotlin.math.abs(buffer[i].toInt())
                    if (value > chunkPeak) chunkPeak = value
                }
                if (chunkPeak > peak) peak = chunkPeak

                pending.add(buffer, read)

                val chunkMs = read * 1000 / SAMPLE_RATE
                if (chunkPeak >= SPEECH_PEAK) {
                    speechMs += chunkMs
                    silenceMs = 0
                } else if (speechMs > 0) {
                    silenceMs += chunkMs
                }

                // A quiet room must not accumulate minutes of zeros: Whisper
                // hallucinates fluent Quranic text from silence.
                if (speechMs < MIN_SPEECH_MS && pending.size > SAMPLE_RATE * 3) {
                    pending.clear()
                }

                val close = (speechMs >= MIN_SPEECH_MS && silenceMs >= SILENCE_CLOSE_MS) ||
                    pending.size >= MAX_SEGMENT_SAMPLES

                if (close) {
                    val cut = if (pending.size >= MAX_SEGMENT_SAMPLES) {
                        pending.quietestCutIndex(minCut = SNAP_MIN_SAMPLES)
                    } else {
                        pending.size
                    }
                    // A cut before the end leaves audio behind: the learner is
                    // still mid-ayah, so the remainder must stay in the buffer
                    // and be judged on its own instead of being dropped or
                    // decoding with the next utterance's silence counters.
                    val samples = pending.take(cut)
                    val leftoverMs = pending.size * 1000 / SAMPLE_RATE
                    val hadSpeech = speechMs >= MIN_SPEECH_MS
                    if (pending.size > 0) {
                        val leftoverPeak = pending.peak()
                        speechMs = if (leftoverPeak >= SPEECH_PEAK) leftoverMs else 0
                        silenceMs = 0
                    } else {
                        speechMs = 0
                        silenceMs = 0
                    }
                    if (hadSpeech) {
                        submit(samples)
                    }
                }

                // A peak of 0 means the microphone is delivering digital silence:
                // the learner can recite perfectly and the model still has
                // nothing to hear. Logging the level separates that from a
                // broken model.
                val now = System.currentTimeMillis()
                if (now - lastLevelLog > 2000) {
                    MutqinStatus.lastPeak = peak
                    Log.i(
                        TAG,
                        "mic peak=$peak ${if (peak == 0) "(SILENT - no audio arriving)" else ""}",
                    )
                    lastLevelLog = now
                    peak = 0
                }
            }

            Log.i(TAG, "capture stopped")
        } catch (e: Throwable) {
            Log.e(TAG, "capture loop failed", e)
            fail(e.message ?: "Recording stopped unexpectedly.")
        }
    }

    /** Queue a completed utterance for decoding. */
    private fun submit(samples: FloatArray) {
        val gen = generation
        val task = Runnable { decode(samples, gen) }
        if (Thread.currentThread() === decodeThread) {
            // Only happens when stop() is reached from inside a decode callback.
            task.run()
            return
        }
        try {
            decodeQueue.execute(task)
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            Log.w(TAG, "decode after release; dropping segment", e)
        }
    }

    private fun decode(samples: FloatArray, gen: Int) {
        if (gen != generation) {
            Log.i(TAG, "dropping segment from an abandoned session")
            return
        }
        // The microphone now opens before the model is ready. This is the
        // thread that waits for it: the first segment is held here for as long
        // as loading takes (usually 1–2 s) and then decoded, instead of being
        // thrown away because `sharedRecognizer` was still null.
        val recognizer = sharedRecognizer ?: try {
            loadShared(context)
        } catch (e: Throwable) {
            Log.e(TAG, "model load failed while decoding", e)
            fail(e.message ?: "Mutqin AI could not load its model.")
            return
        }
        val startedAt = SystemClock.elapsedRealtime()
        try {
            val stream = recognizer.createStream()
            val text = try {
                stream.acceptWaveform(samples, SAMPLE_RATE)
                recognizer.decode(stream)
                recognizer.getResult(stream).text.trim()
            } finally {
                stream.release()
            }
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            Log.i(
                TAG,
                "decoded ${samples.size / SAMPLE_RATE.toFloat()}s in ${elapsed}ms: '$text'",
            )

            if (gen != generation) {
                Log.i(TAG, "dropping transcript from an abandoned session")
                return
            }

            if (text.isBlank()) {
                MutqinStatus.line = "Heard audio, but no words (${elapsed}ms)"
                return
            }

            MutqinStatus.lastHeard = text
            MutqinStatus.segments += 1
            MutqinStatus.line = "Decoded ${MutqinStatus.segments} segment(s), last ${elapsed}ms"

            if (committed.isNotEmpty()) committed.append(' ')
            committed.append(text)
            onTranscript?.invoke(committed.toString())
        } catch (e: Throwable) {
            Log.e(TAG, "decode failed", e)
            fail(e.message ?: "Mutqin AI could not decode that.")
        }
    }

    private fun fail(message: String) {
        listening = false
        stopCapture()
        onError?.invoke(SpeechError(SpeechErrorCode.AUDIO, message, retryable = true))
    }

    override fun stop() {
        if (!listening) return
        listening = false
        stopCapture()

        // Flush the utterance that was still open when the learner stopped.
        //
        // Without this, the last thing said before pressing Pause was never
        // decoded — and because grading happens on stop, the closing ayah was
        // graded without its final words. Short tails (the normal case) are
        // decoded inline; a long continuous segment is handed to the queue so
        // the tap cannot become an ANR.
        val tail = pending.take()
        if (tail.size >= SAMPLE_RATE * MIN_SPEECH_MS / 1000) {
            if (tail.size <= FLUSH_INLINE_SAMPLES) {
                decode(tail, generation)
            } else {
                submit(tail)
            }
        }
        awaitDecode()
    }

    /** Wait for queued decodes so grading sees everything that was said. */
    private fun awaitDecode() {
        if (Thread.currentThread() === decodeThread) return
        try {
            decodeQueue.submit {}.get(2, TimeUnit.SECONDS)
        } catch (e: CancellationException) {
            // The decode queue was shut down by release(); nothing to wait for.
        } catch (e: Exception) {
            Log.w(TAG, "decode still running after stop: ${e.message}")
        }
    }

    private fun stopCapture() {
        val thread = capture
        capture = null
        thread?.interrupt()
        try {
            record?.stop()
        } catch (_: IllegalStateException) {
            // Already stopped.
        }
        record?.release()
        record = null
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(500)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    override fun reset() {
        committed.setLength(0)
        pending.clear()
    }

    override fun release() {
        cancelCapture()
        stop()
        generation++
        // The model is shared for the life of the process; only this session's
        // microphone and queue belong to this instance.
        decodeQueue.shutdownNow()
        onTranscript = null
        onInterim = null
        onError = null
        pending.clear()
    }

    /**
     * Growable mono float buffer.
     *
     * Not `ArrayList<Float>`: an 8 s segment is 128,000 boxed floats, which is
     * ~3 MB of objects for 0.5 MB of audio, and the boxing shows up as stutter
     * on the capture thread.
     */
    private class SampleBuffer(initialCapacity: Int = SAMPLE_RATE * 4) {
        private var data = FloatArray(initialCapacity)
        var size = 0
            private set

        fun add(source: ShortArray, count: Int) {
            if (size + count > data.size) {
                var capacity = data.size
                while (capacity < size + count) capacity *= 2
                data = data.copyOf(capacity)
            }
            for (i in 0 until count) {
                data[size++] = source[i] / 32768f
            }
        }

        /**
         * Remove and return the first [count] samples, keeping the rest.
         *
         * Used to cut an 8 s segment without throwing away the word that
         * straddles the cut.
         */
        fun take(count: Int = size): FloatArray {
            val n = count.coerceIn(0, size)
            val out = data.copyOf(n)
            if (n < size) {
                System.arraycopy(data, n, data, 0, size - n)
            }
            size -= n
            return out
        }

        /** Largest absolute sample, for deciding whether the buffer holds speech. */
        fun peak(): Int {
            var max = 0
            for (i in 0 until size) {
                val value = kotlin.math.abs(data[i]).toInt()
                if (value > max) max = value
            }
            return max
        }

        /**
         * Offset of the quietest 100 ms frame at or after [minCut].
         *
         * Cutting a recitation at a fixed 8 s boundary slices a word roughly half
         * the time, and a half word decodes as a wrong word, which grades as a
         * miss. Inter-word gaps are always quieter than a vowel, so the quietest
         * frame in the trailing window is almost always a gap. Falls back to the
         * end of the buffer when the whole window is speech.
         */
        fun quietestCutIndex(minCut: Int, frame: Int = CHUNK_SAMPLES): Int {
            val from = minCut.coerceIn(0, size)
            if (size - from < frame * 2) return size
            var bestIndex = size
            var bestEnergy = Double.MAX_VALUE
            var offset = from
            while (offset + frame <= size) {
                var sum = 0.0
                for (i in offset until offset + frame) {
                    sum += kotlin.math.abs(data[i]).toDouble()
                }
                if (sum < bestEnergy) {
                    bestEnergy = sum
                    bestIndex = offset
                }
                offset += frame
            }
            // Never cut so early that the segment carries too little speech to
            // decode: Whisper degrades below ~5 s.
            return if (bestIndex < minCut) size else bestIndex
        }

        fun clear() {
            size = 0
        }
    }

    internal companion object {
        const val TAG = "MutqinAI"

        /** Name of the decode thread, used to avoid waiting on itself. */
        const val DECODE_THREAD = "mutqin-ai-decode"

        /** Whisper's front-end. */
        const val SAMPLE_RATE = 16_000
        const val FEATURE_DIM = 80

        /** 100 ms at 16 kHz, so segment math is in whole milliseconds. */
        const val CHUNK_SAMPLES = 1_600

        /**
         * Sample value (~0.9% of full scale) above which a chunk counts as speech.
         *
         * 500 was high enough that a soft voice or a phone held at arm's length
         * never tripped the segmenter: the learner could recite correctly and
         * the screen stayed silent. 300 still sits above the noise floor of a
         * quiet room but catches a normal speaking voice.
         */
        const val SPEECH_PEAK = 300

        /**
         * Air between words is shorter than this; between ayat it is longer.
         *
         * This silence is paid before every decode, so it is the largest fixed
         * latency in the loop. The brief asks for a chunk boundary at 400 ms
         * between ayat: long enough that a breath inside an ayah does not split
         * it, short enough that the next ayah starts decoding while the learner
         * is still drawing breath for the one after it.
         */
        const val SILENCE_CLOSE_MS = 400
        const val MIN_SPEECH_MS = 250

        /**
         * Longest utterance handed to a single decode.
         *
         * This model decodes one ayah per window, so a segment covering two ayat
         * loses one of them. 8 s is long enough for context and short enough
         * that verse boundaries usually land between segments. Measured, not
         * guessed: see the class comment.
         */
        const val MAX_SEGMENT_SAMPLES = SAMPLE_RATE * 8

        /** The cut searches the last 3 s of an 8 s segment for a gap. */
        const val SNAP_MIN_SAMPLES = SAMPLE_RATE * 5

        /** Up to 8 s may be decoded on the stopping thread before we queue it. */
        const val FLUSH_INLINE_SAMPLES = SAMPLE_RATE * 8

        /**
         * ONNX intra-op threads. Whisper-tiny int8 scales until the big cores
         * are busy; 4 was leaving two cores idle on most phones. The cap stays
         * at 6 so a small battery-saver cluster is not oversubscribed.
         */
        val THREADS: Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)

        /** Guards construction of [sharedRecognizer]. */
        val modelLock = Any()

        /** One read-only model per process; it is ~99 MB and read-only. */
        @Volatile
        var sharedRecognizer: OfflineRecognizer? = null

        @Volatile
        var loading = false

        @Volatile
        var decodeThread: Thread? = null

        /**
         * Load the model while the learner is still reading the home screen.
         *
         * The first tap used to pay for a 99 MB read and two ONNX sessions.
         * Starting it at app open moves that cost off the critical path; if the
         * learner opens a lesson immediately, the same load is already in
         * flight and [loadShared] joins it.
         */
        fun warmUp(context: Context) {
            if (!MutqinModel.isInstalled(context)) return
            if (sharedRecognizer != null) return
            synchronized(modelLock) {
                if (sharedRecognizer != null || loading) return
                loading = true
            }
            Thread({
                try {
                    loadShared(context)
                    Log.i(TAG, "model warmed up")
                } catch (e: Throwable) {
                    Log.w(TAG, "warm-up failed", e)
                    MutqinStatus.error = e.message ?: e.javaClass.simpleName
                    MutqinStatus.line = "Could not load the model"
                } finally {
                    loading = false
                }
            }, "mutqin-ai-load").apply {
                isDaemon = true
                start()
            }
        }

        /**
         * Build the shared recogniser, joining an in-flight load.
         *
         * The file constructor is deliberate. `OfflineRecognizer(assets, config)`
         * routes to sherpa's `newFromAsset`, which reads through
         * `AAssetManager_open`. Our model is downloaded to `filesDir/mutqin-ai`,
         * not bundled in `assets/`, so handing it an absolute path would fail
         * inside native code and the first `createStream()` would be a SIGSEGV.
         */
        fun loadShared(context: Context): OfflineRecognizer = synchronized(modelLock) {
            sharedRecognizer ?: run {
                MutqinStatus.line = "Loading model…"
                val startedAt = SystemClock.elapsedRealtime()

                MutqinStatus.error = null
                val recognizer = OfflineRecognizer(config = config(context))
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                Log.i(TAG, "Mutqin AI ready in ${elapsed}ms")
                MutqinStatus.line = "Ready (${elapsed}ms)"
                MutqinStatus.ready = true
                MutqinStatus.decoder = "whisper-tiny-ar-quran int8"
                sharedRecognizer = recognizer
                recognizer
            }
        }

        private fun config(context: Context): OfflineRecognizerConfig = OfflineRecognizerConfig(
            // Whisper's mel front-end: 16 kHz, 80 bins. Anything else silently
            // produces text that looks Arabic but matches nothing.
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = FEATURE_DIM),
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = MutqinModel.encoderPath(context),
                    decoder = MutqinModel.decoderPath(context),
                    language = "ar",
                    task = "transcribe",
                    // Whisper truncates the final word on a tightly-cut segment
                    // unless a little silence trails it. 50 frames = 0.5 s.
                    tailPaddings = 50,
                ),
                tokens = MutqinModel.tokensPath(context),
                numThreads = THREADS,
                debug = false,
                provider = "cpu",
                modelType = "whisper",
            ),
            decodingMethod = "greedy_search",
        )
    }
}

/**
 * Live status of Mutqin AI, for the Speech Engine diagnostics card.
 *
 * A plain mutable object rather than Compose state: the recogniser lives in a
 * ViewModel that may be gone by the time Settings is opened, and the speech
 * layer must not depend on the UI toolkit to report what it is doing.
 */
object MutqinStatus {
    @Volatile var line: String = "Not started"
    @Volatile var ready: Boolean = false
    @Volatile var lastHeard: String = ""
    @Volatile var lastPeak: Int = 0
    @Volatile var segments: Int = 0

    /**
     * Why the engine could not start, if it could not.
     *
     * Kept visible in the Speech Engine screen. Without it a failed native load
     * looked like a microphone that simply never heard anything.
     */
    @Volatile var error: String? = null

    /** Short description of the loaded model. */
    @Volatile var decoder: String = "-"
}
