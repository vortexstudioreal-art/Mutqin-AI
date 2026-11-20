package com.mutqin.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mutqin.core.quran.Surah
import kotlinx.coroutines.delay

/** Which ayah is currently playing, or null. */
data class PlayingAyah(val surahId: Int, val ayah: Int)

/**
 * The qari, played from files on this phone.
 *
 * ## What changed and why
 *
 * The previous player created a new [ExoPlayer] for every tap, streamed from
 * everyayah.com and released it when the ayah ended. That made three things
 * impossible that the lesson needs:
 *
 * - **continuous playback** â€” the Listen stage is one tap through a group, and
 *   there was no queue, only a Compose `LaunchedEffect` racing the player's
 *   own end-of-track state;
 * - **speed control** â€” a fresh player meant the chosen speed was forgotten on
 *   the next ayah;
 * - **word highlighting** â€” the player exposed no position, so nothing could
 *   follow the reciter's voice through the text.
 *
 * One player is now reused for the whole composition, plays a playlist of local
 * ayat, and publishes its position. Offline is not a preference here: if the
 * file is not on disk the player says so instead of quietly streaming, because
 * a lesson that only works with signal is not the lesson that was promised.
 */
class QuranAudioPlayer(private val store: AudioStore) {

    private var exo: ExoPlayer? = null
    private var context: android.content.Context? = null

    private var surah: Surah? = null
    private var queue: List<Int> = emptyList()
    private var passes = 0

    /** The ayah being played, or null when stopped. */
    var playing by mutableStateOf<PlayingAyah?>(null)
        private set

    /** Its verse index in the surah, which is what the text renderer needs. */
    var playingVerseIdx by mutableIntStateOf(-1)
        private set

    private val loading = mutableStateOf(false)

    /** True while ExoPlayer is buffering the current file. */
    val isLoading: Boolean get() = loading.value

    /** 0..1 through the current ayah, for the karaoke word highlight. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** 0.75, 1.0 or 1.25. Persists across ayat and across queue restarts. */
    var speed by mutableFloatStateOf(1f)
        private set

    /**
     * True when the reader pressed pause rather than stop.
     *
     * Pausing keeps the queue and the position, so resuming carries on inside
     * the same ayah. [playing] stays set while paused — it is what the page
     * highlights and what the bar names — and the UI reads this flag to decide
     * between a play and a pause icon.
     */
    var isPaused by mutableStateOf(false)
        private set

    /**
     * How many times the queue plays. `0` loops until stopped.
     *
     * The Listen stage needs "hear it three times" to be one tap, not three.
     */
    var repeatCount by mutableIntStateOf(1)
        private set

    /** Completed passes through the queue, so the UI can show "2 of 3". */
    var completedPasses by mutableIntStateOf(0)
        private set

    /** Set when playback was refused, usually because the audio is not downloaded. */
    var error by mutableStateOf<String?>(null)
        private set

    private fun ensure(): ExoPlayer {
        exo?.let { return it }
        val ctx = context ?: error("QuranAudioPlayer is not attached to a context")
        val created = ExoPlayer.Builder(ctx).build().apply {
            setPlaybackSpeed(speed)
            addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    syncCurrent()
                }

                override fun onPlaybackStateChanged(state: Int) {
                    loading.value = state == Player.STATE_BUFFERING
                    if (state == Player.STATE_ENDED) onQueueEnded()
                }
            })
        }
        exo = created
        return created
    }

    /** Play one ayah, or stop if it is already the one playing. */
    fun toggle(surah: Surah, verseIdx: Int) {
        val ayah = surah.realAyahOf(verseIdx)
        if (playing == PlayingAyah(surah.id, ayah)) {
            stop()
            return
        }
        playRange(surah, listOf(verseIdx), repeatCountPasses = 1)
    }

    /**
     * Play [verseIndices] in order, from the first.
     *
     * @param repeatCountPasses how many passes; 0 loops until [stop].
     */
    fun playRange(surah: Surah, verseIndices: List<Int>, repeatCountPasses: Int = 1) {
        val indices = verseIndices.filter { it in surah.verses.indices }
        if (indices.isEmpty()) return

        // Check every file before touching the player: a queue that dies on
        // ayah 4 because ayah 5 was never downloaded is worse than a clear
        // refusal up front.
        val absent = indices.count { !store.isDownloaded(surah, it) }
        if (absent > 0) {
            error = if (store.isComplete(surah)) {
                "The recitation for ${surah.name} is still downloading."
            } else {
                "Download ${surah.name}'s recitation once, then this plays offline."
            }
            return
        }

        val player = ensure()
        error = null
        isPaused = false
        this.surah = surah
        queue = indices
        passes = 0
        completedPasses = 0
        repeatCount = repeatCountPasses
        player.setPlaybackSpeed(speed)

        player.setMediaItems(
            indices.map { idx ->
                MediaItem.fromUri(store.fileFor(surah, idx).toURI().toString())
            },
        )
        player.prepare()
        player.playWhenReady = true
        syncCurrent()
    }

    fun changeSpeed(value: Float) {
        speed = value.coerceIn(0.5f, 1.5f)
        exo?.setPlaybackSpeed(speed)
    }

    /** Hold the voice where it is, keeping the queue and position. */
    fun pause() {
        val exo = exo ?: return
        if (playing == null || isPaused) return
        exo.pause()
        isPaused = true
    }

    /** Carry on from the paused position. */
    fun resume() {
        val exo = exo ?: return
        if (!isPaused) return
        exo.play()
        isPaused = false
    }

    fun changeRepeatCount(value: Int) {
        repeatCount = value.coerceIn(0, 10)
        completedPasses = 0
    }

    /**
     * Called when the last item ends.
     *
     * Restarting the playlist rather than seeking keeps ExoPlayer's buffered
     * local files warm, which is what makes the repeat in Listen feel immediate.
     */
    private fun onQueueEnded() {
        passes++
        completedPasses = passes
        val exo = exo ?: return
        val shouldLoop = repeatCount == 0 || passes < repeatCount
        if (shouldLoop) {
            exo.seekTo(0, 0L)
            exo.playWhenReady = true
        } else {
            playing = null
            playingVerseIdx = -1
            progress = 0f
            isPaused = false
        }
    }

    /** Read the current item once. Called from a slow tick, not from composition. */
    fun refreshClock() {
        val exo = exo ?: return
        if (exo.playbackState == Player.STATE_IDLE) return
        val duration = exo.duration
        if (duration > 0) {
            progress = (exo.currentPosition.toFloat() / duration).coerceIn(0f, 1f)
        }
    }

    private fun syncCurrent() {
        val exo = exo ?: return
        val idx = exo.currentMediaItemIndex
        val s = surah
        if (s == null || idx !in queue.indices) {
            playing = null
            playingVerseIdx = -1
            return
        }
        val verseIdx = queue[idx]
        playingVerseIdx = verseIdx
        playing = PlayingAyah(s.id, s.realAyahOf(verseIdx))
        progress = 0f
    }

    /**
     * Drop the last refusal.
     *
     * Called when a download finishes: "the recitation is not on this phone" is
     * no longer true, and leaving that message up would keep telling the learner
     * to do what they just did.
     */
    fun clearError() {
        error = null
    }

    fun stop() {
        exo?.stop()
        exo?.clearMediaItems()
        playing = null
        playingVerseIdx = -1
        loading.value = false
        progress = 0f
        isPaused = false
        completedPasses = 0
        passes = 0
        queue = emptyList()
        surah = null
    }

    fun release() {
        stop()
        exo?.release()
        exo = null
    }

    internal fun attach(context: android.content.Context) {
        this.context = context.applicationContext
    }
}

/**
 * Create a player scoped to this composition, released on the way out.
 *
 * Returns the instance to be passed down explicitly rather than supplying it
 * through a CompositionLocal. A previous version called
 * `CompositionLocalProvider` inside this function and returned the player,
 * which provides the value to its own empty children and never to the caller â€”
 * every `AyahCard` then threw "No QuranAudioPlayer provided". Explicit passing
 * has no such failure mode and one less indirection.
 */
@Composable
fun rememberAudioPlayer(): QuranAudioPlayer {
    val context = LocalContext.current
    val store = remember(context) { AudioStoreHolder.get(context) }
    val player = remember(store) { QuranAudioPlayer(store).apply { attach(context) } }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    // 20 ticks a second is enough for a word highlight (words last ~400 ms) and
    // cheap enough not to show up as jank while the mushaf re-renders.
    LaunchedEffect(player) {
        while (true) {
            player.refreshClock()
            delay(50)
        }
    }

    return player
}
