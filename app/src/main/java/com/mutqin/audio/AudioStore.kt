package com.mutqin.audio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mutqin.core.quran.QuranAudio
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The reciter's audio, stored on the phone.
 *
 * ## Why it is downloaded rather than streamed
 *
 * Recitation audio is the one part of a lesson that a learner needs in a room
 * with no signal — a masjid basement, a commute, a flight. Streaming also turned
 * every play tap into a network round trip, so the play button looked broken on
 * a slow connection and the karaoke highlight had nothing to follow until the
 * buffer filled.
 *
 * A surah is downloaded once, one ayah per file, and played from disk. Files are
 * named `SSSAAA.mp3` (surah and ayah, zero-padded), the same addressing as
 * everyayah.com, so a file copied between installs keeps working.
 *
 * ## Why one ayah per file
 *
 * Downloads resume per ayah rather than per surah: losing the connection halfway
 * through Al-Baqarah keeps the 40 ayat that already arrived, and a single
 * corrupt ayah can be re-fetched without touching the rest. It also means the
 * mushaf player can jump to any ayah instantly, which the karaoke highlight
 * needs.
 */
class AudioStore(context: Context) {

    private val app = context.applicationContext

    private val root = File(app.filesDir, "quran-audio/alafasy")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<Int, Job>()

    /** Bumped after every completed or deleted file so screens re-read the disk. */
    var revision by mutableIntStateOf(0)
        private set

    /** Live per-surah download state, keyed by surah id. */
    val downloads = mutableStateMapOf<Int, DownloadState>()

    /**
     * The whole-Quran download, or null when nothing bulk has been asked for.
     *
     * A learner who wants the recitation offline should not have to open 114
     * surahs and tap download in each. This runs the same per-ayah fetch over
     * every surah, reusing whatever is already on disk.
     */
    var bulk by mutableStateOf<DownloadState?>(null)
        private set

    private var bulkJob: Job? = null

    /** One surah's download, as the UI needs to draw it. */
    data class DownloadState(
        val done: Int,
        val total: Int,
        val failed: String? = null,
        val cancelRequested: Boolean = false,
    ) {
        val running: Boolean get() = failed == null && !cancelRequested && done < total
        val fraction: Float get() = if (total > 0) done.toFloat() / total else 0f
    }

    fun fileFor(surahId: Int, ayah: Int): File =
        File(root, "%03d%03d.mp3".format(surahId, ayah))

    /** The file for a verse **index**, resolving the Bismillah and Al-Fatiha. */
    fun fileFor(surah: Surah, verseIdx: Int): File = fileFor(
        surahId = if (surah.isBismillah(verseIdx)) 1 else surah.id,
        ayah = if (surah.isBismillah(verseIdx)) 1 else surah.realAyahOf(verseIdx),
    )

    fun urlFor(surah: Surah, verseIdx: Int): String = QuranAudio.urlFor(surah, verseIdx)

    fun isDownloaded(surah: Surah, verseIdx: Int): Boolean =
        fileFor(surah, verseIdx).let { it.isFile && it.length() > MIN_BYTES }

    /** Real ayat (no Bismillah heading) that are not on disk yet. */
    fun missing(surah: Surah): List<Int> =
        surah.verses.indices
            .filterNot { surah.isBismillah(it) }
            .filterNot { isDownloaded(surah, it) }

    fun isComplete(surah: Surah): Boolean = missing(surah).isEmpty()

    fun downloadedCount(surah: Surah): Int = surah.ayahCount - missing(surah).size

    /** Surah ids with at least one ayah on disk. */
    fun downloadedSurahIds(): Set<Int> =
        root.listFiles()
            ?.mapNotNull { it.name.take(3).toIntOrNull() }
            ?.toSet()
            .orEmpty()

    fun bytesOnDisk(): Long =
        root.listFiles()?.sumOf { it.length() }.orZero()

    /**
     * Fetch every missing ayah of [surah].
     *
     * Sequential on purpose: the phone's link is the bottleneck, and six
     * parallel requests to a slow host just make all six slow. A failure of one
     * ayah does not abandon the rest — it is recorded and the run stops, so the
     * learner can retry without re-downloading what already arrived.
     */
    fun download(surah: Surah) {
        if (downloads[surah.id]?.running == true) return
        val todo = missing(surah)
        downloads[surah.id] = DownloadState(
            done = surah.ayahCount - todo.size,
            total = surah.ayahCount,
        )
        jobs[surah.id] = scope.launch {
            try {
                for (verseIdx in todo) {
                    if (!isActive) return@launch
                    val state = downloads[surah.id] ?: return@launch
                    if (state.cancelRequested) return@launch
                    fetch(surah, verseIdx)
                    revision++
                    val done = surah.ayahCount - missing(surah).size
                    downloads[surah.id] = DownloadState(done = done, total = surah.ayahCount)
                }
                downloads.remove(surah.id)
                revision++
            } catch (e: Throwable) {
                downloads[surah.id] = DownloadState(
                    done = surah.ayahCount - missing(surah).size,
                    total = surah.ayahCount,
                    failed = e.message ?: "Download failed",
                )
                revision++
            } finally {
                jobs.remove(surah.id)
            }
        }
    }

    fun cancel(surahId: Int) {
        downloads[surahId]?.let {
            downloads[surahId] = it.copy(cancelRequested = true)
        }
        jobs.remove(surahId)?.cancel()
        downloads.remove(surahId)
    }

    /**
     * Fetch every missing ayah of the whole Quran, one surah after another.
     *
     * Same sequential policy as a single surah: the phone's link is the
     * bottleneck, and a failure stops the run with what already arrived kept, so
     * the learner can retry without losing progress.
     */
    fun downloadAll() {
        if (bulk?.running == true) return
        val surahs = bundledSurahs
        val total = surahs.sumOf { it.ayahCount }
        fun done(): Int = total - surahs.sumOf { missing(it).size }

        bulk = DownloadState(done = done(), total = total)
        bulkJob = scope.launch {
            try {
                for (surah in surahs) {
                    if (!isActive) return@launch
                    for (verseIdx in missing(surah)) {
                        if (!isActive) return@launch
                        fetch(surah, verseIdx)
                        revision++
                        bulk = DownloadState(done = done(), total = total)
                    }
                }
                bulk = DownloadState(done = total, total = total)
            } catch (e: Throwable) {
                bulk = DownloadState(done = done(), total = total, failed = e.message ?: "Download failed")
                revision++
            }
        }
    }

    /** Stop the whole-Quran download; finished surahs stay on disk. */
    fun cancelDownloadAll() {
        bulk?.let { bulk = it.copy(cancelRequested = true) }
        bulkJob?.cancel()
        bulkJob = null
        bulk = null
    }

    fun delete(surah: Surah) {
        cancel(surah.id)
        surah.verses.indices
            .filterNot { surah.isBismillah(it) }
            .forEach { fileFor(surah, it).delete() }
        revision++
    }

    /** Bytes for one ayah, resuming a `.part` file when one is present. */
    private suspend fun fetch(surah: Surah, verseIdx: Int) {
        val target = fileFor(surah, verseIdx)
        target.parentFile?.mkdirs()
        val part = File(target.parentFile, target.name + ".part")
        val url = urlFor(surah, verseIdx)

        var attempts = 0
        while (true) {
            try {
                downloadOne(url, part, surah.ayahCount, target)
                if (part.length() > MIN_BYTES) {
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                    return
                }
                throw IOException("${target.name} arrived empty")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                attempts++
                if (attempts >= MAX_ATTEMPTS) throw e
                delay(RETRY_DELAY_MS * attempts)
            }
        }
    }

    private suspend fun downloadOne(
        url: String,
        part: File,
        _total: Int,
        target: File,
    ) = coroutineScope {
        val startAt = if (part.isFile) part.length() else 0L
        val connection = openFollowing(url, startAt)

        try {
            val code = connection.responseCode
            if (code == 416) {
                part.delete()
                throw IOException("Server rejected the resume point")
            }
            if (code !in 200..299) throw IOException("Server returned $code")

            // Append only when the server actually sent a range. A bare 200
            // means the whole file is coming again, so the partial bytes must be
            // discarded or the mp3 is corrupt.
            val resuming = startAt > 0 && code == HttpURLConnection.HTTP_PARTIAL
            if (!resuming && part.exists()) part.delete()

            connection.inputStream.use { input ->
                java.io.FileOutputStream(part, resuming).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (!isActive) throw kotlinx.coroutines.CancellationException("paused")
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (part.length() <= MIN_BYTES) {
                throw IOException("${target.name} arrived empty")
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Follow redirects by hand.
     *
     * `HttpURLConnection` with `instanceFollowRedirects = true` drops the
     * `Range` header on a cross-host redirect. Hugging Face and the audio CDNs
     * both redirect before serving, so a resumed download asked for byte N,
     * arrived at the CDN with no range at all, got the whole file and restarted
     * from zero — the "it reached 12% and then went back to 0" bug. Re-sending
     * `Range` on every hop is the whole fix.
     */
    private fun openFollowing(url: String, startAt: Long): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS) {
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                // Manual redirects so the Range header survives the hop.
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 45_000
                setRequestProperty("User-Agent", "MutqinAI/1.0 (Android)")
                if (startAt > 0) setRequestProperty("Range", "bytes=$startAt-")
            }
            connection.connect()
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) throw IOException("Redirect without a location")
                current = if (location.startsWith("http")) {
                    location
                } else {
                    URL(URL(current), location).toString()
                }
                return@repeat
            }
            return connection
        }
        throw IOException("Too many redirects")
    }

    private companion object {
        /** Anything smaller than this is an error page, not an mp3. */
        const val MIN_BYTES = 2_000L
        const val MAX_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 1_500L
        const val MAX_REDIRECTS = 6
    }
}

private fun Long?.orZero(): Long = this ?: 0L

/** One store per process, like the settings store. */
object AudioStoreHolder {
    @Volatile
    private var instance: AudioStore? = null

    fun get(context: Context): AudioStore =
        instance ?: synchronized(this) {
            instance ?: AudioStore(context.applicationContext).also { instance = it }
        }
}
