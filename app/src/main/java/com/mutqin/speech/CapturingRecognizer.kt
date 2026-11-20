package com.mutqin.speech

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/**
 * A recogniser that can also keep the audio it is already listening to.
 *
 * Grading deliberately throws speech away; a halaqa recording deliberately does
 * not. Opening a second microphone for the file is not possible — Android gives
 * one capture stream at a time — so the recorder tees the recogniser's own PCM
 * into an AAC file. The teacher hears exactly what the grader heard, and the
 * gold follow-along stays live.
 */
interface CapturingRecognizer {
    /** Start writing [target]. Returns false when the encoder cannot open. */
    fun beginCapture(target: File): Boolean

    /** Close the file and return its length in milliseconds, or 0. */
    fun endCapture(): Int

    /** Close and delete a take the learner abandoned. */
    fun cancelCapture()
}

/**
 * PCM (16 kHz mono) to AAC-in-MP4, written while capture runs.
 *
 * The encoder is fed on the capture thread with the same 100 ms chunks the
 * recogniser reads. Writing a WAV first and converting later would either hold
 * minutes of audio in memory or add a silent delay after Stop; this writes the
 * file the backend already knows how to store (`audio/mp4`, `.m4a`).
 */
internal class AacFileWriter(private val target: File) {

    private var encoder: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var track = -1
    private var muxing = false
    private val info = MediaCodec.BufferInfo()
    private var ptsUs = 0L
    private var samples = 0L
    private var failed = false

    fun start(): Boolean {
        if (encoder != null) return true
        return try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                SAMPLE_RATE,
                1,
            ).apply {
                setInteger(
                    MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            encoder = codec
            muxer = MediaMuxer(target.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            true
        } catch (e: Throwable) {
            release()
            target.delete()
            false
        }
    }

    /** Feed one captured chunk. Called on the recogniser's capture thread. */
    @Synchronized
    fun feed(pcm: ShortArray, length: Int) {
        val codec = encoder ?: return
        if (failed || length <= 0) return
        try {
            val bytes = ByteArray(length * 2)
            for (i in 0 until length) {
                val value = pcm[i].toInt()
                bytes[i * 2] = (value and 0xFF).toByte()
                bytes[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
            }
            var offset = 0
            while (offset < bytes.size) {
                val index = codec.dequeueInputBuffer(10_000)
                if (index < 0) break
                val input = codec.getInputBuffer(index) ?: break
                input.clear()
                val take = minOf(input.remaining(), bytes.size - offset)
                input.put(bytes, offset, take)
                codec.queueInputBuffer(index, 0, take, ptsUs, 0)
                val fed = take / 2
                ptsUs += fed * 1_000_000L / SAMPLE_RATE
                samples += fed
                offset += take
                drain(codec, end = false)
            }
        } catch (e: Throwable) {
            // A recording failure must never take the microphone down with it:
            // the learner can still be graded, even if the file is lost.
            failed = true
        }
    }

    /** Finish the file. Safe to call twice; returns the duration in ms. */
    @Synchronized
    fun finish(): Int {
        val codec = encoder ?: return 0
        val duration = (samples * 1000L / SAMPLE_RATE).toInt()
        try {
            val index = codec.dequeueInputBuffer(20_000)
            if (index >= 0) {
                codec.queueInputBuffer(
                    index,
                    0,
                    0,
                    ptsUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                )
            }
            drain(codec, end = true)
        } catch (_: Throwable) {
            // Keep whatever was written; the caller checks the file.
        }
        release()
        val ok = target.exists() && target.length() > 1_024L && !failed
        return if (ok) duration else 0
    }

    /** Stop and delete. */
    fun cancel() {
        release()
        target.delete()
    }

    private fun drain(codec: MediaCodec, end: Boolean) {
        val deadline = System.currentTimeMillis() + 3_000
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (end) 20_000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!end || System.currentTimeMillis() > deadline) return
                }

                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxing) {
                        val format = codec.outputFormat
                        track = muxer?.addTrack(format) ?: -1
                        if (track >= 0) {
                            muxer?.start()
                            muxing = true
                        }
                    }
                }

                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    val isConfig =
                        info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (buffer != null && info.size > 0 && muxing && !isConfig) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        try {
                            muxer?.writeSampleData(track, buffer, info)
                        } catch (_: Throwable) {
                            failed = true
                        }
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private fun release() {
        encoder?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        encoder = null
        if (muxing) runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        muxer = null
        muxing = false
        track = -1
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val BIT_RATE = 32_000
        const val MAX_INPUT = 16_384
    }
}
