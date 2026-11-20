package com.mutqin.ui.screens

import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mutqin.core.recite.WordStatus
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.quran.surahById
import com.mutqin.data.halaqa.HalaqaAudioQueue
import com.mutqin.data.halaqa.HalaqaSitting
import com.mutqin.data.halaqa.PendingAudio
import com.mutqin.speech.CapturingRecognizer
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import com.mutqin.ui.theme.WrongRed
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID

/**
 * **Recite**: the mushaf page, the microphone, and one ayah sent to the teacher.
 *
 * This is a page rather than a dialog because the learner is reading a printed
 * page while speaking into it. A form-sized dialog forced the text to be
 * reflowed into a paragraph, and the gold follow-along needs the same word
 * positions the reader sees in the Quran tab.
 *
 * ## One ayah per take
 *
 * The file that reaches the backend stays one ayah long, which is the unit a
 * teacher grades: they can replay the ayah that failed without listening to the
 * whole portion, and the learner can redo one verse without redoing the page.
 * The page still shows the surrounding ayat, so the learner can see where the
 * verse sits.
 *
 * ## Gold, not red
 *
 * During recording every word the microphone reaches turns brass — the same
 * colour the qari uses. Grades are hidden until Stop: a word that the aligner
 * has not heard yet is not a mistake while the learner is still reciting it.
 * Stop freezes the transcript, and the page then shows the real green/amber/red.
 *
 * ## Consent
 *
 * The voice reaches the circle's teachers, not the internet at large, and only
 * when Send is tapped. The sentence is on the screen before the mic opens.
 */
@Composable
internal fun HalaqaReciteScreen(
    sitting: HalaqaSitting,
    onDismiss: () -> Unit,
    onQueued: () -> Unit,
) {
    val portion = remember(sitting.id) { portionOf(sitting) }
    var index by remember(sitting.id) { mutableIntStateOf(0) }
    val target = portion.getOrNull(index)

    if (portion.isEmpty() || target == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Cream)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "This sitting has no ayat in its portion.",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 10.dp)) {
                Text("Back", color = Primary)
            }
        }
        return
    }

    RecitePage(
        sitting = sitting,
        portion = portion,
        index = index,
        onIndex = { index = it },
        onDismiss = onDismiss,
        onQueued = onQueued,
    )
}

@Composable
private fun RecitePage(
    sitting: HalaqaSitting,
    portion: List<Pair<Int, Int>>,
    index: Int,
    onIndex: (Int) -> Unit,
    onDismiss: () -> Unit,
    onQueued: () -> Unit,
) {
    val context = LocalContext.current
    val target = portion[index]
    val surah = remember(target.first) { surahById(target.first) ?: bundledSurahs.first() }
    val verseIdx = remember(surah, target.second) { surah.indexOfRealAyah(target.second) }
    val page = remember(surah, verseIdx) {
        surah.mushafPages().firstOrNull { verseIdx in it.verseIndices }
            ?: surah.mushafPages().firstOrNull()
    }

    val reciter = rememberAyahReciter(surah, verseIdx.coerceAtLeast(0))
    val state by reciter.vm.state.collectAsStateWithLifecycle()
    val colors = ayahTextColors()
    val clip = rememberClipPlayer()

    var phase by remember { mutableStateOf(Phase.READY) }
    var elapsedMs by remember { mutableIntStateOf(0) }
    var takeFile by remember { mutableStateOf<File?>(null) }
    var takeMs by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableIntStateOf(0) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var captureFile by remember { mutableStateOf<File?>(null) }

    val capture = reciter.recognizer as? CapturingRecognizer

    LaunchedEffect(reciter.vm) {
        reciter.vm.setLessonMode(true)
    }

    // The mic is closed by Stop, by Back, or by leaving the screen; never by
    // the recogniser deciding the ayah is over.
    DisposableEffect(reciter.vm) {
        onDispose {
            runCatching { reciter.vm.pauseReciting() }
            capture?.cancelCapture()
            captureFile?.delete()
            takeFile?.delete()
            clip.stop()
        }
    }

    fun record() {
        error = null
        if (!reciter.available) {
            error = reciter.warning ?: "The speech engine is not ready on this phone."
            return
        }
        if (capture == null) {
            error = "This build cannot record through the speech engine."
            return
        }
        val dir = File(context.filesDir, "halaqa-audio").apply { mkdirs() }
        val file = File(dir, "rec-${System.currentTimeMillis()}.m4a")
        if (!capture.beginCapture(file)) {
            file.delete()
            error = "Could not open the recorder. Check the phone's free space."
            return
        }
        captureFile = file
        clip.stop()
        reciter.vm.reset()
        reciter.vm.toggle()
        takeFile?.delete()
        takeFile = null
        takeMs = 0
        elapsedMs = 0
        startedAt = SystemClock.elapsedRealtime()
        phase = Phase.RECORDING
    }

    fun stop() {
        if (phase != Phase.RECORDING) return
        phase = Phase.ANALYSING
        elapsedMs = (SystemClock.elapsedRealtime() - startedAt).toInt()
        reciter.vm.pauseReciting {
            val duration = capture?.endCapture() ?: 0
            val recorded = captureFile
            if (recorded == null || duration < 500) {
                recorded?.delete()
                captureFile = null
                error = "Nothing usable was recorded. Try again and recite a little longer."
                phase = Phase.READY
            } else {
                takeFile = recorded
                takeMs = duration
                phase = Phase.REVIEW
            }
        }
    }

    LaunchedEffect(phase) {
        if (phase != Phase.RECORDING) return@LaunchedEffect
        while (phase == Phase.RECORDING) {
            delay(200)
            elapsedMs = (SystemClock.elapsedRealtime() - startedAt).toInt()
            if (elapsedMs >= MAX_RECORDING_MS) stop()
        }
    }

    fun send() {
        val file = takeFile ?: return
        val entry = PendingAudio(
            id = UUID.randomUUID().toString(),
            halaqahId = sitting.halaqahId,
            sittingId = sitting.id,
            surahId = target.first,
            ayah = target.second,
            durationMs = takeMs,
            createdAt = System.currentTimeMillis(),
        )
        val named = File(file.parentFile, entry.fileName())
        if (!file.renameTo(named)) {
            error = "Could not save the recording. Check the phone's free space."
            return
        }
        clip.stop()
        HalaqaAudioQueue.enqueue(context, entry)
        onQueued()
        takeFile = null
        takeMs = 0
        captureFile = null
        sent += 1
        error = null
        if (index < portion.lastIndex) {
            onIndex(index + 1)
            phase = Phase.READY
        } else {
            phase = Phase.DONE
        }
    }

    val micGate = rememberMicGate(
        onGranted = { record() },
        onDenied = { error = "Microphone permission is needed to record." },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Cream),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onDismiss, enabled = phase != Phase.RECORDING) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = if (phase == Phase.RECORDING) InkFaint else Ink,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${surah.name} · Ayah ${target.second}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${index + 1} of ${portion.size} · ${sitting.title}",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                )
            }
            when (phase) {
                Phase.RECORDING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(WrongRed),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = formatMs(elapsedMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = WrongRed,
                    )
                }

                Phase.ANALYSING -> Text(
                    text = "Analysing…",
                    style = MaterialTheme.typography.labelMedium,
                    color = Gold,
                )

                else -> if (sent > 0) {
                    Text(
                        text = "$sent sent",
                        style = MaterialTheme.typography.labelSmall,
                        color = Gold,
                    )
                }
            }
        }

        if (page == null || verseIdx < 0) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("This ayah is not on a printed page.", color = InkSoft)
            }
        } else {
            val pageStatuses = remember(page, verseIdx, state.wordStatuses) {
                page.verseIndices.map { realIdx ->
                    if (realIdx == verseIdx) {
                        state.wordStatuses.firstOrNull().orEmpty()
                    } else {
                        emptyList()
                    }
                }
            }
            val followed = remember(state.wordStatuses, phase) {
                if (phase != Phase.RECORDING) {
                    emptySet()
                } else {
                    state.wordStatuses.firstOrNull()
                        .orEmpty()
                        .mapIndexedNotNull { word, status ->
                            if (status != WordStatus.DEFAULT) word else null
                        }
                        .toSet()
                }
            }

            MushafPageView(
                surah = surah,
                page = page,
                statuses = pageStatuses,
                currentVerseIdx = if (phase == Phase.RECORDING) verseIdx else -1,
                breathOn = state.isReciting,
                colors = colors,
                tajweed = false,
                playingIdx = -1,
                qariWord = -1,
                onTapAyah = {},
                onDoubleTapAyah = {},
                followedVerseIdx = if (phase == Phase.RECORDING) verseIdx else -1,
                followedWords = followed,
                modifier = Modifier.weight(1f),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (phase == Phase.READY && portion.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onIndex((index - 1).coerceAtLeast(0)) },
                        enabled = index > 0,
                    ) {
                        Text("‹ Previous", color = Primary)
                    }
                    TextButton(
                        onClick = { onIndex((index + 1).coerceAtMost(portion.lastIndex)) },
                        enabled = index < portion.lastIndex,
                    ) {
                        Text("Next ›", color = Primary)
                    }
                }
            }

            if (phase == Phase.REVIEW) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PrimarySoft)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Your take · ${formatMs(takeMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { takeFile?.let { clip.toggle("take", Uri.fromFile(it).toString()) } }) {
                        Icon(
                            if (clip.playing == "take") Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (clip.playing == "take") "Stop" else "Listen", color = Primary)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = WrongRed,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            if (reciter.warning != null && phase == Phase.READY && error == null) {
                Text(
                    text = reciter.warning.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSoft,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            state.error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = WrongRed,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }

            when (phase) {
                Phase.READY -> Button(
                    onClick = micGate,
                    enabled = reciter.available,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Primary,
                        contentColor = OnPrimary,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Start Recording", fontWeight = FontWeight.SemiBold)
                }

                Phase.RECORDING -> Button(
                    onClick = { stop() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrongRed,
                        contentColor = OnPrimary,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Stop", fontWeight = FontWeight.SemiBold)
                }

                Phase.ANALYSING -> Button(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = OnPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Analysing…", fontWeight = FontWeight.SemiBold)
                }

                Phase.REVIEW -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            clip.stop()
                            takeFile?.delete()
                            takeFile = null
                            takeMs = 0
                            phase = Phase.READY
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp),
                    ) {
                        Text("Record again", color = InkSoft)
                    }
                    Button(
                        onClick = { send() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Primary,
                            contentColor = OnPrimary,
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp),
                    ) {
                        Text("Send", fontWeight = FontWeight.SemiBold)
                    }
                }

                Phase.DONE -> Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Primary,
                        contentColor = OnPrimary,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }

            Text(
                text = when (phase) {
                    Phase.RECORDING -> "Follow the gold. Grades appear after Stop."
                    Phase.REVIEW -> "Green is heard, amber is uncertain, red was missed."
                    Phase.DONE -> "Your recordings send when the phone is online."
                    else -> "Only this ayah goes to your circle's teachers, when you tap Send."
                },
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private enum class Phase { READY, RECORDING, ANALYSING, REVIEW, DONE }

/** The ayat a sitting covers, as (surah, ayah) pairs in mushaf order. */
private fun portionOf(sitting: HalaqaSitting): List<Pair<Int, Int>> {
    val out = mutableListOf<Pair<Int, Int>>()
    var surah = sitting.startSurah
    var ayah = sitting.startAyah
    // A defensive ceiling: a teacher can only enter real ayah numbers, but a
    // malformed range must never build a million-row list on the UI thread.
    while (out.size < 400) {
        if (surah > sitting.endSurah || (surah == sitting.endSurah && ayah > sitting.endAyah)) break
        out += surah to ayah
        val count = surahById(surah)?.ayahCount ?: 286
        if (ayah >= count) {
            surah += 1
            ayah = 1
        } else {
            ayah += 1
        }
    }
    return out
}

/** `83_000` -> `"1:23"`. */
private fun formatMs(ms: Int): String {
    val seconds = (ms / 1_000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

private const val MAX_RECORDING_MS = 180_000

/**
 * A tiny ExoPlayer wrapper for clips.
 *
 * Separate from [com.mutqin.audio.QuranAudioPlayer] on purpose: that player owns
 * a queue, a speed setting and word highlighting for the mushaf. A voice note
 * needs one item at a time, and reusing the reader's player would pause the
 * learner's place in the surah to play their own attempt back.
 */
@Composable
internal fun rememberClipPlayer(): ClipPlayer {
    val context = LocalContext.current
    val player = remember { ClipPlayer(context) }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }
    return player
}

internal class ClipPlayer(private val context: android.content.Context) {

    private var exo: ExoPlayer? = null

    /** The key of the clip that is playing, or null. */
    var playing by mutableStateOf<String?>(null)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    fun toggle(key: String, uri: String) {
        if (playing == key) {
            stop()
            return
        }
        stop()
        error = null
        try {
            val player = exo ?: ExoPlayer.Builder(context).build().apply {
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) stop()
                    }
                })
            }.also { exo = it }
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = true
            playing = key
        } catch (e: Exception) {
            error = e.message ?: "Could not play that recording."
            stop()
        }
    }

    fun stop() {
        runCatching { exo?.stop() }
        playing = null
    }

    fun release() {
        runCatching { exo?.release() }
        exo = null
        playing = null
    }
}
