package com.mutqin.speech

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

/**
 * The Mutqin AI model: three files on disk, downloaded once.
 *
 * ## What it is
 *
 * Whisper Tiny fine-tuned by Tarteel AI on Quranic recitation, exported to the
 * sherpa-onnx offline-Whisper layout and quantised to int8. Apache-2.0.
 *
 * - encoder 12.9 MB
 * - decoder 89.8 MB
 * - tokens  0.8 MB
 *
 * ~99 MB in total, which is the price of hearing Quranic Arabic on a phone that
 * ships no Arabic speech model. Nothing about it is downloaded at build time:
 * the learner opts in once from Settings, and afterwards recognition is fully
 * offline.
 *
 * ## Why files rather than a zip
 *
 * The upstream distribution is a zip. Downloading the three files directly lets
 * a dropped connection resume at the byte it stopped on instead of restarting
 * 99 MB — which on a metered phone is the whole point of showing a Pause button.
 * Import from storage still accepts a zip, so a model copied over USB remains a
 * supported path.
 */
object MutqinModel {

    private const val TAG = "MutqinModel"

    /** Directory under `filesDir` that holds the model files. */
    private const val DIR = "mutqin-ai"

    private const val BASE_URL =
        "https://huggingface.co/Synthesium/quran-whisper-sherpa-onnx/resolve/main/"

    const val ENCODER = "tiny-ar-quran-encoder.int8.onnx"
    const val DECODER = "tiny-ar-quran-decoder.int8.onnx"
    const val TOKENS = "tiny-ar-quran-tokens.txt"

    /**
     * Expected size, and the smallest size that still counts as a usable file.
     *
     * The minimum is deliberately well under the expected size: an import may
     * come from a different (but equivalent) export, while a truncated download
     * is caught by the transfer itself failing. The exact figure drives the
     * progress bar, which otherwise cannot know how much is left.
     */
    private class ModelFile(val name: String, val bytes: Long, val minBytes: Long)

    private val FILES = listOf(
        ModelFile(ENCODER, 12_926_479L, 10_000_000L),
        ModelFile(DECODER, 89_846_458L, 60_000_000L),
        ModelFile(TOKENS, 816_730L, 400_000L),
    )

    /** Sum of the expected sizes, so progress covers all three files. */
    val TOTAL_BYTES: Long = FILES.sumOf { it.bytes }

    /** Shown on the download button instead of a hard-coded number. */
    val TOTAL_MB: Long = (TOTAL_BYTES + (1024 * 1024 - 1)) / (1024 * 1024)

    fun directory(context: Context): File = File(context.filesDir, DIR)

    fun encoderPath(context: Context): String = File(directory(context), ENCODER).absolutePath
    fun decoderPath(context: Context): String = File(directory(context), DECODER).absolutePath
    fun tokensPath(context: Context): String = File(directory(context), TOKENS).absolutePath

    fun isInstalled(context: Context): Boolean {
        val dir = directory(context)
        return FILES.all { File(dir, it.name).let { f -> f.isFile && f.length() >= it.minBytes } }
    }

    fun sizeOnDisk(context: Context): Long =
        directory(context).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun remove(context: Context): Long {
        val bytes = sizeOnDisk(context)
        directory(context).deleteRecursively()
        return bytes
    }

    /**
     * Delete the 318 MB Vosk model an older build may have downloaded.
     *
     * Vosk is gone from the app, but its files live in `files/vosk` and would
     * otherwise sit there forever: the learner paid for that download and has
     * no screen left that mentions it. Called once on startup, off the main
     * thread, because removing 318 MB of files is real I/O.
     */
    fun purgeLegacyModel(context: Context) {
        val legacy = File(context.filesDir, "vosk")
        if (!legacy.exists()) return
        Log.i(TAG, "removing the legacy Vosk model at ${legacy.absolutePath}")
        val freed = legacy.deleteRecursively()
        Log.i(TAG, "legacy model removed: $freed")
    }

    sealed interface Progress {
        data object Idle : Progress
        data class Downloading(val bytesRead: Long, val totalBytes: Long) : Progress {
            val fraction: Float?
                get() = if (totalBytes > 0) (bytesRead.toDouble() / totalBytes).toFloat() else null
        }
        data object Unpacking : Progress
        data object Ready : Progress
        data class Failed(val message: String) : Progress
    }

    private const val MAX_ATTEMPTS = 4
    private const val BASE_RETRY_DELAY_MS = 2_000L
    private const val MAX_REDIRECTS = 6

    /**
     * Download and install the model.
     *
     * Cancelling the coroutine pauses: every `.part` file is kept, and the next
     * call asks the server only for the bytes still missing.
     */
    suspend fun install(context: Context, onProgress: (Progress) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            if (isInstalled(context)) {
                onProgress(Progress.Ready)
                return@withContext true
            }

            val dir = directory(context)
            if (!dir.mkdirs() && !dir.isDirectory) {
                onProgress(Progress.Failed("Could not create the model folder on this phone."))
                return@withContext false
            }

            // Bytes already settled in earlier files, so the bar does not jump
            // back to zero when the second file starts.
            var completedBytes = FILES
                .filter { File(dir, it.name).let { f -> f.isFile && f.length() >= it.minBytes } }
                .sumOf { it.bytes }

            // The percentage is a promise that the download is moving forward.
            // Two things used to break it: a retry reported the settled bytes
            // without the `.part` it was about to resume from, and a server that
            // ignored the Range header restarted from zero. A high-water mark
            // makes the number monotonic; the real byte count catches up as soon
            // as the transfer passes where it was.
            //
            // It starts at what is already on disk, including the partial file,
            // so a pause and resume continues from the percentage the learner
            // last saw instead of dropping back to the completed files alone.
            var highWater = FILES.sumOf { file ->
                val target = File(dir, file.name)
                if (target.isFile && target.length() >= file.minBytes) {
                    file.bytes
                } else {
                    File(dir, "${file.name}.part")
                        .takeIf { it.isFile }
                        ?.length()
                        ?.coerceIn(0L, file.bytes)
                        ?: 0L
                }
            }
            val report: (Progress) -> Unit = { progress ->
                if (progress is Progress.Downloading) {
                    val done = progress.bytesRead.coerceIn(0L, TOTAL_BYTES)
                    if (done > highWater) {
                        highWater = done
                        onProgress(Progress.Downloading(done, TOTAL_BYTES))
                    }
                } else {
                    onProgress(progress)
                }
            }

            report(Progress.Downloading(completedBytes, TOTAL_BYTES))

            for (file in FILES) {
                val target = File(dir, file.name)
                if (target.isFile && target.length() >= file.minBytes) continue

                val part = File(dir, "${file.name}.part")
                var attempt = 0
                while (true) {
                    try {
                        val existing = if (part.isFile) part.length() else 0L
                        if (existing > file.bytes) {
                            // Left over from a different build of the model.
                            part.delete()
                            throw IOException("Stale partial file, restarting")
                        }

                        download(
                            url = BASE_URL + file.name,
                            part = part,
                            startAt = existing,
                            file = file,
                            completedBytes = completedBytes,
                            onProgress = report,
                        )

                        if (part.length() < file.minBytes) {
                            throw IOException(
                                "Downloaded only ${part.length()} of ${file.bytes} bytes",
                            )
                        }
                        if (part.length() != file.bytes) {
                            Log.w(
                                TAG,
                                "${file.name}: got ${part.length()} bytes, expected ${file.bytes}; accepting",
                            )
                        }

                        if (target.exists()) target.delete()
                        if (!part.renameTo(target)) {
                            part.copyTo(target, overwrite = true)
                            part.delete()
                        }
                        completedBytes += file.bytes
                        Log.i(TAG, "installed ${file.name} (${target.length()} bytes)")
                        break
                    } catch (e: CancellationException) {
                        // Paused by the learner. The .part file is the resume point.
                        Log.i(TAG, "paused during ${file.name}")
                        throw e
                    } catch (e: Exception) {
                        attempt++
                        Log.w(TAG, "${file.name} attempt $attempt failed", e)
                        if (attempt >= MAX_ATTEMPTS) {
                            report(
                                Progress.Failed(
                                    "Could not download ${file.name}: " +
                                        (e.message ?: e.javaClass.simpleName) +
                                        ". Check the connection and try again — " +
                                        "the bytes already downloaded are kept.",
                                ),
                            )
                            return@withContext false
                        }
                        report(
                            Progress.Downloading(
                                completedBytes + part.length(),
                                TOTAL_BYTES,
                            ),
                        )
                        delay(BASE_RETRY_DELAY_MS * attempt)
                    }
                }
            }

            if (!isInstalled(context)) {
                report(Progress.Failed("The files downloaded, but the model looks incomplete."))
                return@withContext false
            }
            report(Progress.Ready)
            true
        }

    @Suppress("DEPRECATION")
    private suspend fun download(
        url: String,
        part: File,
        startAt: Long,
        file: ModelFile,
        completedBytes: Long,
        onProgress: (Progress) -> Unit,
    ) {
        val connection = openFollowing(url, startAt)

        try {
            val code = connection.responseCode
            if (code == 416) {
                part.delete()
                throw IOException("Server rejected the resume point, restarting")
            }
            if (code !in 200..299) throw IOException("Server returned $code")

            // 206 means the server honoured the range and is sending only the
            // remainder. 200 means it ignored it: the part file must be
            // overwritten, not appended to.
            val resuming = startAt > 0 && code == HttpURLConnection.HTTP_PARTIAL
            if (startAt > 0 && !resuming) {
                // Only reached if a hop dropped the Range header again. The
                // transfer really does restart from zero; the caller's
                // high-water mark keeps the bar from moving backwards while it
                // catches up to where it already was.
                Log.w(TAG, "${file.name}: server ignored the resume point; restarting from 0")
                onProgress(Progress.Downloading(completedBytes, TOTAL_BYTES))
            }
            var read = if (resuming) startAt else 0L
            if (!resuming && part.exists()) part.delete()

            connection.inputStream.use { input ->
                java.io.FileOutputStream(part, resuming).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        // A socket read blocks, so cancellation cannot interrupt it
                        // on its own: check each block or Pause would do nothing
                        // until the whole file arrived.
                        if (!coroutineContext.isActive) {
                            throw CancellationException("download paused")
                        }
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        read += n
                        onProgress(Progress.Downloading(completedBytes + read, TOTAL_BYTES))
                    }
                }
            }
            Log.i(TAG, "transferred ${file.name}: $read bytes (resumed=$resuming)")
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Follow redirects by hand, keeping the Range header on every hop.
     *
     * Hugging Face answers a model file with a 302 to a signed CDN URL. Java's
     * `HttpURLConnection` follows that for you, but it does not carry the
     * `Range` header across the hop, so a resumed download arrived at the CDN
     * asking for the whole file and restarted at zero — the "it got to 12% and
     * then went back to 0" bug. Doing the redirects here means the header is
     * re-applied at each one.
     */
    private fun openFollowing(url: String, startAt: Long): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS) {
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 30_000
                readTimeout = 60_000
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

    /**
     * Install from a zip the learner already has on the phone.
     *
     * This is the zero-data path: the same three files copied over USB cost
     * nothing, and it is also how a model comes across from an older install.
     * Entries are matched by file name at any depth, so both the upstream
     * archive's folder layout and a flat zip work.
     */
    suspend fun installFromZip(
        context: Context,
        uri: android.net.Uri,
        onProgress: (Progress) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val dir = directory(context)
        val archive = File(context.cacheDir, "mutqin-model-import.zip")
        try {
            dir.mkdirs()
            onProgress(Progress.Unpacking)

            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open the selected file")
            input.use { source ->
                archive.outputStream().use { sink ->
                    val buffer = ByteArray(256 * 1024)
                    var copied = 0L
                    while (true) {
                        if (!isActive) throw CancellationException("import cancelled")
                        val n = source.read(buffer)
                        if (n < 0) break
                        sink.write(buffer, 0, n)
                        copied += n
                        // Total is unknown for a content:// stream, so the bar is
                        // indeterminate; the byte count still moves.
                        onProgress(Progress.Downloading(copied, 0))
                    }
                }
            }
            Log.i(TAG, "imported ${archive.length()} bytes from $uri")

            var found = 0
            ZipInputStream(archive.inputStream().buffered()).use { zin ->
                while (true) {
                    val entry = zin.nextEntry ?: break
                    val name = entry.name.substringAfterLast('/')
                    val match = FILES.firstOrNull { it.name == name }
                    if (entry.isDirectory || match == null) {
                        zin.closeEntry()
                        continue
                    }
                    val target = File(dir, match.name)
                    target.outputStream().use { zin.copyTo(it) }
                    zin.closeEntry()
                    found++
                    Log.i(TAG, "imported ${match.name} (${target.length()} bytes)")
                }
            }

            if (found == 0) {
                throw IOException("That zip does not contain a Mutqin AI model")
            }
            if (!isInstalled(context)) {
                onProgress(
                    Progress.Failed(
                        "The zip unpacked, but some model files are missing or incomplete.",
                    ),
                )
                return@withContext false
            }
            onProgress(Progress.Ready)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "import failed", e)
            onProgress(Progress.Failed("Could not import the model: ${e.message ?: "unknown error"}"))
            false
        } finally {
            archive.delete()
        }
    }
}
