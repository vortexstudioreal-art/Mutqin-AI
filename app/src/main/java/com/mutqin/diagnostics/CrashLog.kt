package com.mutqin.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A crash log that lives on the phone.
 *
 * There is no crash service and no analytics, so a crash that happens on a
 * device the developer is not holding simply disappears. This keeps the last
 * few reports in `filesDir/crashes` and exposes them from About, which turns
 * "it crashes after a while" into a stack trace someone can actually read.
 *
 * Two sources, because they fail differently:
 *
 * - the JVM handler sees ordinary Kotlin/Java exceptions;
 * - [ApplicationExitInfo] (API 30+) sees what the process could not report
 *   itself: native SIGSEGV from the ONNX runtime, an ANR, and the low-memory
 *   kill that a health monitor never gets to log.
 *
 * The low-memory case matters here. A 99 MB model plus Compose plus the Quran
 * table can exceed a small phone's heap, and that kill is silent — the app just
 * vanishes. If that is what is happening, the exit record says so on next start.
 */
object CrashLog {

    private const val TAG = "MutqinCrash"
    private const val DIR = "crashes"
    private const val KEEP = 5
    private const val STAMP = "yyyy-MM-dd HH:mm:ss"
    private const val PREFS = "mutqin.diagnostics"

    /** Largest ANR trace copied into a report. */
    private const val TRACE_LIMIT = 48 * 1024

    /**
     * Capture the previous run's exit reason, then listen for the next crash.
     *
     * Call once, from `Application.onCreate`. Safe to call twice: the handler
     * detects that it is already installed.
     */
    fun install(context: Context) {
        val app = context.applicationContext
        runCatching { recordExitInfo(app) }
            .onFailure { Log.w(TAG, "could not read exit info", it) }

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(app, previous))
    }

    /** Newest first. */
    fun reports(context: Context): List<File> {
        val dir = File(context.filesDir, DIR)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.extension == "txt" }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }

    fun latest(context: Context): File? = reports(context).firstOrNull()

    /** One-line description for a settings row, or null when nothing happened. */
    fun summary(context: Context): String? {
        val file = latest(context) ?: return null
        val stamp = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
            .format(Date(file.lastModified()))
        val reason = file.useLines { lines ->
            lines.firstOrNull { it.startsWith("reason=") }
                ?.removePrefix("reason=")
        }
        return if (reason.isNullOrBlank()) "Report from $stamp" else "$reason · $stamp"
    }

    /** Everything in one message; sharing text avoids FileProvider plumbing. */
    fun share(context: Context) {
        val body = reports(context)
            .take(3)
            .joinToString("\n\n──────────\n\n") { file ->
                runCatching { file.readText() }.getOrDefault("(unreadable: ${file.name})")
            }
            .ifBlank { "No crash reports on this device." }

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Mutqin AI diagnostics")
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val chooser = Intent.createChooser(intent, "Share diagnostics")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
            .onFailure { Log.w(TAG, "no app to share diagnostics with", it) }
    }

    fun clear(context: Context) {
        File(context.filesDir, DIR).listFiles()?.forEach { runCatching { it.delete() } }
    }

    // ---- writing ----

    private class Handler(
        private val context: Context,
        private val previous: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {

        override fun uncaughtException(thread: Thread, error: Throwable) {
            runCatching {
                write(
                    context = context,
                    reason = "crash on ${thread.name}",
                    body = Log.getStackTraceString(error),
                )
            }
            // Always chain: swallowing the exception here would leave the main
            // thread parked and turn a clean crash into a frozen screen.
            previous?.uncaughtException(thread, error)
                ?: run {
                    android.os.Process.killProcess(android.os.Process.myPid())
                    Runtime.getRuntime().halt(1)
                }
        }
    }

    private fun write(context: Context, reason: String, body: String) {
        val dir = File(context.filesDir, DIR)
        if (!dir.exists() && !dir.mkdirs()) return

        val now = Date()
        val name = "crash-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now) + ".txt"
        val report = buildString {
            appendLine(header(context, now))
            appendLine("reason=$reason")
            appendLine()
            appendLine(body.trim())
        }
        File(dir, name).writeText(report)
        trim(dir)
    }

    /**
     * The last process exits, as Android remembers them.
     *
     * Read reflectively rather than through the typed API. The method is public
     * since Android 11, but it is absent from the platform jar this build
     * compiles against, and a diagnostics feature must not be the reason the
     * app fails to compile on a different SDK. If anything is missing, the JVM
     * crash handler above still works.
     *
     * Filtered to the exits worth a report: `REASON_USER_REQUESTED` and normal
     * churn would bury the real failures.
     */
    private fun recordExitInfo(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) ?: return
        val infos: List<*> = runCatching {
            manager.javaClass
                .getMethod("getHistoricalProcessExitInfos")
                .invoke(manager) as? List<*>
        }.getOrNull() ?: return
        if (infos.isEmpty()) return

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val handled = prefs.getLong("exitHandledAt", 0L)
        var newest = handled

        infos.asSequence()
            .filterNotNull()
            .mapNotNull { raw -> exitRecord(raw) }
            .filter { it.timestamp > handled }
            .filter { it.reason in INTERESTING }
            .sortedBy { it.timestamp }
            .forEach { exit ->
                write(
                    context = context,
                    reason = "${reasonName(exit.reason)} · ${exit.processName}",
                    body = buildString {
                        appendLine("description=${exit.description ?: "-"}")
                        appendLine("importance=${exit.importance}")
                        appendLine("status=${exit.status}")
                        if (exit.trace != null) {
                            appendLine()
                            appendLine(exit.trace)
                        }
                    },
                )
                newest = maxOf(newest, exit.timestamp)
            }

        prefs.edit().putLong("exitHandledAt", newest).apply()
    }

    private class ExitRecord(
        val timestamp: Long,
        val reason: Int,
        val processName: String,
        val description: String?,
        val importance: Int,
        val status: Int,
        val trace: String?,
    )

    private fun exitRecord(raw: Any): ExitRecord? = runCatching {
        val cls = raw.javaClass
        fun method(name: String) = cls.getMethod(name).invoke(raw)
        ExitRecord(
            timestamp = method("getTimestamp") as? Long ?: return@runCatching null,
            reason = method("getReason") as? Int ?: return@runCatching null,
            processName = method("getProcessName") as? String ?: "",
            description = method("getDescription") as? String,
            importance = method("getImportance") as? Int ?: 0,
            status = method("getStatus") as? Int ?: 0,
            trace = runCatching {
                (method("getTraceInputStream") as? java.io.InputStream)?.use { readTrace(it) }
            }.getOrNull(),
        )
    }.getOrNull()

    private fun readTrace(stream: java.io.InputStream): String? {
        // `readNBytes` is Java 9 and only lands on Android 13, so the copy is
        // done by hand to keep minSdk 24 honest.
        val buffer = ByteArray(8 * 1024)
        val out = java.io.ByteArrayOutputStream()
        while (out.size() < TRACE_LIMIT) {
            val read = stream.read(buffer)
            if (read <= 0) break
            out.write(buffer, 0, minOf(read, TRACE_LIMIT - out.size()))
        }
        return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
    }

    private val INTERESTING = setOf(
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
    )

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "jvm crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
        ApplicationExitInfo.REASON_ANR -> "not responding"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "killed for memory"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "startup failure"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "resource limit"
        else -> "exit $reason"
    }

    private fun header(context: Context, now: Date): String = buildString {
        appendLine("Mutqin AI diagnostics")
        appendLine("time=" + SimpleDateFormat(STAMP, Locale.US).format(now))
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            appendLine("version=${info.versionName} (${info.longVersionCode})")
        }
        appendLine("package=${context.packageName}")
        appendLine("device=${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("android=${Build.VERSION.RELEASE} (sdk ${Build.VERSION.SDK_INT})")
        appendLine("abi=${Build.SUPPORTED_ABIS.joinToString(",")}")
        val runtime = Runtime.getRuntime()
        appendLine(
            "heap=max ${runtime.maxMemory() / 1_048_576}MB, " +
                "free ${runtime.freeMemory() / 1_048_576}MB of ${runtime.totalMemory() / 1_048_576}MB",
        )
        val activityManager = context.getSystemService(ActivityManager::class.java)
        if (activityManager != null) {
            appendLine("lowRam=${activityManager.isLowRamDevice}")
            appendLine("memoryClass=${activityManager.memoryClass}MB")
        }
    }

    private fun trim(dir: File) {
        dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(KEEP)
            ?.forEach { runCatching { it.delete() } }
    }
}
