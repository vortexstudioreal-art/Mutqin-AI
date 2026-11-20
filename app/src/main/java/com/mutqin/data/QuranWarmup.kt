package com.mutqin.data

import android.util.Log
import com.mutqin.core.quran.bundledSurahs

/**
 * Warms the Quran text before the learner opens the Quran tab.
 *
 * ## Why this exists
 *
 * The text is 6,236 ayat of Uthmani Arabic, built as Kotlin objects. The first
 * time anything touches [bundledSurahs] — which is the Quran tab — that whole
 * table is constructed on whichever thread asked for it. On the main thread that
 * is a visible stall on the very screen that is supposed to feel instant, and it
 * is worse on the low-end phones this app is meant for.
 *
 * Touching it once from a background thread at launch moves the cost off the
 * frame that opens the tab. There is nothing to wait for: if the learner opens
 * the Quran tab first, the class initialisation lock simply makes them wait for
 * the same work, no slower than before.
 */
object QuranWarmup {

    private const val TAG = "QuranWarmup"

    fun start() {
        Thread({
            try {
                val count = bundledSurahs.size
                Log.i(TAG, "Quran text warmed: $count surahs")
            } catch (e: Throwable) {
                // A warm-up failure is not worth crashing the app over; the tab
                // will simply pay the cost itself when it opens.
                Log.w(TAG, "warm-up failed", e)
            }
        }, "quran-warmup").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }
}
