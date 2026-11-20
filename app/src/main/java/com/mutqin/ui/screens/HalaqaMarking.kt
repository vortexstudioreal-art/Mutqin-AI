package com.mutqin.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.quran.surahById
import com.mutqin.core.recite.WordStatus
import com.mutqin.data.halaqa.HalaqaApi
import com.mutqin.data.halaqa.HalaqaAudio
import com.mutqin.data.halaqa.VerseRecorder
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.MistakeText
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import com.mutqin.ui.theme.WeakText
import com.mutqin.ui.theme.WrongRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * **Teacher marking**: listen to a member's ayah, mark the words, send a verdict.
 *
 * The page is the same printed mushaf the learner recited from, so "the second
 * word of the third line" means the same thing on both screens. A word is tapped
 * once for red (missed), twice for amber (uncertain), and long-pressed to record
 * a spoken comment; the verdict buttons sit at the foot with the grade.
 *
 * ## What is durable
 *
 * Word colours and voice comments are the teacher's working notes and live on
 * this phone for this session. The grade is durable: Submit writes the member's
 * `halaqah_results` row through `grade_recitation` and posts a note naming the
 * words that were marked. That is what the student sees when the circle syncs.
 */
@Composable
internal fun HalaqaMarkingScreen(
    audio: HalaqaAudio,
    memberName: String,
    sittingTitle: String,
    halaqahId: String,
    api: HalaqaApi,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = rememberMarkingPlayer()
    val voice = rememberClipPlayer()

    val surah = remember(audio.surahId) {
        surahById(audio.surahId) ?: bundledSurahs.first()
    }
    val verseIdx = remember(surah, audio.ayah) { surah.indexOfRealAyah(audio.ayah) }
    val page = remember(surah, verseIdx) {
        surah.mushafPages().firstOrNull { verseIdx in it.verseIndices }
    }
    val words = remember(surah, verseIdx) {
        if (verseIdx >= 0) surah.wordsOf(verseIdx) else emptyList()
    }

    var url by remember(audio.id) { mutableStateOf<String?>(null) }
    var loadError by remember(audio.id) { mutableStateOf<String?>(null) }
    var loading by remember(audio.id) { mutableStateOf(true) }

    var marks by remember(audio.id) { mutableStateOf<Map<Int, WordStatus>>(emptyMap()) }
    var verdict by remember(audio.id) { mutableStateOf<Boolean?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showComment by remember { mutableStateOf(false) }
    var voiceWord by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(audio.id) {
        loading = true
        loadError = null
        try {
            val signed = api.signedAudioUrl(audio.objectPath)
            url = signed
            player.load(signed)
        } catch (e: Exception) {
            loadError = e.message ?: "Could not open that recording."
        } finally {
            loading = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { voice.stop() }
    }

    // Position is a clock, not a callback: ExoPlayer does not fire for every
    // frame, and a scrubber that only moves on state changes looks stuck.
    LaunchedEffect(player.playing) {
        while (player.playing) {
            player.tick()
            delay(180)
        }
    }

    val colors = ayahTextColors()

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
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Ink)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "$memberName · ${surah.name} ${audio.ayah}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = sittingTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                )
            }
            Text(
                text = "Marking",
                style = MaterialTheme.typography.labelSmall,
                color = Gold,
            )
        }

        if (page != null) {
            val pageStatuses = remember(page, verseIdx, marks) {
                page.verseIndices.map { realIdx ->
                    if (realIdx == verseIdx) {
                        words.indices.map { marks[it] ?: WordStatus.DEFAULT }
                    } else {
                        emptyList()
                    }
                }
            }
            MushafPageView(
                surah = surah,
                page = page,
                statuses = pageStatuses,
                currentVerseIdx = -1,
                breathOn = false,
                colors = colors,
                tajweed = false,
                playingIdx = -1,
                qariWord = -1,
                onTapAyah = {},
                onDoubleTapAyah = {},
                onWordGesture = { verse, word, gesture ->
                    if (verse == verseIdx) {
                        error = null
                        when (gesture) {
                            WordGesture.TAP -> {
                                val next = when (marks[word]) {
                                    null -> WordStatus.MISSED
                                    WordStatus.MISSED -> WordStatus.WEAK
                                    else -> null
                                }
                                marks = if (next == null) marks - word else marks + (word to next)
                            }

                            WordGesture.DOUBLE_TAP -> {
                                marks = if (marks[word] == WordStatus.WEAK) {
                                    marks - word
                                } else {
                                    marks + (word to WordStatus.WEAK)
                                }
                            }

                            WordGesture.LONG_PRESS -> {
                                voice.stop()
                                voiceWord = word
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        } else {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("This ayah is not on a printed page.", color = InkSoft)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Primary,
                    )
                    Spacer(Modifier.width(2.dp))
                }

                loadError != null -> Text(
                    text = loadError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = WrongRed,
                )

                else -> PlayerBar(
                    player = player,
                    onPlayPause = { player.toggle() },
                    onSeek = { player.seekTo(it) },
                    onSpeed = { player.changeSpeed(it) },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LegendDot(color = MistakeText, label = "missed")
                LegendDot(color = WeakText, label = "unsure")
                Text(
                    text = "tap once · twice · hold to speak",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                )
            }

            error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = WrongRed,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VerdictButton(
                    text = "Mark as Passed",
                    selected = verdict == true,
                    color = CorrectGreen,
                    onClick = { verdict = true },
                    modifier = Modifier.weight(1f),
                )
                VerdictButton(
                    text = "Mark as Needs Revision",
                    selected = verdict == false,
                    color = WrongRed,
                    onClick = { verdict = false },
                    modifier = Modifier.weight(1f),
                )
            }

            OutlinedButton(
                onClick = { showComment = true },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(46.dp),
            ) {
                Text("Add Comment", color = Primary)
            }

            Button(
                onClick = {
                    val passed = verdict ?: return@Button
                    if (submitting) return@Button
                    submitting = true
                    error = null
                    scope.launch {
                        try {
                            val missed = words.indices.count { marks[it] == WordStatus.MISSED }
                            val weak = words.indices.count { marks[it] == WordStatus.WEAK }
                            val total = words.size.coerceAtLeast(1)
                            val score = (
                                ((total - missed - weak * 0.5) / total * 100.0)
                                    .roundToInt()
                                ).coerceIn(0, 100)
                            api.grade(
                                sittingId = audio.sittingId,
                                memberId = audio.userId,
                                surahId = audio.surahId,
                                ayah = audio.ayah,
                                score = score,
                                passed = passed,
                            )
                            val body = buildString {
                                append("${surah.name} ${audio.ayah}: ")
                                append(if (passed) "passed" else "needs revision")
                                append('.')
                                if (marks.isEmpty()) {
                                    append(" No word was marked individually.")
                                } else {
                                    val missedWords = marks.filterValues {
                                        it == WordStatus.MISSED
                                    }.keys.sorted().map { it + 1 }
                                    val weakWords = marks.filterValues {
                                        it == WordStatus.WEAK
                                    }.keys.sorted().map { it + 1 }
                                    if (missedWords.isNotEmpty()) {
                                        append(" Missed word${if (missedWords.size == 1) "" else "s"}: ")
                                        append(missedWords.joinToString(", "))
                                        append('.')
                                    }
                                    if (weakWords.isNotEmpty()) {
                                        append(" Unclear word${if (weakWords.size == 1) "" else "s"}: ")
                                        append(weakWords.joinToString(", "))
                                        append('.')
                                    }
                                }
                            }
                            runCatching {
                                api.addNote(
                                    halaqahId = halaqahId,
                                    body = body,
                                    sittingId = audio.sittingId,
                                    memberId = audio.userId,
                                )
                            }
                            onNotice("Grade sent to $memberName.")
                            onBack()
                        } catch (e: Exception) {
                            error = e.message ?: "Could not send the grade."
                        } finally {
                            submitting = false
                        }
                    }
                },
                enabled = verdict != null && !submitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Primary,
                    contentColor = OnPrimary,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(50.dp),
            ) {
                if (submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = OnPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Submit Grade", fontWeight = FontWeight.SemiBold)
            }

            Text(
                text = "The grade and written note reach $memberName with the circle. " +
                    "Word colours and voice notes stay on this phone.",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }

    if (showComment) {
        MarkingCommentDialog(
            api = api,
            halaqahId = halaqahId,
            sittingId = audio.sittingId,
            memberId = audio.userId,
            onDismiss = { showComment = false },
            onSaved = {
                showComment = false
                onNotice("Note sent to $memberName.")
            },
        )
    }

    val word = voiceWord
    if (word != null && word in words.indices) {
        VoiceCommentDialog(
            word = words[word],
            wordNumber = word + 1,
            clip = voice,
            onDismiss = { voiceWord = null },
        )
    }
}

/** A teacher's verdict, visibly selected when it is the one that will be sent. */
@Composable
private fun VerdictButton(
    text: String,
    selected: Boolean,
    color: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selected) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = color,
                contentColor = OnPrimary,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = modifier.height(48.dp),
        ) {
            Text(text, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(14.dp),
            modifier = modifier.height(48.dp),
        ) {
            Text(text, color = color, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun LegendDot(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(end = 10.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSoft)
    }
}

/** Play/pause, a scrubber and the four speeds a teacher asked for. */
@Composable
private fun PlayerBar(
    player: MarkingPlayer,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onSpeed: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPlayPause) {
                Icon(
                    imageVector = if (player.playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = if (player.playing) "Pause" else "Play",
                    tint = Primary,
                )
            }
            Text(
                text = "${formatMs(player.positionMs.toInt())} / " +
                    formatMs(player.durationMs.toInt()),
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                modifier = Modifier.width(92.dp),
            )
            Slider(
                value = player.positionMs.toFloat(),
                onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..player.durationMs.coerceAtLeast(1L).toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = Primary,
                    activeTrackColor = Primary,
                    inactiveTrackColor = PrimarySoft,
                ),
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (speed in listOf(0.5f, 1f, 1.25f, 1.5f)) {
                val selected = kotlin.math.abs(player.speed - speed) < 0.01f
                Text(
                    text = if (speed == 1f) "1×" else "${speed}×",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) OnPrimary else InkSoft,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Primary else PrimarySoft)
                        .clickable { onSpeed(speed) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun MarkingCommentDialog(
    api: HalaqaApi,
    halaqahId: String,
    sittingId: String,
    memberId: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var body by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Add a note", color = Ink) },
        text = {
            Column {
                Text(
                    text = "This is private to the student and the circle's teachers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSoft,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it.take(2000) },
                    label = { Text("Note") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = WrongRed,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && body.trim().isNotEmpty(),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            api.addNote(
                                halaqahId = halaqahId,
                                body = body,
                                sittingId = sittingId,
                                memberId = memberId,
                            )
                            onSaved()
                        } catch (e: Exception) {
                            error = e.message ?: "Could not save the note."
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(if (busy) "Saving…" else "Save", color = Primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Cancel", color = InkSoft)
            }
        },
    )
}

/**
 * A spoken remark on one word.
 *
 * The backend has no word-level voice table yet, so the take is played here and
 * stays on this phone; the written note is the part that reaches the student.
 * The screen says so rather than implying a delivery that cannot happen.
 */
@Composable
private fun VoiceCommentDialog(
    word: String,
    wordNumber: Int,
    clip: ClipPlayer,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val recorder = remember { VerseRecorder(context) }
    var recording by remember { mutableStateOf(false) }
    var takes by remember { mutableStateOf<List<VerseRecorder.Recording>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var elapsed by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            recorder.cancel()
            clip.stop()
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            delay(200)
            elapsed += 200
            if (elapsed >= 60_000) {
                recording = false
                recorder.stop()?.let { takes = takes + it }
            }
        }
    }

    fun stop() {
        recording = false
        val take = recorder.stop()
        if (take == null) {
            error = "That was too short. Hold while you speak."
        } else {
            takes = takes + take
            error = null
        }
        elapsed = 0
    }

    AlertDialog(
        onDismissRequest = { if (!recording) onDismiss() },
        title = { Text("Voice comment · word $wordNumber", color = Ink) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = word,
                    style = MaterialTheme.typography.titleMedium,
                    color = Primary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "The take plays instantly on this phone. The backend has no " +
                        "word-level voice store yet, so save the point as a written note " +
                        "if the student needs it later.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSoft,
                )
                takes.forEachIndexed { index, take ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(PrimarySoft)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Take ${index + 1} · ${formatMs(take.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                clip.toggle(
                                    "voice-$index",
                                    Uri.fromFile(take.file).toString(),
                                )
                            },
                        ) {
                            Text(
                                if (clip.playing == "voice-$index") "Stop" else "Play",
                                color = Primary,
                            )
                        }
                    }
                }
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = WrongRed)
                }
            }
        },
        confirmButton = {
            if (recording) {
                Button(
                    onClick = { stop() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrongRed,
                        contentColor = OnPrimary,
                    ),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop ${formatMs(elapsed)}")
                }
            } else {
                Button(
                    onClick = {
                        clip.stop()
                        error = null
                        if (recorder.start()) {
                            recording = true
                            elapsed = 0
                        } else {
                            error = "The microphone is busy. Close other recording apps."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Primary,
                        contentColor = OnPrimary,
                    ),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (takes.isEmpty()) "Record" else "Record again")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !recording) {
                Text("Close", color = InkSoft)
            }
        },
    )
}

/** `83_000` -> `"1:23"`. */
private fun formatMs(ms: Int): String {
    val seconds = (ms / 1_000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
private fun rememberMarkingPlayer(): MarkingPlayer {
    val context = LocalContext.current
    val player = remember { MarkingPlayer(context) }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }
    return player
}

/**
 * ExoPlayer with the three things marking needs: speed, a position to scrub,
 * and one item at a time.
 */
private class MarkingPlayer(private val context: Context) {

    private var exo: ExoPlayer? = null
    private var loaded: String? = null

    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var speed by mutableStateOf(1f)
        private set

    fun load(uri: String) {
        if (loaded == uri) return
        loaded = uri
        val player = exo ?: ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playing = isPlaying
                    if (isPlaying) tick()
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) playing = false
                    if (state == Player.STATE_READY) tick()
                }
            })
        }.also { exo = it }
        player.setMediaItem(MediaItem.fromUri(uri))
        player.setPlaybackSpeed(speed)
        player.prepare()
    }

    fun toggle() {
        val player = exo ?: return
        if (player.isPlaying) player.pause() else player.play()
        tick()
    }

    fun seekTo(ms: Long) {
        val player = exo ?: return
        player.seekTo(ms.coerceAtLeast(0L))
        positionMs = ms.coerceAtLeast(0L)
    }

    fun changeSpeed(value: Float) {
        speed = value
        exo?.setPlaybackSpeed(value)
    }

    fun tick() {
        val player = exo ?: return
        positionMs = player.currentPosition.coerceAtLeast(0L)
        val total = player.duration
        if (total > 0) durationMs = total
    }

    fun release() {
        runCatching { exo?.release() }
        exo = null
        playing = false
    }
}
