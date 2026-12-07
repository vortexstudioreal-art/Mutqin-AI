package com.mutqin.ui.screens

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mutqin.audio.rememberAudioPlayer
import com.mutqin.core.ajr.LessonAward
import com.mutqin.core.hifz.FOCUS_MIN_LISTEN_PLAYS
import com.mutqin.core.hifz.FOCUS_PASS_MARK
import com.mutqin.core.hifz.FocusLesson
import com.mutqin.core.hifz.FocusStage
import com.mutqin.core.hifz.LessonCoach
import com.mutqin.core.hifz.advance
import com.mutqin.core.hifz.grade
import com.mutqin.core.hifz.listened
import com.mutqin.core.hifz.repair
import com.mutqin.core.hifz.restart
import com.mutqin.core.learning.AdaptiveConfig
import com.mutqin.core.learning.ErrorKind
import com.mutqin.core.learning.FatigueLevel
import com.mutqin.core.learning.LearningEvent
import com.mutqin.core.learning.PassageState
import com.mutqin.core.learning.advance as advanceAdaptive
import com.mutqin.core.learning.afterPass
import com.mutqin.core.learning.afterRepair
import com.mutqin.core.learning.fatigueOf
import com.mutqin.core.learning.phaseOf
import com.mutqin.core.quran.Surah
import com.mutqin.core.recite.WordStatus
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.DraggableMicButton
import com.mutqin.ui.components.MemmuMascot
import com.mutqin.ui.components.MemmuMood
import com.mutqin.ui.components.ProgressBar
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.CorrectGreenBg
import com.mutqin.ui.theme.CardAlt
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import com.mutqin.ui.theme.WrongRed
import com.mutqin.ui.theme.WrongRedBg
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * **The lesson**: one ladder, whatever the flow.
 *
 * Deep Focus passes a single-ayah group, Full Flow passes a group sized by the
 * learner's daily time. Everything visible here is driven by [FocusLesson], so
 * the two flows cannot drift apart: Listen, Echo, Fill, Recall, with only a
 * passed Recall credited.
 *
 * The screen is full-screen on purpose. A learner in the middle of recall should
 * not be one stray tap from a tab bar, and there is no page header eating the
 * top third of the screen: a compact row holds the sitting's countdown and one
 * close button, and the ayah starts directly underneath it. The countdown is
 * the time the learner committed to minus what today's recorded sittings have
 * already spent — it starts only once the pre-lesson revision gate is passed, so
 * revision does not consume the new memorisation's allowance.
 */
@Composable
internal fun FocusLessonScreen(
    surah: Surah,
    verses: List<Int>,
    modeLabel: String,
    /** Committed daily seconds still ahead when this lesson opens. */
    remainingSeconds: Int,
    onBack: () -> Unit,
    onCredited: (score: Int, durationSeconds: Int) -> LessonAward?,
    onNext: () -> Unit,
    nextLabel: String,
) {
    val player = rememberAudioPlayer()
    val colors = ayahTextColors()
    val markers = remember(surah) { ayahInlineContent(surah) }
    val offset = verses.first()

    // The recitation is offline by design, so a lesson that has never downloaded
    // this surah must be able to start that download where the learner is,
    // rather than sending them to the reading page and back.
    val context = LocalContext.current
    val audioStore = remember(context) { com.mutqin.audio.AudioStoreHolder.get(context) }
    val downloadState = audioStore.downloads[surah.id]
    val audioRevision = audioStore.revision

    var lesson by remember(verses) { mutableStateOf(FocusLesson(verses)) }
    var lastScore by remember(verses) { mutableStateOf<Int?>(null) }
    // The adaptive engine already owns a passage's memory: how many attempts on
    // this ayah have failed, how weak it is, when it is due for review. The
    // lesson asks it after every failed round whether to repair, rather than
    // running the same rung a third time. Keyed on the group, so a new ayah
    // starts with a clean passage.
    val adaptiveConfig = remember { AdaptiveConfig() }
    val store = remember(context) { com.mutqin.data.StoreHolder.get(context) }
    val passageId = remember(surah.id, verses) {
        "${surah.id}:${verses.first()}-${verses.last()}"
    }
    var adaptive by remember(passageId) {
        mutableStateOf(
            // A saved passage is only reused when it is this passage: another
            // group's weaknesses must never arrive with a fresh lesson.
            store.passageState?.takeIf { it.passageId == passageId }
                ?: PassageState(
                    passageId = passageId,
                    surahId = surah.id,
                    verses = verses,
                ),
        )
    }
    // Every graded round of this sitting, in order — what fatigue is read from.
    val gradedEvents = remember(passageId) { mutableStateListOf<LearningEvent>() }
    var fatigue by remember(passageId) { mutableStateOf(FatigueLevel.FRESH) }

    // The engine's memory is written after every round, so closing the app
    // mid-passage keeps the word heat and the repair history.
    LaunchedEffect(adaptive) { store.passageState = adaptive }

    var award by remember(verses) { mutableStateOf<LessonAward?>(null) }
    var playingAll by remember(verses) { mutableStateOf(false) }
    var qariRepeats by remember(verses) { mutableIntStateOf(3) }
    var autoPlayed by remember(verses) { mutableStateOf(false) }
    val startedAt = remember(verses) { SystemClock.elapsedRealtime() }

    // Never drop the learner straight into a playing Qari. Entering the lesson
    // used to start the audio in the same frame as the screen, so on a slow
    // device the recitation was already under way before the lesson appeared.
    // A short preparing screen — MEMMU with a fact about the Quran — gives the
    // page, the audio queue and the engine a moment, and starts the lesson on
    // purpose rather than by accident.
    // Keyed on the surah as well as the group: a lesson that arrives from another
    // surah must show its skeleton, not reuse the previous lesson's ready flag.
    var preparing by remember(surah.id, verses) { mutableStateOf(true) }
    var factIndex by remember(surah.id, verses) { mutableIntStateOf(0) }
    LaunchedEffect(surah.id, verses) {
        delay(1_800)
        preparing = false
    }
    LaunchedEffect(preparing) {
        while (preparing) {
            delay(2_400)
            factIndex = (factIndex + 1) % LESSON_FACTS.size
        }
    }

    // One tick a second moves the countdown. It is display state only; the
    // duration recorded on credit is measured from the same `startedAt`, so the
    // number on screen and the number saved cannot disagree.
    var clockTick by remember(verses) { mutableIntStateOf(0) }
    LaunchedEffect(verses) {
        while (true) {
            delay(1_000)
            clockTick++
        }
    }

    val audioReady = remember(audioRevision, surah.id, verses) {
        verses.all { audioStore.isDownloaded(surah, it) }
    }

    // The download finishes while the learner is on this screen; the refusal
    // that sent them to fetch the audio is no longer true.
    LaunchedEffect(audioReady) {
        if (audioReady) player.clearError()
    }

    // Entering the lesson is the Listen stage: the Qari starts once on his own,
    // so the first thing the learner does is hear the ayah rather than hunt for
    // a play button. A missing download leaves the dock to say so instead of
    // pretending to play.
    LaunchedEffect(audioReady, preparing) {
        if (audioReady && !preparing && !autoPlayed) {
            autoPlayed = true
            playingAll = true
            player.playRange(surah, verses, repeatCountPasses = 1)
        }
    }

    // MEMMU's listening face follows the voice. The transcript only settles in
    // chunks, so each new word or final chunk strikes a small pulse that decays;
    // that is what makes the eyes and mouth move with the recitation instead of
    // looping a wave.
    val reciter = rememberVerseRangeReciter(surah, verses.first(), verses.last())
    val state by reciter.vm.state.collectAsStateWithLifecycle()

    // A new lesson starts from nothing. The recogniser and the coloured words
    // belong to the round that just ended; leaving them in place is what made a
    // fresh lesson show the previous result before its skeleton.
    LaunchedEffect(surah.id, verses) {
        reciter.vm.reset()
    }
    val voicePulse = remember { Animatable(0f) }
    LaunchedEffect(state.transcript, state.currentWordIdx, state.isReciting) {
        if (state.isReciting && (state.transcript.isNotBlank() || state.currentWordIdx > 0)) {
            voicePulse.snapTo(1f)
            voicePulse.animateTo(0f, animationSpec = tween(durationMillis = 900))
        } else if (!state.isReciting) {
            voicePulse.snapTo(0f)
        }
    }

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

    // The ladder owns Check, so the revision loop must not auto-pause or speak
    // its generic "carry on from ayah..." line over a stage. The ViewModel is
    // scoped to this screen, so it stays a lesson VM for its whole life.
    LaunchedEffect(reciter.vm) { reciter.vm.setLessonMode(true) }

    // A pass through the group is a listen, whoever started it: the learner may
    // tap Play once with Repeat 3 and the ladder must still count three.
    LaunchedEffect(player.completedPasses) {
        if (player.completedPasses > 0) lesson = lesson.listened()
    }

    // The queue ends on its own; the button has to agree with the player rather
    // than keep saying "Playing" over silence.
    LaunchedEffect(player.playing) {
        if (player.playing == null) playingAll = false
    }

    fun elapsedSeconds(): Int =
        ((SystemClock.elapsedRealtime() - startedAt) / 1000L).toInt().coerceAtLeast(0)

    // Read `clockTick` so composition follows the countdown. Subtracting from
    // the committed remainder rather than from a fresh full sitting means a
    // learner who already practised today sees what is genuinely left.
    val remaining = remember(clockTick, verses) {
        (remainingSeconds - elapsedSeconds()).coerceAtLeast(0)
    }

    fun togglePlay() {
        if (playingAll) {
            playingAll = false
            player.stop()
        } else {
            playingAll = true
            player.playRange(surah, verses, repeatCountPasses = qariRepeats)
        }
    }

    fun check() {
        if (state.isDecoding) return
        val before = lesson
        reciter.vm.pauseReciting {
            // By now the engine has decoded the closing words and published
            // them; reading the view-model's own value is the settled result,
            // not a stale frame.
            val settled = reciter.vm.state.value
            val score = groupScore(settled.wordStatuses, offset, verses)
            lastScore = score
            val passed = score >= (FOCUS_PASS_MARK * 100).toInt()
            val at = System.currentTimeMillis()
            val accuracy = score / 100.0
            gradedEvents += LearningEvent.AyahRecited(verses.first(), accuracy, at)
            fatigue = fatigueOf(gradedEvents, at, adaptiveConfig)

            // Ask the engine what this round means. A miss names the words that
            // slipped first, so the heatmap learns *where* inside the ayah the
            // trouble is; then the round itself is counted. Two failed attempts
            // on the same rung are a persistent weakness, and the answer to that
            // is Repair — hear and echo the ayah again — not a third identical
            // test.
            var engine = adaptive
            if (!passed) {
                wordErrors(settled.wordStatuses, offset, verses).forEach { slip ->
                    engine = advanceAdaptive(
                        state = engine,
                        event = LearningEvent.WordError(
                            ayah = slip.first,
                            word = slip.second,
                            kind = slip.third,
                            at = at,
                        ),
                        config = adaptiveConfig,
                    ).state
                }
                engine = advanceAdaptive(
                    state = engine,
                    event = LearningEvent.AyahRecited(verses.first(), accuracy, at),
                    config = adaptiveConfig,
                ).state
            } else {
                // A clean round decays the ayah's penalty rather than erasing
                // the passage's memory. Wiping the whole state would forget
                // every repaired ayah and every hot word the moment one round
                // went well, which is the opposite of adaptive.
                engine = engine.afterPass(verses.first(), adaptiveConfig)
            }
            val needsRepair = !passed &&
                engine.failedAttempts >= adaptiveConfig.repairAfterFailedAttempts
            // The misses that caused the repair are spent on it. Without this
            // the counter stays full, and one slip after the repair would send
            // the learner straight back into Repair again.
            adaptive = if (needsRepair) engine.afterRepair() else engine
            val after = if (needsRepair) before.repair() else before.grade(score / 100.0)
            lesson = after
            if (after.stage != before.stage) reciter.vm.reset()
            if (after.credited && !before.credited) {
                award = onCredited(score, elapsedSeconds())
            }

            // The lesson's own voice: stage, score and ayah, not the revision
            // teacher's "carry on from ayah..." script.
            reciter.vm.speakCoaching(
                LessonCoach.ladder(
                    stage = before.stage,
                    score = score,
                    surahName = surah.name,
                    fromAyah = surah.realAyahOf(verses.first()),
                    toAyah = surah.realAyahOf(verses.last()),
                    nextStage = after.stage.takeIf { it != before.stage },
                ).speech,
            )
        }
    }

    fun selfMark() {
        lastScore = 100
        val before = lesson
        adaptive = adaptive.afterPass(verses.first(), adaptiveConfig)
        lesson = lesson.grade(1.0)
        if (lesson.credited && !before.credited) {
            award = onCredited(100, elapsedSeconds())
        }
    }

    val hidden = lesson.hiddenShare > 0f

    // Where the adaptive ladder has the learner, as one word: the rung they are
    // on, or Repair/Mastery/Review once the engine has moved past the ladder.
    val phase = remember(adaptive) {
        phaseOf(adaptive, adaptiveConfig, System.currentTimeMillis())
    }

    // Word heat across the lesson's ayat, 0 (cold) to 1 (needs repair), taken
    // from the engine's own word memory so the strip and the repair policy
    // cannot disagree.
    val heat = remember(adaptive, verses) {
        verses.flatMap { idx ->
            adaptive.wordHeat(idx, surah.wordsOf(idx).size, adaptiveConfig)
        }
    }

    // Which word of the currently-recited ayah the Qari is on.
    //
    // Proportional, not a real word-alignment timing track: the model gives us
    // ayah boundaries, not phoneme timings, and inventing a timing table would
    // be a lie the learner could hear. Spreading the ayah's duration across its
    // words tracks the voice closely enough to follow, which is the job.
    val playingIdx = player.playingVerseIdx
    val qariWord by remember(surah, verses) {
        androidx.compose.runtime.derivedStateOf {
            val idx = player.playingVerseIdx
            if (idx < 0 || idx !in verses) {
                -1
            } else {
                val count = surah.wordsOf(idx).size.coerceAtLeast(1)
                (player.progress * count).toInt().coerceIn(0, count - 1)
            }
        }
    }

    val texts = remember(
        verses,
        lesson.stage,
        lesson.fillStep,
        state.wordStatuses,
        state.currentVerseIdx,
        state.isReciting,
        colors,
        playingIdx,
        qariWord,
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
                    qariWordIdx = if (idx == playingIdx) qariWord else -1,
                )
            }
        }
    }

    val title = if (verses.size == 1) {
        "Ayah ${surah.realAyahOf(verses.first())}"
    } else {
        "Ayat ${surah.realAyahOf(verses.first())}–${surah.realAyahOf(verses.last())}"
    }

    if (preparing) {
        LessonPreparingScreen(
            fact = LESSON_FACTS[factIndex.coerceIn(0, LESSON_FACTS.lastIndex)],
            surahName = surah.name,
            onClose = onBack,
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 10.dp,
                bottom = LIST_BOTTOM_PADDING,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // No page header and no back arrow: the countdown and one way out,
            // sitting on the same line, so the ayah begins at the top of the
            // screen instead of below a title block.
            item {
                LessonTopBar(
                    remaining = remaining,
                    onClose = onBack,
                )
            }

            item {
                AppCard(container = PrimarySoft) {
                    Column {
                        Text(
                            text = "$modeLabel · ${surah.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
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
                            // One progressive line, not four labelled modes.
                            // The learner asked for the lesson to read as a single
                            // bar filling up; the stage names were UI vocabulary
                            // they never chose, and they also gave away the shape
                            // of the exercise before it started.
                            LessonProgressLine(
                                progress = when {
                                    lesson.credited -> 1f
                                    lesson.stage == FocusStage.LISTEN ->
                                        lesson.plays / FOCUS_MIN_LISTEN_PLAYS.toFloat() * 0.25f
                                    lesson.stage == FocusStage.ECHO -> 0.3f
                                    lesson.stage == FocusStage.FILL ->
                                        0.3f + (lesson.fillStep + 1f) / 3f * 0.55f
                                    else -> 0.85f
                                },
                                modifier = Modifier.padding(top = 12.dp),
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
                                    text = "LESSON · " +
                                        if (lesson.credited) {
                                            "COMPLETE"
                                        } else {
                                            phase.title.uppercase(Locale.ROOT)
                                        },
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

                            if (heat.any { it > 0.01 }) {
                                Text(
                                    text = "Where it slips",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkFaint,
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                                WordHeatStrip(heat)
                            }

                            if (fatigue == FatigueLevel.FATIGUED) {
                                Text(
                                    text = "A run of misses. A short break now holds " +
                                        "better than another round.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Gold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }

                            Spacer(Modifier.height(14.dp))

                            if (!lesson.credited) {
                                // One dock for the whole lesson. Play, speed and
                                // repeat used to be three separate controls that
                                // appeared and disappeared with the stage; they
                                // are one row now, and the row stays put.
                                LessonPlaybackDock(
                                    playing = playingAll,
                                    speed = player.speed,
                                    repeats = qariRepeats,
                                    onToggle = ::togglePlay,
                                    onSpeed = {
                                        val rates = listOf(0.75f, 1f, 1.25f)
                                        val index = rates.indexOf(player.speed).coerceAtLeast(0)
                                        player.changeSpeed(rates[(index + 1) % rates.size])
                                    },
                                    onRepeats = {
                                        val counts = listOf(1, 2, 3, 0)
                                        val index = counts.indexOf(qariRepeats).coerceAtLeast(0)
                                        qariRepeats = counts[(index + 1) % counts.size]
                                    },
                                )
                                player.error?.let { message ->
                                    Text(
                                        text = message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = WrongRed,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                    TextButton(
                                        onClick = { audioStore.download(surah) },
                                        enabled = downloadState?.running != true,
                                    ) {
                                        Text(
                                            if (downloadState?.running == true) {
                                                "Downloading ${downloadState.done}/${downloadState.total}\u2026"
                                            } else {
                                                "Download this surah\u2019s recitation"
                                            },
                                        )
                                    }
                                }
                            }

                            when {
                                lesson.credited -> {
                                    SuccessBlock(
                                        title = if (verses.size == 1) {
                                            "MashaAllah — ayah credited."
                                        } else {
                                            "MashaAllah — all ${verses.size} ayat credited."
                                        },
                                        award = award,
                                        onNext = onNext,
                                        nextLabel = nextLabel,
                                    )
                                }

                                lesson.stage == FocusStage.LISTEN -> {
                                    Button(
                                        onClick = { lesson = lesson.advance() },
                                        enabled = lesson.canAdvance,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Primary,
                                            contentColor = OnPrimary,
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp)
                                            .height(46.dp),
                                    ) {
                                        Text("Continue")
                                    }

                                    Text(
                                        text = if (lesson.playsRemaining > 0) {
                                            "Played ${lesson.plays} of $FOCUS_MIN_LISTEN_PLAYS — " +
                                                "${lesson.playsRemaining} more listen" +
                                                (if (lesson.playsRemaining == 1) "" else "s") +
                                                " before Echo."
                                        } else {
                                            "Three listens done. Continue when you are ready."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (lesson.canAdvance) CorrectGreen else InkFaint,
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                }

                                lesson.stage == FocusStage.ECHO -> {
                                    // Short on purpose. The stage name and the
                                    // silence already say what to do; a
                                    // paragraph under the ayah was noise.
                                    Text(
                                        text = if (state.isReciting) {
                                            "Listening. Recite it alone, then continue."
                                        } else {
                                            "Recite it alone — the Qari is silent."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (state.isReciting) CorrectGreen else InkSoft,
                                        textAlign = TextAlign.Center,
                                    )
                                    // What the engine actually heard, live. Silence
                                    // on this line looked like a deaf microphone;
                                    // words appearing here prove it is listening.
                                    if (state.transcript.isNotBlank()) {
                                        Text(
                                            text = "Heard: ${state.transcript}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkFaint,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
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
                                        ) {
                                            Text("Continue")
                                        }
                                    }
                                }

                                else -> {
                                    // Fill and Recall are graded. The mic is the
                                    // grader; the self-mark is the honest exit
                                    // when the device has no Arabic model.
                                    if (reciter.available) {
                                        // MEMMU is the tutor here: it listens
                                        // with the learner and points at the
                                        // error when the grade says "not yet".
                                        // The mood reads the state that already
                                        // exists, so it cannot drift out of step
                                        // with the microphone.
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            MemmuMascot(
                                                mood = when {
                                                    state.isReciting -> MemmuMood.THINKING
                                                    lastScore?.let {
                                                        it < (FOCUS_PASS_MARK * 100).toInt()
                                                    } == true -> MemmuMood.CORRECTING
                                                    else -> MemmuMood.HAPPY
                                                },
                                                size = 46.dp,
                                                animate = state.isReciting,
                                                voiceActivity = if (state.isReciting) {
                                                    voicePulse.value
                                                } else {
                                                    0f
                                                },
                                                contentDescription = if (state.isReciting) {
                                                    "MEMMU, listening"
                                                } else {
                                                    null
                                                },
                                            )
                                            Spacer(Modifier.width(8.dp))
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
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Recite it aloud, then mark it yourself. " +
                                                "The ladder still works without a grader.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = InkSoft,
                                            textAlign = TextAlign.Center,
                                        )
                                    }

                                    // What the engine actually heard. Without
                                    // this a failed grade looked like a broken
                                    // app: the learner had no way to tell a
                                    // misread from a recogniser that heard
                                    // nothing.
                                    if (reciter.available && state.transcript.isNotBlank()) {
                                        Text(
                                            text = "Heard: ${state.transcript}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkFaint,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(top = 6.dp),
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
                                        if (reciter.available) {
                                            Button(
                                                onClick = ::check,
                                                enabled = !state.isDecoding,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Primary,
                                                    contentColor = OnPrimary,
                                                ),
                                            ) {
                                                Text(if (state.isDecoding) "Checking…" else "Check")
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
                                    text = "Only a clean final round, from memory, is credited.",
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
                                award = null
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

/**
 * The lesson's single playback dock.
 *
 * Play/pause, speed and repeat were three separate affordances scattered across
 * the stages; a learner who wanted to hear the ayah again in Fill had to find a
 * different button than the one in Listen. One dock, always in the same place,
 * means "hear it" is a reflex rather than a search. The two chips cycle rather
 * than open a menu, because the choice is small and a popup would cover the
 * ayah.
 */
@Composable
private fun LessonPlaybackDock(
    playing: Boolean,
    speed: Float,
    repeats: Int,
    onToggle: () -> Unit,
    onSpeed: () -> Unit,
    onRepeats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardAlt)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggle) {
            Icon(
                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pause the Qari" else "Play the Qari",
                tint = Primary,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = "The Qari",
                style = MaterialTheme.typography.titleSmall,
                color = Ink,
            )
            Text(
                text = if (playing) "Playing the lesson" else "Hear the lesson again",
                style = MaterialTheme.typography.labelSmall,
                color = InkSoft,
            )
        }
        DockChip(label = "${(speed * 100).toInt()}%", onClick = onSpeed)
        Spacer(Modifier.width(6.dp))
        DockChip(label = if (repeats == 0) "Loop" else "×$repeats", onClick = onRepeats)
    }
}

/** A small chip inside the playback dock. */
@Composable
private fun DockChip(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.textButtonColors(
            containerColor = PrimarySoft,
            contentColor = Primary,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

/** The one strip above the ayah: time left of the committed sitting, and exit. */@Composable
private fun LessonTopBar(remaining: Int, onClose: () -> Unit) {
    val spent = remaining <= 0
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (spent) WrongRedBg else PrimarySoft)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Timer,
                contentDescription = null,
                tint = if (spent) WrongRed else Primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = formatLessonClock(remaining),
                style = MaterialTheme.typography.labelMedium,
                color = if (spent) WrongRed else Primary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (spent) "up" else "left",
                style = MaterialTheme.typography.labelSmall,
                color = if (spent) WrongRed else InkFaint,
            )
        }

        // Not a page header and not a back arrow: one quiet exit, on the same
        // line as the clock. The system back gesture still works.
        IconButton(onClick = onClose) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Close lesson",
                tint = InkSoft,
            )
        }
    }
}

/** "12:04", or "1:02:33" for a sitting longer than an hour. */
private fun formatLessonClock(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val secs = safe % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, secs)
    }
}

/** The stage's own sentence, so the learner knows what this round asks. */
private fun stageDetail(lesson: FocusLesson, count: Int): String = when (lesson.stage) {
    FocusStage.LISTEN -> "Hear the Qari at least three times. The melody carries the words."
    FocusStage.ECHO -> "The Qari stops before you start: recite it alone."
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
    Row(
        modifier = Modifier
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (passed) CorrectGreenBg else WrongRedBg)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // On a failed attempt MEMMU points at the mistake, not at the learner.
        // That is the whole difference between "check this word" and "you got it
        // wrong", and it is why the correcting pose is used here rather than the
        // sad one.
        MemmuMascot(
            mood = if (passed) MemmuMood.HAPPY else MemmuMood.CORRECTING,
            size = 40.dp,
            animate = false,
            contentDescription = null,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (passed) {
                "$score% — passed."
            } else {
                "$score% — need $passMark%. Listen once more, then try again."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (passed) CorrectGreen else WrongRed,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SuccessBlock(
    title: String,
    award: LessonAward?,
    onNext: () -> Unit,
    nextLabel: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // The celebration is MEMMU with its confetti, not a tick. A tick says
        // "recorded", which the learner already knew; the point of the moment is
        // "well done", which is what brings them back tomorrow.
        MemmuMascot(
            mood = MemmuMood.CELEBRATING,
            size = 104.dp,
            contentDescription = "MEMMU, celebrating",
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = CorrectGreen,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (award != null) {
            Text(
                text = "+${award.total} Ajr",
                style = MaterialTheme.typography.headlineSmall,
                color = Gold,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = ajrBreakdown(award),
                style = MaterialTheme.typography.labelSmall,
                color = InkSoft,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            text = "Recorded in today's plan.",
            style = MaterialTheme.typography.labelSmall,
            color = InkSoft,
            modifier = Modifier.padding(top = 4.dp),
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
 * The parts of a lesson's Ajr, named.
 *
 * The total is what the learner remembers, but the split is what teaches: the
 * base is the ayat they finished, the accuracy line is how cleanly, and the
 * consistency line is the reason to come back tomorrow.
 */
private fun ajrBreakdown(award: LessonAward): String {
    val parts = mutableListOf<String>()
    parts += "${award.ayahs} × 10 base"
    if (award.accuracyAdjustment != 0) {
        val signed = if (award.accuracyAdjustment > 0) {
            "+${award.accuracyAdjustment}"
        } else {
            "${award.accuracyAdjustment}"
        }
        parts += "accuracy $signed"
    }
    if (award.perfectBonus > 0) parts += "perfect +${award.perfectBonus}"
    if (award.consistencyBonus > 0) parts += "consistency +${award.consistencyBonus}"
    return parts.joinToString(" · ")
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

/**
 * The words that slipped, as `(verse index, word index, kind)` triples.
 *
 * A dropped word is a hole in the text; a weak one was said but not cleanly,
 * which is a tajweed-weight slip. Both are evidence for the heatmap, and the
 * engine decides what they add up to.
 */
private fun wordErrors(
    statuses: List<List<WordStatus>>,
    offset: Int,
    verses: List<Int>,
): List<Triple<Int, Int, ErrorKind>> = buildList {
    verses.forEach { idx ->
        statuses.getOrNull(idx - offset).orEmpty().forEachIndexed { word, status ->
            when (status) {
                WordStatus.MISSED -> add(Triple(idx, word, ErrorKind.WORD))
                WordStatus.WEAK -> add(Triple(idx, word, ErrorKind.TAJWEED))
                WordStatus.DEFAULT, WordStatus.CORRECT, WordStatus.CURRENT -> Unit
            }
        }
    }
}

/** Overall grade across the lesson's ayat, as a percentage. */
private fun groupScore(
    statuses: List<List<WordStatus>>,
    offset: Int,
    verses: List<Int>,
): Int = scoreOf(verses.flatMap { idx -> statuses.getOrNull(idx - offset).orEmpty() })

/**
 * One thin bar per word of the lesson, shaded by how hot the engine thinks it is.
 *
 * Deliberately not a colour on the Arabic text: the letterforms are the thing
 * being learned and must not be tinted by a memory that may be weeks old. A
 * bar strip under the ayah says the same thing without ever touching the script.
 */
@Composable
private fun WordHeatStrip(heat: List<Double>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        heat.forEach { value ->
            val strength = value.coerceIn(0.0, 1.0).toFloat()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (strength <= 0.01f) {
                            Primary.copy(alpha = 0.12f)
                        } else {
                            WrongRed.copy(alpha = 0.25f + 0.75f * strength)
                        },
                    ),
            )
        }
    }
}

/**
 * One filling line for the whole lesson, instead of four named stages.
 *
 * The bar is the only progress the learner sees: it moves on a listen, on a
 * hidden-word round, and on the final recall, so the sitting reads as one arc
 * that is nearly finished rather than as a vocabulary they have to learn.
 */
@Composable
private fun LessonProgressLine(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(Primary.copy(alpha = 0.14f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(Primary),
        )
    }
}

/** Facts MEMMU tells while the lesson is being prepared. */
private val LESSON_FACTS = listOf(
    "The Quran has 114 surahs and 6,236 ayat. Every sitting adds to what you carry.",
    "The first revelation was Iqra — read. Reading is where memorising starts.",
    "Short, daily sittings hold better than one long session. That is why this lesson is timed.",
    "MEMMU listens only while the microphone is open. Nothing is recorded.",
    "Revising what you already know is half of hifz; the other half is the new ayah.",
    "Al-Fatiha is recited in every prayer, which makes it the most repeated text you will ever learn.",
)

/**
 * The preparing screen: a skeleton of the lesson, MEMMU, and one fact.
 *
 * It exists because the old screen played the Qari on entry, before the page
 * was on screen. Nothing is hidden here — the learner can see that the app is
 * getting ready, and reading a fact is a better use of those seconds than
 * watching a blank frame.
 */
@Composable
private fun LessonPreparingScreen(
    fact: String,
    surahName: String,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Preparing $surahName",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
            )
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close lesson",
                    tint = InkSoft,
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // The skeleton: the shape of the ayah card that is about to arrive.
        listOf(1f, 0.93f, 1f, 0.7f).forEach { fraction ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .padding(bottom = 10.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CardAlt),
            )
        }

        Spacer(Modifier.height(16.dp))

        AppCard(container = PrimarySoft) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MemmuMascot(
                    mood = MemmuMood.HAPPY,
                    size = 54.dp,
                    animate = true,
                    contentDescription = "MEMMU",
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "MEMMU",
                        style = MaterialTheme.typography.labelSmall,
                        color = Gold,
                    )
                    Text(
                        text = fact,
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        Text(
            text = "Preparing your lesson\u2026",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}
