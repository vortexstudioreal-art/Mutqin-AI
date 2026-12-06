package com.mutqin.ui.screens

import android.content.Context
import android.util.Log
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException

/**
 * The Madinah mushaf's word-per-line layout, page by page.
 *
 * The page boundaries in [com.mutqin.core.quran.QuranPages] describe *where* a
 * page starts, but not how its 15 lines are filled. A physical Madinah page is
 * not a flowing paragraph: the printer chose which words sit on each line, and
 * that choice is what makes the page recognisable. This asset records it:
 * for every page, a list of lines, each a list of packed
 * `(surah, ayah, layoutWord)` tokens.
 *
 * The file is generated from the Quran.com page/word data and checked against
 * the bundled Tanzil text. It is deliberately small (~320 KB, no text
 * duplicated) and bundled, so opening a page never hits the network.
 *
 * If the asset is missing or corrupt, [lines] returns null and the reader falls
 * back to the old flowing paragraph. A missing layout must not blank the Quran.
 */
internal object MushafLineData {

    private const val TAG = "MushafLines"
    private const val ASSET = "quran/mushaf_lines.bin"
    private const val MAGIC = "MQMH"
    private const val VERSION = 1

    private var pages: Array<Array<IntArray>>? = null
    private var failed = false

    /** Lines for [page] (1-based), or null when the layout asset is unusable. */
    @Synchronized
    fun lines(context: Context, page: Int): Array<IntArray>? {
        // The asset's own page count is the authority. A hard-coded 604 meant
        // the last printed pages fell through to the flowing fallback, which is
        // why An-Nas appeared on "a page of its own" instead of sharing the
        // page with Al-Falaq and Al-Ikhlas as the mushaf prints it.
        val loaded = pages ?: load(context) ?: return null
        return loaded.getOrNull(page - 1)
    }

    private fun load(context: Context): Array<Array<IntArray>>? {
        if (failed) return null
        return try {
            DataInputStream(BufferedInputStream(context.assets.open(ASSET))).use { input ->
                val magic = ByteArray(4)
                input.readFully(magic)
                require(String(magic, Charsets.US_ASCII) == MAGIC) { "bad mushaf layout magic" }
                val version = input.readLeShort()
                require(version == VERSION) { "unsupported mushaf layout version $version" }
                val count = input.readLeShort()
                val out = Array(count) {
                    val lineCount = input.readUnsignedByte()
                    Array(lineCount) {
                        val wordCount = input.readLeShort()
                        IntArray(wordCount) { input.readLeInt() }
                    }
                }
                pages = out
                Log.i(TAG, "loaded $count pages of Madinah line layout")
                out
            }
        } catch (e: EOFException) {
            fail(e)
        } catch (e: Throwable) {
            fail(e)
        }
    }

    private fun fail(e: Throwable): Array<Array<IntArray>>? {
        failed = true
        Log.w(TAG, "mushaf line layout unavailable; using flowing text", e)
        return null
    }

    private fun DataInputStream.readLeShort(): Int {
        val b0 = readUnsignedByte()
        val b1 = readUnsignedByte()
        return b0 or (b1 shl 8)
    }

    private fun DataInputStream.readLeInt(): Int {
        val b0 = readUnsignedByte()
        val b1 = readUnsignedByte()
        val b2 = readUnsignedByte()
        val b3 = readUnsignedByte()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }
}

/** One token in the printed line layout. */
internal data class LayoutToken(
    val surahId: Int,
    val ayah: Int,
    val word: Int,
) {
    companion object {
        fun unpack(packed: Int): LayoutToken = LayoutToken(
            surahId = packed ushr 24,
            ayah = (packed ushr 8) and 0xFFFF,
            word = packed and 0xFF,
        )
    }
}
