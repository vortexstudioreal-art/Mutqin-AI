package com.itqan.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.ui.platform.LocalContext
import com.itqan.core.quran.QuranAudio
import com.itqan.core.quran.Surah

/** Which ayah is currently playing, or null. */
data class PlayingAyah(val surahId: Int, val ayah: Int)

/**
 * Per-ayah recitation audio, from everyayah.com.
 *
 * Uses Media3/ExoPlayer, which was already on the classpath for the earlier
 * player, so no new dependency and nothing to download.
 *
 * ## Why a single shared player
 *
 * Three ayahs playing at once is worse than none. One player is created per
 * composition and released with it, and tapping a second ayah replaces the first
 * rather than layering over it.
 */
class QuranAudioPlayer {
    private var player: ExoPlayer? = null

    var playing by androidx.compose.runtime.mutableStateOf<PlayingAyah?>(null)
        private set

    var isLoading by androidx.compose.runtime.mutableStateOf(false)
        private set

    fun toggle(surah: Surah, verseIdx: Int) {
        val context = ctx ?: return
        val ayah = surah.realAyahOf(verseIdx)

        if (playing == PlayingAyah(surah.id, ayah)) {
            stop()
            return
        }

        player?.release()
        val created = ExoPlayer.Builder(context).build()
        player = created
        created.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isLoading = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED || state == Player.STATE_IDLE) stop()
            }
        })
        isLoading = true
        playing = PlayingAyah(surah.id, ayah)
        created.setMediaItem(
            MediaItem.fromUri(
                QuranAudio.urlFor(surah.id, verseIdx, surah.isBismillah(verseIdx)),
            ),
        )
        created.prepare()
        created.playWhenReady = true
    }

    fun stop() {
        player?.stop()
        player?.release()
        player = null
        playing = null
        isLoading = false
    }

    fun release() = stop()

    private var ctx: android.content.Context? = null

    internal fun attach(context: android.content.Context) {
        ctx = context.applicationContext
    }
}

/**
 * Create a player scoped to this composition, released on the way out.
 *
 * Returns the instance to be passed down explicitly rather than supplying it
 * through a CompositionLocal. A previous version called
 * `CompositionLocalProvider` inside this function and returned the player,
 * which provides the value to its own empty children and never to the caller —
 * every `AyahCard` then threw "No QuranAudioPlayer provided". Explicit passing
 * has no such failure mode and one less indirection.
 */
@Composable
fun rememberAudioPlayer(): QuranAudioPlayer {
    val context = LocalContext.current
    val player = remember { QuranAudioPlayer().apply { attach(context) } }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    return player
}