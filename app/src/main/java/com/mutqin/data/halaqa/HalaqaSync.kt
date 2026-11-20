package com.mutqin.data.halaqa

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Results waiting to reach a circle.
 *
 * A lesson is credited on the device, often offline. That credit must not depend
 * on a server round-trip, and losing it because a phone was in flight mode would
 * make Halaqa feel like a punishment for practising on the move. Credits are
 * written to a small durable queue first and pushed when a connection exists.
 *
 * The queue stores only what the schema stores: surah, ayah, score. No audio, no
 * transcript. Re-sending the same ayah increments `attempts` rather than creating
 * a second row, so a retry after an ambiguous timeout is survivable.
 *
 * ## Two locks
 *
 * [queueLock] serialises flushes; [fileLock] guards the JSON blob. The second is
 * not redundant: a lesson can finish while a flush is waiting on the network,
 * and the merge at the end keeps that new credit instead of overwriting the file
 * with the snapshot the flush started from.
 */
object HalaqaSync {

    private const val PREFS = "mutqin.halaqa.sync"
    private const val KEY_PENDING = "pending"
    private const val KEY_OWNER = "owner"
    private const val MAX_PENDING = 800
    private const val MAX_ATTEMPTS = 12
    private const val BATCH = 160

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Mutex()
    private val fileLock = Any()
    private val running = AtomicBoolean(false)

    private data class Pending(
        val surahId: Int,
        val ayah: Int,
        val score: Int,
        val attempts: Int,
    ) {
        val key: String get() = "$surahId:$ayah"
    }

    /** Record a passed lesson for every ayah it covered. */
    fun enqueue(context: Context, surahId: Int, ayahs: List<Int>, score: Int) {
        if (ayahs.isEmpty() || surahId !in 1..114) return
        val clean = ayahs.filter { it in 1..286 }.distinct()
        if (clean.isEmpty()) return

        // A credit only means something to a Halaqa account. Queuing while
        // signed out would leave rows waiting for a circle that may never exist,
        // or worse, attribute them to whoever signs in next.
        val userId = HalaqaSession.get(context).user?.id ?: return

        val prefs = prefs(context)
        synchronized(fileLock) {
            claim(prefs, userId)
            val existing = read(prefs).associateBy { it.key }.toMutableMap()
            for (ayah in clean) {
                val key = "$surahId:$ayah"
                val old = existing[key]
                existing[key] = Pending(
                    surahId = surahId,
                    ayah = ayah,
                    score = maxOf(score.coerceIn(0, 100), old?.score ?: 0),
                    attempts = old?.attempts ?: 0,
                )
            }
            write(prefs, existing.values.toList().takeLast(MAX_PENDING))
        }
    }

    /** Push the queue in the background; safe to call on every screen open. */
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
     * The synchronous flush, for callers that already have a coroutine.
     *
     * A result goes to every circle whose sitting covers that ayah. One learner
     * can sit in two circles; both teachers should see the work.
     */
    suspend fun flushNow(context: Context) = withContext(Dispatchers.IO) {
        val session = HalaqaSession.get(context)
        val uid = session.user?.id ?: return@withContext

        val prefs = prefs(context)

        queueLock.withLock {
            val snapshot = synchronized(fileLock) {
                // A queue left by a previous account must never be sent as this
                // one. Sign-out clears it, but an expired session or a force-stop
                // can leave one behind.
                claim(prefs, uid)
                read(prefs)
            }
            if (snapshot.isEmpty()) return@withLock

            val api = HalaqaApi(session)
            val sittings = try {
                api.sittingsForSync()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Offline or signed out mid-flight. Keep the queue untouched.
                return@withLock
            }
            if (sittings.isEmpty()) return@withLock

            val sent = mutableMapOf<String, Int>()
            val updates = mutableMapOf<String, Pending>()
            val drops = mutableSetOf<String>()

            for (entry in snapshot.take(BATCH)) {
                // One target per circle: the most recent sitting whose portion
                // covers the ayah. Sending to every historical sitting that
                // once covered it would double-count the same recitation.
                val targets = sittings
                    .filter { it.covers(entry.surahId, entry.ayah) }
                    .distinctBy { it.halaqahId }
                if (targets.isEmpty()) {
                    val attempts = entry.attempts + 1
                    if (attempts >= MAX_ATTEMPTS) drops += entry.key
                    else updates[entry.key] = entry.copy(attempts = attempts)
                    continue
                }

                var allSent = true
                var permanent = false
                for (sitting in targets) {
                    try {
                        api.record(sitting.id, entry.surahId, entry.ayah, entry.score)
                    } catch (e: HalaqaException) {
                        allSent = false
                        // A refusal that will never succeed should not pin the
                        // queue forever. Anything else is retried later.
                        if (e.message?.contains("not a member", ignoreCase = true) == true) {
                            permanent = true
                        }
                    }
                }

                if (allSent || permanent) {
                    sent[entry.key] = entry.score
                } else {
                    val attempts = entry.attempts + 1
                    if (attempts >= MAX_ATTEMPTS) drops += entry.key
                    else updates[entry.key] = entry.copy(attempts = attempts)
                }
            }

            synchronized(fileLock) {
                val current = read(prefs)
                val next = current.mapNotNull { entry ->
                    val sentScore = sent[entry.key]
                    when {
                        entry.key in drops -> null
                        // A newer, higher credit for the same ayah arrived while
                        // the flush was running: keep it and send it next time.
                        sentScore != null && entry.score <= sentScore -> null
                        else -> updates[entry.key] ?: entry
                    }
                }
                write(prefs, next.takeLast(MAX_PENDING))
            }
        }
    }

    /** How many credits are still waiting, for an honest status line. */
    fun pendingCount(context: Context): Int {
        val prefs = prefs(context)
        val uid = HalaqaSession.get(context).user?.id ?: return 0
        return synchronized(fileLock) {
            claim(prefs, uid)
            read(prefs).size
        }
    }

    /**
     * Sign-out drops unsent credits: they belong to the account that just left.
     *
     * This is the one place where losing a queued result is the correct
     * behaviour — sending it as the next account to sign in on this phone
     * would give a teacher a report about a different person.
     */
    fun clear(context: Context) {
        val prefs = prefs(context)
        synchronized(fileLock) { prefs.edit().clear().apply() }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Claim the queue for [userId].
     *
     * A queue owned by another account — or by no account at all, from before
     * ownership was recorded — cannot be attributed safely, so it is discarded
     * rather than merged. The caller holds [fileLock].
     */
    private fun claim(prefs: SharedPreferences, userId: String) {
        if (prefs.getString(KEY_OWNER, null) == userId) return
        prefs.edit().clear().putString(KEY_OWNER, userId).apply()
    }

    private fun read(prefs: SharedPreferences): List<Pending> {
        val raw = prefs.getString(KEY_PENDING, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val row = array.optJSONObject(i) ?: return@mapNotNull null
                val surah = row.optInt("surah", 0)
                val ayah = row.optInt("ayah", 0)
                val score = row.optInt("score", 0)
                if (surah !in 1..114 || ayah !in 1..286) return@mapNotNull null
                Pending(surah, ayah, score.coerceIn(0, 100), row.optInt("attempts", 0))
            }
        }.getOrDefault(emptyList())
    }

    private fun write(prefs: SharedPreferences, pending: List<Pending>) {
        val array = JSONArray()
        pending.forEach { entry ->
            array.put(
                JSONObject()
                    .put("surah", entry.surahId)
                    .put("ayah", entry.ayah)
                    .put("score", entry.score)
                    .put("attempts", entry.attempts),
            )
        }
        prefs.edit().putString(KEY_PENDING, array.toString()).apply()
    }
}
