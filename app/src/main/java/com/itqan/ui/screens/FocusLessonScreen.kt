package com.itqan.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itqan.audio.rememberAudioPlayer
import com.itqan.core.hifz.FOCUS_MIN_LISTEN_PLAYS
import com.itqan.core.hifz.FOCUS_PASS_MARK
import com.itqan.core.hifz.FocusLesson
import com.itqan.core.hifz.FocusStage
import com.itqan.core.hifz.advance
import com.itqan.core.hifz.grade
import com.itqan.core.hifz.listened
import com.itqan.core.hifz.restart
import com.itqan.core.quran.Surah
import com.itqan.core.recite.WordStatus
import com.itqan.ui.components.AppCard
import com.itqan.ui.components.DraggableMicButton
import com.itqan.ui.components.PageScaffold
import com.itqan.ui.components.ProgressBar
import com.itqan.ui.theme.CorrectGreen
import com.itqan.ui.theme.CorrectGreenBg
import com.itqan.ui.theme.Gold
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkFaint
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.OnPrimary
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.PrimarySoft
import com.itqan.ui.theme.WrongRed
import com.itqan.ui.theme.WrongRedBg

/**
 * **The lesson**: one ladder, whatever the flow.
 *
 * Deep Focus passes a single-ayah group, Full Flow passes a group sized by the
 * learner's daily time. Everything visible here is driven by [FocusLesson], so
 * the two flows cannot drift apart: Listen, Echo, Fill, Recall, with only a
 * passed Recall credited.
 *
 * The screen is full-screen on purpose. A learner in the middle of recall should
 * not be one stray tap from a tab bar; the back arrow is the only way out, and
 * the microphone floats above the text rather than being docked to a footer.
 */
@Composable
internal fun FocusLessonScreen(
    surah: Surah,
    verses: List<Int>,
    modeLabel: String,
    onBack: () -> Unit,
    onCredited: (score: Int, durationSeconds: Int) -> Unit,
    onNext: () -> Unit,
    nextLabel: String,
) {
    val player = rememberAudioPlayer()
    val colors = ayahTextColors()
    val markers = remember(surah) { ayahInlineContent(surah) }
    val offset = verses.first()

    var lesson by remember(verses) { mutableStateOf(FocusLesson(verses)) }
    var lastScore by remember(verses) { mutableStateOf<Int?>(null) }
    var playIndex by remember(verses) { mutableIntStateOf(-1) }
    var playingAll by remember(verses) { mutableStateOf(false) }
    val startedAt = remember(verses) { SystemClock.elapsedRealtime() }

    val reciter = rememberVerseRangeReciter(surah, verses.first(), verses.last())
    val state by reciter.vm.state.collectAsStateWithLifecycle()

    val micGate = rememberMicGate(
        onGranted = { reciter.vm.toggle() },
        onDenied = { reciter.vm.reportPermissionDenied() },
    )

    DisposableEffect(verses) {
        onDispose {
            reciter.vm.pauseReciting()
            player.stop()
        }
    }

    // Sequential playback: one ayah at a time, moving on when ExoPlayer reports
    // the track has ended (`playing` becomes null).
    LaunchedEffect(playingAll, player.playing, verses) {
        if (!playingAll) return@LaunchedEffect
        if (player.playing != null) return@LaunchedEffect
        val next = playIndex + 1
        if (next >= verses.size) {
            playingAll = false
            return@LaunchedEffect
        }
        playIndex = next
        player.toggle(surah, verses[next])
    }

    fun elapsedSeconds(): Int =
        ((SystemClock.elapsedRealtime() - startedAt) / 1000L).toInt().coerceAtLeast(0)

    fun togglePlay() {
        if (playingAll) {
            playingAll = false
            player.stop()
        } else {
            playIndex = -1
            playingAll = true
            // One tap is one pass through the group; the learner may repeat it
            // as often as they like, and three passes unlock Echo.
            lesson = lesson.listened()
        }
    }

    fun check() {
        reciter.vm.pauseReciting()
        // Pausing is what grades the closing words, so read the engine's value
        // rather than this frame's collected copy.
        val score = groupScore(reciter.vm.state.value.wordStatuses, offset, verses)
        lastScore = score
        val before = lesson
        lesson = lesson.grade(score / 100.0)
        if (lesson.stage != before.stage) reciter.vm.reset()
        if (lesson.credited && !before.credited) onCredited(score, elapsedSeconds())
    }

    fun selfMark() {
        lastScore = 100
        val before = lesson
        lesson = lesson.grade(1.0)
        if (lesson.credited && !before.credited) onCredited(100, elapsedSeconds())
    }

    val hidden = lesson.hiddenShare > 0f
    val texts = remember(
        verses,
        lesson.stage,
        lesson.fillStep,
        state.wordStatuses,
        state.currentVerseIdx,
        state.isReciting,
        colors,
    ) {
        verses.associateWith { idx ->
            if (hidden) {
                buildLessonAyah(
                    surah = surah,
                    verseIdx = idx,
                    hiddenShare = lesson.hiddenShare,
                    colors = colors,
                    markers = markers,
                )
            } else {
                buildAyahText(
                    surah = surah,
                    verseIdx = idx,
                    statuses = if (lesson.stage == FocusStage.ECHO) {
                        state.wordStatuses.getOrNull(idx - offset)
                    } else {
                        null
                    },
                    currentVerseIdx = if (state.isReciting) state.currentVerseIdx + offset else -1,
                    breathOn = true,
                    colors = colors,
                )
            }
        }
    }

    val title = if (verses.size == 1) {
        "Ayah ${surah.realAyahOf(verses.first())}"
    } else {
        "Ayat ${surah.realAyahOf(verses.first())}–${surah.realAyahOf(verses.last())}"
    }

    Box(Modifier.fillMaxSize()) {
        PageScaffold(
            title = "Memorise",
            subtitle = "$modeLabel · ${surah.name}",
            headerAccessory = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Primary,
                        )
                    }
                    Text(
                        text = surah.nameArabic,
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                    )
                }
            },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = LIST_BOTTOM_PADDING),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    AppCard(container = PrimarySoft) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Primary,
                                )
                                Text(
                                    text = if (verses.size == 1) {
                                        "1 ayah"
                                    } else {
                                        "${verses.size} ayat"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSoft,
                                )
                            }
                            Row(
                                modifier = Modifier.padding(top = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FocusStage.entries.forEach { entry ->
                                    StageDot(
                                        label = entry.title,
                                        state = when {
                                            lesson.credited || entry.ordinal < lesson.stage.ordinal -> "done"
                                            entry == lesson.stage -> "current"
                                            else -> "ahead"
                                        },
                                    )
                                }
                            }
                            ProgressBar(
                                progress = when {
                                    lesson.credited -> 1f
                                    else -> lesson.stage.ordinal / (FocusStage.entries.size - 1f)
                                },
                                modifier = Modifier.padding(top = 10.dp),
                                progressColor = Primary,
                            )
                        }
                    }
                }

                if (!reciter.available) {
                    item {
                        LessonNote(
                            text = "No Arabic speech engine is ready. You can still work the " +
                                "ladder and mark each round yourself; More → Speech Engine " +
                                "adds the offline model that grades it.",
                            tone = Gold,
                        )
                    }
                } else if (reciter.warning != null) {
                    item { LessonNote(text = reciter.warning!!, tone = Gold) }
                }

                item {
                    AppCard {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = lesson.stage.title.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Gold,
                                )
                                if (lesson.stage == FocusStage.FILL) {
                                    Text(
                                        text = "Round ${lesson.fillRound} · " +
                                            "${(lesson.hiddenShare * 100).toInt()}% hidden",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Primary,
                                    )
                                } else if (lesson.stage == FocusStage.RECALL) {
                                    Text(
                                        text = "100% hidden",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Primary,
                                    )
                                }
                            }

                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    verses.forEach { idx ->
                                        AyahText(
                                            text = texts.getValue(idx),
                                            inlineContent = markers,
                                        )
                                    }
                                }
                            }

                            Text(
                                text = stageDetail(lesson, verses.size),
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoft,
                                textAlign = TextAlign.Center,
                            )

                            Spacer(Modifier.height(14.dp))

                            when {
                                lesson.credited -> {
                                    SuccessBlock(
                                        title = if (verses.size == 1) {
                                            "MashaAllah — ayah credited."
                                        } else {
                                            "MashaAllah — all ${verses.size} ayat credited."
                                        },
                                        onNext = onNext,
                                        nextLabel = nextLabel,
                                    )
                                }

                                lesson.stage == FocusStage.LISTEN -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedButton(onClick = ::togglePlay) {
                                            Icon(
                                                imageVector = if (playingAll) {
                                                    Icons.Filled.Pause
                                                } else {
                                                    Icons.Filled.PlayArrow
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (playingAll) "Playing" else "Play Qari")
                                        }
                                        Button(
                                            onClick = { lesson = lesson.advance() },
                                            enabled = lesson.canAdvance,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Primary,
                                                contentColor = OnPrimary,
                                            ),
                                        ) {
                                            Text("Next")
                                        }
                                    }
                                    Text(
                                        text = if (lesson.playsRemaining > 0) {
                                            "Played ${lesson.plays} of $FOCUS_MIN_LISTEN_PLAYS — " +
                                                "${lesson.playsRemaining} more listen" +
                                                (if (lesson.playsRemaining == 1) "" else "s") +
                                                " before Echo."
                                        } else {
                                            "Three listens done. Echo is ready."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (lesson.canAdvance) CorrectGreen else InkFaint,
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                }

                                lesson.stage == FocusStage.ECHO -> {
                                    Text(
                                        text = if (state.isReciting) {
                                            "Listening — recite along, then tap Next."
                                        } else {
                                            "Tap the floating mic, then recite along with the Qari."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (state.isReciting) CorrectGreen else InkSoft,
                                        textAlign = TextAlign.Center,
                                    )
                                    Button(
                                        onClick = {
                                            reciter.vm.pauseReciting()
                                            reciter.vm.reset()
                                            lesson = lesson.advance()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Primary,
                                            contentColor = OnPrimary,
                                        ),
                                        modifier = Modifier.padding(top = 10.dp),
                                    ) {
                                        Text("Next: Fill")
                                    }
                                }

                                else -> {
                                    // Fill and Recall are graded. The mic is the
                                    // grader; the self-mark is the honest exit
                                    // when the device has no Arabic model.
                                    if (reciter.available) {
                                        Text(
                                            text = if (state.isReciting) {
                                                "Reciting. Tap Check when you finish."
                                            } else {
                                                "Tap the floating mic, recite" +
                                                    if (lesson.stage == FocusStage.RECALL) {
                                                        " the whole group from memory"
                                                    } else {
                                                        " and complete the hidden words"
                                                    } +
                                                    ", then tap Check."
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (state.isReciting) CorrectGreen else InkSoft,
                                            textAlign = TextAlign.Center,
                                        )
                                    } else {
                                        Text(
                                            text = "Recite it aloud, then mark it yourself. " +
                                                "The ladder still works without a grader.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = InkSoft,
                                            textAlign = TextAlign.Center,
                                        )
                                    }

                                    lastScore?.let { score ->
                                        ScoreNote(
                                            score = score,
                                            passMark = (FOCUS_PASS_MARK * 100).toInt(),
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.padding(top = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        OutlinedButton(onClick = ::togglePlay) {
                                            Text(if (playingAll) "Stop" else "Hear it")
                                        }
                                        if (reciter.available) {
                                            Button(
                                                onClick = ::check,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Primary,
                                                    contentColor = OnPrimary,
                                                ),
                                            ) {
                                                Text("Check")
                                            }
                                        } else {
                                            Button(
                                                onClick = ::selfMark,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Primary,
                                                    contentColor = OnPrimary,
                                                ),
                                            ) {
                                                Text("I recited it")
                                            }
                                        }
                                    }

                                    if (reciter.available) {
                                        TextButton(onClick = ::selfMark) {
                                            Text("Mark as done without grading", color = InkFaint)
                                        }
                                    }

                                    state.error?.let { message ->
                                        Text(
                                            text = message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = WrongRed,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(top = 8.dp),
                                        )
                                    }
                                }
                            }

                            if (lesson.stage == FocusStage.RECALL && !lesson.credited) {
                                Text(
                                    text = "Only a passed Recall is credited.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkFaint,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }

                if (lesson.stage != FocusStage.LISTEN && !lesson.credited) {
                    item {
                        TextButton(
                            onClick = {
                                reciter.vm.pauseReciting()
                                reciter.vm.reset()
                                lesson = lesson.restart()
                                lastScore = null
                                playingAll = false
                                player.stop()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Start this group again", color = InkFaint)
                        }
                    }
                }
            }
        }

        if (lesson.stage != FocusStage.LISTEN && !lesson.credited) {
            DraggableMicButton(
                isListening = state.isReciting,
                isPaused = state.isPaused,
                isUstadhSpeaking = state.ustadhSpeaking,
                enabled = true,
                onStartStop = {
                    if (state.ustadhSpeaking) reciter.vm.skipUstadh() else micGate()
                },
                onPause = reciter.vm::pauseReciting,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = NAV_BAR_CLEARANCE),
            )
        }
    }
}

/** The stage's own sentence, so the learner knows what this round asks. */
private fun stageDetail(lesson: FocusLesson, count: Int): String = when (lesson.stage) {
    FocusStage.LISTEN -> "Hear the Qari at least three times. The melody carries the words."
    FocusStage.ECHO -> "Recite along with the mic open. Speed does not matter."
    FocusStage.FILL -> if (count == 1) {
        "Complete the hidden words. Each pass hides more."
    } else {
        "Complete the hidden words across all $count ayat. Each pass hides more."
    }
    FocusStage.RECALL -> if (count == 1) {
        "Read the whole ayah with every word hidden."
    } else {
        "Read all $count ayat with every word hidden."
    }
}

/** One dot per stage: done, current, or ahead. */
@Composable
private fun StageDot(label: String, state: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                when (state) {
                    "current" -> Primary
                    "done" -> CorrectGreenBg
                    else -> InkFaint.copy(alpha = 0.10f)
                },
            )
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(
                    when (state) {
                        "current" -> MaterialTheme.colorScheme.onPrimary
                        "done" -> CorrectGreen
                        else -> InkFaint.copy(alpha = 0.5f)
                    },
                ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = when (state) {
                "current" -> MaterialTheme.colorScheme.onPrimary
                "done" -> CorrectGreen
                else -> InkFaint
            },
        )
    }
}

/** The same quiet note treatment as Salah: engine state, never an alarm. */
@Composable
private fun LessonNote(text: String, tone: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tone.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = tone,
        )
    }
}

@Composable
private fun ScoreNote(score: Int, passMark: Int) {
    val passed = score >= passMark
    Box(
        modifier = Modifier
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (passed) CorrectGreenBg else WrongRedBg)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = if (passed) {
                "$score% — passed."
            } else {
                "$score% — need $passMark%. Listen once more, then try again."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (passed) CorrectGreen else WrongRed,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SuccessBlock(title: String, onNext: () -> Unit, nextLabel: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            Icons.Filled.Check,
            contentDescription = null,
            tint = CorrectGreen,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = CorrectGreen,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = "Recorded in today's plan.",
            style = MaterialTheme.typography.labelSmall,
            color = InkSoft,
            modifier = Modifier.padding(top = 2.dp),
        )
        Button(
            onClick = onNext,
            colors = ButtonDefaults.buttonColors(
                containerColor = Primary,
                contentColor = OnPrimary,
            ),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Text(nextLabel)
        }
    }
}

/**
 * One ayah in the lesson, with a scatter of words hidden.
 *
 * The first word always stays visible during Fill: it is the anchor that tells
 * the learner which ayah they are in, and without it "complete the sentence" is
 * indistinguishable from Recall. At 100% hidden even that goes.
 */
private fun buildLessonAyah(
    surah: Surah,
    verseIdx: Int,
    hiddenShare: Float,
    colors: AyahTextColors,
    markers: Map<String, InlineTextContent>,
): AnnotatedString {
    if (hiddenShare >= 1f) {
        return buildHiddenAyah(surah, verseIdx, 0f, colors)
    }

    val words = surah.wordsOf(verseIdx)
    val hideCount = (words.size * hiddenShare).toInt().coerceIn(0, words.size)
    // Deterministic scatter: same ayah always hides the same words, but they
    // are spread through the line rather than chopped off the end.
    val hidden = if (hideCount == 0) {
        emptySet()
    } else {
        words.indices
            .filter { it > 0 }
            .sortedBy { (it * 7919 + verseIdx * 104729) % 1009 }
            .take(hideCount)
            .toSet()
    }

    return buildAnnotatedString {
        words.forEachIndexed { index, word ->
            if (index in hidden) {
                pushStyle(
                    SpanStyle(
                        color = colors.missed.copy(alpha = 0.45f),
                        background = colors.currentHighlight.copy(alpha = 0.5f),
                        fontWeight = FontWeight.Medium,
                    ),
                )
                append("▬".repeat((word.length / 2).coerceIn(1, 7)))
                pop()
            } else {
                append(word)
            }
            append(' ')
        }
        if (!surah.isBismillah(verseIdx)) {
            appendInlineContent(
                id = ayahMarkerId(verseIdx),
                alternateText = toArabicDigits(surah.realAyahOf(verseIdx)),
            )
        }
        append("   ")
    }
}

/** Overall grade across the lesson's ayat, as a percentage. */
private fun groupScore(
    statuses: List<List<WordStatus>>,
    offset: Int,
    verses: List<Int>,
): Int = scoreOf(verses.flatMap { idx -> statuses.getOrNull(idx - offset).orEmpty() })
