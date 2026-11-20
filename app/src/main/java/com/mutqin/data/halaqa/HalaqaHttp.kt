package com.mutqin.data.halaqa

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The smallest HTTP transport that can talk to Supabase.
 *
 * The app already depends on `kotlinx-coroutines` and Android's `org.json`, so a
 * full Supabase/Ktor client would add a second JSON stack and a few megabytes
 * for six endpoints. `HttpURLConnection` is part of the platform, works from
 * `Dispatchers.IO`, and is enough for authenticated REST calls.
 *
 * Nothing here retries. A retry on a POST that may have reached the database can
 * duplicate a result; the caller decides whether a call is safe to repeat.
 */
internal data class HalaqaReply(val code: Int, val body: String) {
    val ok: Boolean get() = code in 200..299
}

internal object HalaqaHttp {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 20_000

    fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
    ): HalaqaReply = exchange(method, url, headers, "application/json", body?.toByteArray(Charsets.UTF_8))

    /**
     * An upload whose body is bytes rather than JSON.
     *
     * Supabase Storage accepts the file directly at
     * `/storage/v1/object/{bucket}/{path}`; the only difference from a REST call
     * is the content type and the body. A recording is a few hundred kilobytes,
     * so it is held in memory rather than streamed: retries are simpler, and the
     * queue already owns the file on disk.
     */
    fun upload(
        url: String,
        headers: Map<String, String>,
        contentType: String,
        bytes: ByteArray,
    ): HalaqaReply = exchange("POST", url, headers, contentType, bytes)

    private fun exchange(
        method: String,
        url: String,
        headers: Map<String, String>,
        contentType: String?,
        bytes: ByteArray?,
    ): HalaqaReply {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
            if (bytes != null) {
                doOutput = true
                contentType?.let { setRequestProperty("Content-Type", it) }
                // Storage rejects a chunked upload with no length; setting it
                // explicitly also avoids HttpURLConnection buffering the whole
                // body a second time to measure it.
                setFixedLengthStreamingMode(bytes.size)
            }
        }

        try {
            if (bytes != null) {
                connection.outputStream.use { stream -> stream.write(bytes) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return HalaqaReply(code, text)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Turn a Supabase error body into something a learner can read.
     *
     * GoTrue and PostgREST disagree about the field names (`msg`,
     * `error_description`, `message`), and a database exception can carry a
     * useful `hint` that is more actionable than its message.
     */
    fun message(reply: HalaqaReply): String {
        val text = reply.body.trim()
        if (text.isNotEmpty()) {
            val json = runCatching { org.json.JSONObject(text) }.getOrNull()
            if (json != null) {
                val direct = listOf("msg", "error_description", "message", "error")
                    .map { json.optString(it).trim() }
                    .firstOrNull { it.isNotEmpty() && it != "null" }
                val hint = json.optString("hint").trim().takeIf { it.isNotEmpty() }
                if (direct != null) {
                    return if (hint != null) "$direct — $hint" else direct
                }
            }
            if (!text.startsWith("<")) return text.take(300)
        }
        return when (reply.code) {
            401, 403 -> "That request was refused. Sign in again and retry."
            404 -> "The server does not know that address."
            in 500..599 -> "The server had a problem. Try again in a moment."
            else -> "Request failed (${reply.code})."
        }
    }

    /** True when the failure is a network problem rather than a server answer. */
    fun isOffline(error: Throwable): Boolean =
        error is IOException || error.cause is IOException
}
