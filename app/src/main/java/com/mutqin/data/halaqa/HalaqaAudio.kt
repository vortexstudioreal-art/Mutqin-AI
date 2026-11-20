package com.mutqin.data.halaqa

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One verse recording, as the server holds it.
 *
 * The bytes live in the private `halaqa-audio` bucket; this row is the index a
 * teacher reads. [objectPath] is never shown to a learner — it is an internal
 * address, and the app asks for a short-lived signed URL when it needs to play
 * one.
 */
data class HalaqaAudio(
    val id: String,
    val halaqahId: String,
    val sittingId: String,
    val userId: String,
    val surahId: Int,
    val ayah: Int,
    val objectPath: String,
    val durationMs: Int,
    val createdAt: String,
)

/**
 * A recording that exists only on this phone so far.
 *
 * [id] is generated on the phone and is also the file name and the last path
 * segment, which makes a retry idempotent: the same attempt writes the same
 * storage path, so a reply that was lost in flight cannot create a duplicate.
 */
data class PendingAudio(
    val id: String,
    val halaqahId: String,
    val sittingId: String,
    val surahId: Int,
    val ayah: Int,
    val durationMs: Int,
    val createdAt: Long,
    val attempts: Int = 0,
) {
    fun fileName(): String = "$id.m4a"

    fun objectPath(userId: String): String = "$userId/$halaqahId/$sittingId/$id.m4a"
}

/**
 * Records one ayah, in the clear, into the app's private files directory.
 *
 * ## Why this is not the speech recognizer
 *
 * Grading listens to the microphone through [com.mutqin.speech.MutqinSpeechRecognizer],
 * which deliberately keeps audio in memory and throws it away. This recorder is
 * the opposite: the learner is deliberately sending a recitation to a person,
 * and the file must survive an app restart so an offline upload can happen
 * later. Keeping them separate means adding "send to teacher" did not change how
 * grading handles anyone's voice.
 *
 * The source is `VOICE_RECOGNITION`, the same one the grader uses, because the
 * platform's noise suppression for phone calls flattens the madd a teacher is
 * listening for.
 */
class VerseRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    val isRecording: Boolean get() = recorder != null

    data class Recording(val file: File, val durationMs: Int)

    fun start(): Boolean {
        if (recorder != null) return false
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val target = File(dir, "rec-${System.currentTimeMillis()}.m4a")
        val machine = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
        } catch (e: Throwable) {
            return false
        }
        return try {
            machine.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            machine.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            machine.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            machine.setAudioChannels(1)
            machine.setAudioSamplingRate(44_100)
            machine.setAudioEncodingBitRate(64_000)
            machine.setOutputFile(target.absolutePath)
            machine.prepare()
            machine.start()
            recorder = machine
            file = target
            startedAt = SystemClock.elapsedRealtime()
            true
        } catch (e: Throwable) {
            runCatching { machine.release() }
            target.delete()
            false
        }
    }

    /** Stop and keep the file, or null if nothing usable was recorded. */
    fun stop(): Recording? {
        val machine = recorder ?: return null
        val target = file
        val duration = (SystemClock.elapsedRealtime() - startedAt).toInt()
        recorder = null
        file = null
        return try {
            machine.stop()
            machine.release()
            if (target == null || !target.exists() || target.length() < 1_024L) {
                target?.delete()
                null
            } else if (duration < 500) {
                // A tap, not a recitation. Keeping it would put a 200 ms blip in
                // front of a teacher and fail the server's own length check.
                target.delete()
                null
            } else {
                Recording(target, duration)
            }
        } catch (e: Throwable) {
            // `stop()` throws when nothing was captured; that is not an error
            // worth surfacing, it is a tap that did not become a recitation.
            runCatching { machine.release() }
            target?.delete()
            null
        }
    }

    /** Stop and delete, for "record again". */
    fun cancel() {
        val machine = recorder
        val target = file
        recorder = null
        file = null
        runCatching { machine?.stop() }
        runCatching { machine?.release() }
        target?.delete()
    }

    private companion object {
        const val DIR = "halaqa-audio"
    }
}

/**
 * Recordings waiting for a connection, and the owner-scoped queue around them.
 *
 * Same shape as [HalaqaSync] on purpose: the device owns the result, the server
 * catches up, and signing out drops what the account that left had not sent.
 *
 * ## What is deleted, and when
 *
 * The local file is removed only after the server has both the object and the
 * row. A half-successful send (object stored, insert failed) retries with the
 * same path, so the second attempt overwrites nothing and finishes the job. If
 * the learner signs out first, the files go with the queue: they belong to an
 * account that is no longer signed in on this phone.
 */
object HalaqaAudioQueue {

    private const val PREFS = "mutqin.halaqa.audio"
    private const val KEY_OWNER = "owner"
    private const val KEY_PENDING = "pending"
    private const val MAX_PENDING = 40
    private const val MAX_ATTEMPTS = 10
    private const val DIR = "halaqa-audio"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Mutex()
    private val fileLock = Any()
    private val running = AtomicBoolean(false)

    /** Save a finished recording and try to send it straight away. */
    fun enqueue(context: Context, entry: PendingAudio) {
        val uid = HalaqaSession.get(context).user?.id ?: run {
            deleteFile(context, entry)
            return
        }
        val prefs = prefs(context)
        var dropped: List<PendingAudio> = emptyList()
        synchronized(fileLock) {
            claim(prefs, uid)
            val current = read(prefs)
            val next = (current + entry).takeLast(MAX_PENDING)
            val kept = next.mapTo(mutableSetOf()) { it.id }
            dropped = current.filterNot { it.id in kept }
            write(prefs, next)
        }
        // The queue is capped, so an old file must go when its entry is pushed
        // out. Otherwise the cap bounds the index but not the disk.
        dropped.forEach { deleteFile(context, it) }
        flush(context)
        // The immediate flush only works if there is a connection. WorkManager
        // holds the same queue for the reconnect, including after the app is
        // closed.
        HalaqaUploads.schedule(context)
    }

    fun pending(context: Context): List<PendingAudio> {
        val uid = HalaqaSession.get(context).user?.id ?: return emptyList()
        val prefs = prefs(context)
        return synchronized(fileLock) {
            claim(prefs, uid)
            read(prefs)
        }
    }

    fun count(context: Context): Int = pending(context).size

    /** Push in the background; safe to call on every screen open. */
    fun flush(context: Context) {
        val app = context.applicationContext
        scope.launch {
            if (!running.compareAndSet(false, true)) return@launch
            try {
                flushNow(app)
            } finally {
                running.set(false)
            }
        }
    }

    /**
     * Send what can be sent, in order.
     *
     * @return how many recordings reached the server on this pass.
     */
    suspend fun flushNow(context: Context): Int {
        val session = HalaqaSession.get(context)
        val uid = session.user?.id ?: return 0

        // Being offline is not a failed attempt. Counting it as one would burn
        // through MAX_ATTEMPTS while the learner is on a plane and delete the
        // recordings before the connection they were waiting for arrives.
        if (!context.isOnline()) return 0

        val prefs = prefs(context)

        return queueLock.withLock {
            val snapshot = synchronized(fileLock) {
                claim(prefs, uid)
                read(prefs)
            }
            if (snapshot.isEmpty()) return@withLock 0

            val api = HalaqaApi(session)
            var uploaded = 0
            val done = mutableSetOf<String>()
            val updated = mutableMapOf<String, PendingAudio>()

            for (entry in snapshot) {
                val file = File(File(context.filesDir, DIR), entry.fileName())
                if (!file.exists()) {
                    // The file is gone; the row can never be written. Drop it
                    // rather than retrying a send that has nothing to send.
                    done += entry.id
                    continue
                }
                val ok = try {
                    api.uploadAudio(entry, file, uid)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
                if (ok) {
                    file.delete()
                    done += entry.id
                    uploaded++
                } else {
                    val attempts = entry.attempts + 1
                    if (attempts >= MAX_ATTEMPTS) {
                        done += entry.id
                        file.delete()
                    } else {
                        updated[entry.id] = entry.copy(attempts = attempts)
                    }
                }
            }

            synchronized(fileLock) {
                val next = read(prefs).mapNotNull { entry ->
                    when {
                        entry.id in done -> null
                        else -> updated[entry.id] ?: entry
                    }
                }
                write(prefs, next)
            }
            uploaded
        }
    }

    /**
     * Drop everything for the signed-out account.
     *
     * The files go too: they are recordings of a person who is no longer signed
     * in on this phone, and leaving them behind would be a recording nobody can
     * see, delete or explain.
     */
    fun clear(context: Context) {
        val prefs = prefs(context)
        val entries = synchronized(fileLock) {
            val current = read(prefs)
            prefs.edit().clear().apply()
            current
        }
        entries.forEach { deleteFile(context, it) }
        HalaqaUploads.cancel(context)
    }

    fun deleteFile(context: Context, entry: PendingAudio) {
        File(File(context.filesDir, DIR), entry.fileName()).delete()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun claim(prefs: android.content.SharedPreferences, userId: String) {
        if (prefs.getString(KEY_OWNER, null) == userId) return
        prefs.edit().clear().putString(KEY_OWNER, userId).apply()
    }

    private fun read(prefs: android.content.SharedPreferences): List<PendingAudio> {
        val raw = prefs.getString(KEY_PENDING, null) ?: return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val row = array.optJSONObject(i) ?: return@mapNotNull null
                val id = row.optString("id").takeIf { it.length in 8..64 }
                    ?: return@mapNotNull null
                val circle = row.optString("circle").takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val sitting = row.optString("sitting").takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val surah = row.optInt("surah", 0)
                val ayah = row.optInt("ayah", 0)
                if (surah !in 1..114 || ayah !in 1..286) return@mapNotNull null
                PendingAudio(
                    id = id,
                    halaqahId = circle,
                    sittingId = sitting,
                    surahId = surah,
                    ayah = ayah,
                    durationMs = row.optInt("duration", 0).coerceIn(0, 600_000),
                    createdAt = row.optLong("created", 0L),
                    attempts = row.optInt("attempts", 0),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun write(prefs: android.content.SharedPreferences, entries: List<PendingAudio>) {
        val array = org.json.JSONArray()
        entries.forEach { entry ->
            array.put(
                org.json.JSONObject()
                    .put("id", entry.id)
                    .put("circle", entry.halaqahId)
                    .put("sitting", entry.sittingId)
                    .put("surah", entry.surahId)
                    .put("ayah", entry.ayah)
                    .put("duration", entry.durationMs)
                    .put("created", entry.createdAt)
                    .put("attempts", entry.attempts),
            )
        }
        prefs.edit().putString(KEY_PENDING, array.toString()).apply()
    }
}
