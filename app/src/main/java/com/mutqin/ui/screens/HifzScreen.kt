package com.mutqin.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mutqin.audio.rememberAudioPlayer
import com.mutqin.core.hifz.FOCUS_PASS_MARK
import com.mutqin.core.hifz.LessonCoach
import com.mutqin.core.hifz.dailyTargetReached
import com.mutqin.core.hifz.firstUnpassedVerse
import com.mutqin.core.hifz.nextSurahToMemorise
import com.mutqin.core.hifz.recallGate
import com.mutqin.core.learn.LearningStyle
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.recite.WordStatus
import com.mutqin.data.StoreHolder
import com.mutqin.data.halaqa.HalaqaSync
import com.mutqin.speech.SpeechEngineSelector
import com.mutqin.speech.UnusableRecognizer
import com.mutqin.speech.UstadhVoice
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.MemmuMascot
import com.mutqin.ui.components.MemmuMood
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.recite.RecitationViewModel
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.WrongRed
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * **Memorise**, in whichever flow the learner chose.
 *
 * The two flows share one four-stage lesson ([FocusLessonScreen]). Deep Focus
 * passes a single ayah per sitting; Full Flow passes a group sized by the daily
 * time from onboarding. The only difference is the group, which is exactly the
 * difference the learner is choosing between.
 */
@Composable
fun HifzScreen(
    initialSurahId: Int? = null,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val surahs = remember { bundledSurahs }

    // No surah given means "wherever this learner actually is". The goal's
    // fixed starting surah was wrong once a surah was finished: the tab kept
    // reopening a completed surah at its first ayah instead of moving on.
    val planSessions = remember(store.planRevision) { store.planFor(bundledSurahs).sessions }
    val suggested = remember(planSessions, store.profile.goal) {
        nextSurahToMemorise(surahs, planSessions, store.profile.goal)?.id
    }
    val surahId = initialSurahId ?: suggested ?: store.profile.goal.startingSurahId
    val surah = remember(surahId) {
        surahs.firstOrNull { it.id == surahId } ?: surahs.first()
    }

    val back: () -> Unit = onBack ?: {}

    when (store.profile.style) {
        LearningStyle.DEEP_FOCUS -> DeepFocusScreen(surah = surah, onBack = back)
        LearningStyle.FULL_FLOW -> FullFlowScreen(surah = surah, onBack = back)
    }
}

// --- Deep Focus ---------------------------------------------------------------

/**
 * One ayah a day, starting where memorisation actually stopped.
 *
 * The starting point is [firstUnpassedVerse], not today's first unfinished ayah:
 * a learner returning after a week should resume at ayah 4, not repeat ayah 1
 * because the daily log reset. One passed ayah spends the day's allowance, and
 * "practise anyway" is the honest way to keep going without counting it.
 */
@Composable
private fun DeepFocusScreen(surah: Surah, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val today = remember { store.today() }
    val sessions = remember(store.planRevision) { store.planFor(bundledSurahs).sessions }
    val start = remember(sessions, surah.id) { firstUnpassedVerse(surah, sessions) }

    // The sitting the learner chose, less what today has already recorded.
    // The revision gate sits *before* the lesson, so its minutes are not part
    // of this figure and do not eat into new memorisation.
    val remainingSeconds = remember(sessions, today, store.profile.dailyMinutes) {
        val committed = store.profile.dailyMinutes * 60
        val spent = sessions.filter { it.date == today }.sumOf { it.durationSeconds }
        (committed - spent).coerceAtLeast(0)
    }

    var verses by remember(surah.id) { mutableStateOf(listOf(start)) }
    var dayDone by remember(surah.id) {
        mutableStateOf(dailyTargetReached(sessions, today, 1))
    }

    if (dayDone) {
        DayCompleteScreen(
            surah = surah,
            onBack = onBack,
            onPractiseAnyway = {
                val latest = store.planFor(bundledSurahs).sessions
                verses = listOf(firstUnpassedVerse(surah, latest))
                dayDone = false
            },
        )
        return
    }

    // Before a new ayah, revise the one that came before it. The gate is
    // graded, not self-declared: the learner reads the old ayah, the AI colours
    // it, and only a green result unlocks the new material. Skipping stays
    // available because a learner who has already revised today must not be
    // trapped, but it is the quiet exit, not the default.
    val previousVerse = start - 1
    val hasPrevious = previousVerse >= 0 && !surah.isBismillah(previousVerse)
    var warmedUp by remember(surah.id, start) { mutableStateOf(!hasPrevious) }

    // The warm-up comes first: a handful of ayat from whichever surah has been
    // held longest. It is self-checked and skippable, and it pays recall credit
    // only — the previous-ayah gate below is the graded one.
    val warmUp = remember(surah.id, start) {
        recallGate(
            credits = store.ajr.credits,
            surahs = bundledSurahs,
            excludeSurah = surah.id,
        )
    }
    var warmUpDone by remember(surah.id, start) { mutableStateOf(warmUp == null) }
    if (!warmUpDone && warmUp != null) {
        RecallGateScreen(
            pass = warmUp,
            onDone = { warmUpDone = true },
            onSkip = { warmUpDone = true },
        )
        return
    }

    if (!warmedUp) {
        RevisionGate(
            surah = surah,
            verseIdx = previousVerse,
            nextVerseIdx = start,
            onContinue = { warmedUp = true },
            onSkip = { warmedUp = true },
            onBack = onBack,
        )
        return
    }

    FocusLessonScreen(
        surah = surah,
        verses = verses,
        modeLabel = "Deep Focus",
        remainingSeconds = remainingSeconds,
        onBack = onBack,
        onCredited = { score, durationSeconds ->
            val verseIdx = verses.first()
            val award = store.recordPractice(
                surahId = surah.id,
                verseIdx = verseIdx,
                accuracy = score.toDouble(),
                totalWords = wordCountOf(surah, verses.first(), verses.last()),
                today = today,
                durationSeconds = durationSeconds,
            )
            // Halaqa is a second, weaker copy of this credit: the local plan is
            // already written, and the queue survives being offline.
            HalaqaSync.enqueue(
                context = context,
                surahId = surah.id,
                ayahs = verses.map { surah.realAyahOf(it) },
                score = score,
            )
            HalaqaSync.flush(context)
            award
        },
        onNext = {
            val latest = store.planFor(bundledSurahs).sessions
            if (dailyTargetReached(latest, today, 1)) {
                dayDone = true
            } else {
                verses = listOf(firstUnpassedVerse(surah, latest))
            }
        },
        nextLabel = "Next ayah",
    )
}

/** The day's allowance is spent: be clear about it, and offer practice. */
@Composable
private fun DayCompleteScreen(
    surah: Surah,
    onBack: () -> Unit,
    onPractiseAnyway: () -> Unit,
) {
    PageScaffold(
        title = "Memorise",
        subtitle = "Deep Focus · ${surah.name}",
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
                AppCard {
                    Column {
                        Text(
                            text = "MashaAllah — today's ayah is done",
                            style = MaterialTheme.typography.titleMedium,
                            color = CorrectGreen,
                        )
                        Text(
                            text = "Deep Focus is one ayah a day so that it stays. Come back " +
                                "tomorrow for new memorisation, or revise what you have.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Button(
                            onClick = onPractiseAnyway,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Primary,
                                contentColor = OnPrimary,
                            ),
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            Text("Practise anyway (not counted)")
                        }
                    }
                }
            }
        }
    }
}

// --- Full Flow ----------------------------------------------------------------

/**
 * The same ladder over a group: the day's estimate of ayat, from where the
 * learner stopped.
 *
 * A group is capped at the end of the surah rather than spilling into the next
 * one, because the surah is the unit a learner actually recites and tests by.
 */
@Composable
private fun FullFlowScreen(surah: Surah, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val today = remember { store.today() }
    val sessions = remember(store.planRevision) { store.planFor(bundledSurahs).sessions }

    val remainingSeconds = remember(sessions, today, store.profile.dailyMinutes) {
        val committed = store.profile.dailyMinutes * 60
        val spent = sessions.filter { it.date == today }.sumOf { it.durationSeconds }
        (committed - spent).coerceAtLeast(0)
    }

    fun groupFrom(start: Int): List<Int> {
        val size = store.dailyAyahEstimate().coerceAtLeast(1)
        return (start..surah.verses.lastIndex).take(size).toList()
    }

    var verses by remember(surah.id) {
        mutableStateOf(groupFrom(firstUnpassedVerse(surah, sessions)))
    }

    val previousVerse = remember(surah.id) { verses.first() - 1 }
    val hasPrevious = previousVerse >= 0 && !surah.isBismillah(previousVerse)
    var warmedUp by remember(surah.id) { mutableStateOf(!hasPrevious) }
    if (!warmedUp) {
        RevisionGate(
            surah = surah,
            verseIdx = previousVerse,
            nextVerseIdx = verses.first(),
            onContinue = { warmedUp = true },
            onSkip = { warmedUp = true },
            onBack = onBack,
        )
        return
    }

    FocusLessonScreen(
        surah = surah,
        verses = verses,
        modeLabel = "Full Flow",
        remainingSeconds = remainingSeconds,
        onBack = onBack,
        onCredited = { score, durationSeconds ->
            val award = store.recordPracticeRange(
                surahId = surah.id,
                fromVerse = verses.first(),
                toVerse = verses.last(),
                accuracy = score.toDouble(),
                totalWords = wordCountOf(surah, verses.first(), verses.last()),
                today = today,
                durationSeconds = durationSeconds,
            )
            HalaqaSync.enqueue(
                context = context,
                surahId = surah.id,
                ayahs = (verses.first()..verses.last()).map { surah.realAyahOf(it) },
                score = score,
            )
            HalaqaSync.flush(context)
            award
        },
        onNext = {
            val latest = store.planFor(bundledSurahs).sessions
            verses = groupFrom(firstUnpassedVerse(surah, latest))
        },
        nextLabel = "Next group",
    )
}

private fun wordCountOf(surah: Surah, from: Int, to: Int): Int =
    (from..to).sumOf { surah.wordsOf(it).size }

// --- shared recitation plumbing ----------------------------------------------

/**
 * Revision before new material, graded rather than self-declared.
 *
 * The learner reads the ayah that came before the one they are about to learn.
 * Mutqin AI colours what it hears; green means the old ayah is still held and
 * the new one may start, red means the sitting begins with a repair. That is
 * the sabqi habit, but with evidence instead of a button that says "I revised
 * it" — which is exactly the button every learner taps without reading.
 *
 * The text stays visible by default. Revision is reading with feedback, not a
 * blind recall; hiding is offered as an extra test for anyone who wants it.
 * Skipping remains as the quiet, honest exit for a learner who has already
 * revised today — but it is not the default path.
 */
@Composable
private fun RevisionGate(
    surah: Surah,
    verseIdx: Int,
    nextVerseIdx: Int,
    onContinue: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit,
) {
    val player = rememberAudioPlayer()
    val colors = ayahTextColors()
    val markers = remember(surah) { ayahInlineContent(surah) }
    val reciter = rememberAyahReciter(surah, verseIdx)
    val state by reciter.vm.state.collectAsStateWithLifecycle()
    val passMark = (FOCUS_PASS_MARK * 100).toInt()

    var revealed by remember(verseIdx) { mutableStateOf(true) }
    var result by remember(verseIdx) { mutableStateOf<Int?>(null) }
    val passed = result != null && result!! >= passMark

    val micGate = rememberMicGate(
        onGranted = { reciter.vm.toggle() },
        onDenied = { reciter.vm.reportPermissionDenied() },
    )

    LaunchedEffect(reciter.vm) { reciter.vm.setLessonMode(true) }

    DisposableEffect(reciter.vm) {
        onDispose {
            reciter.vm.pauseReciting()
            player.stop()
        }
    }

    fun check() {
        if (state.isDecoding) return
        reciter.vm.pauseReciting {
            val score = scoreOf(reciter.vm.state.value.wordStatuses.getOrNull(0))
            result = score
            // The gate's voice is its own: it talks about this old ayah and the
            // way forward, not the revision teacher's whole-surah script.
            reciter.vm.speakCoaching(
                LessonCoach.revision(
                    surahName = surah.name,
                    ayahNumber = surah.realAyahOf(verseIdx),
                    score = score,
                    passMark = passMark,
                ).speech,
            )
        }
    }

    fun retry() {
        result = null
        reciter.vm.reset()
        micGate()
    }

    val text = remember(
        verseIdx,
        revealed,
        state.wordStatuses,
        state.currentVerseIdx,
        state.isReciting,
        colors,
    ) {
        if (revealed) {
            buildAyahText(
                surah = surah,
                verseIdx = verseIdx,
                statuses = state.wordStatuses.getOrNull(0),
                currentVerseIdx = if (state.isReciting) state.currentVerseIdx else -1,
                breathOn = true,
                colors = colors,
            )
        } else {
            buildHiddenAyah(surah, verseIdx, 0f, colors)
        }
    }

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
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "REVISION",
                        style = MaterialTheme.typography.labelSmall,
                        color = Gold,
                    )
                    Text(
                        text = "${surah.name} · Ayah ${surah.realAyahOf(verseIdx)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                    )
                }
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close revision",
                        tint = InkSoft,
                    )
                }
            }
        }

        item {
            AppCard(container = Primary.copy(alpha = 0.06f)) {
                Column {
                    Text(
                        text = "Read this ayah before the new one.",
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                    )
                    Text(
                        text = "Mutqin AI colours what it hears. Green words are solid; " +
                            "you need $passMark% to carry on to ayah " +
                            "${surah.realAyahOf(nextVerseIdx)}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 4.dp),
                    )

                    CompositionLocalProvider(
                        LocalLayoutDirection provides LayoutDirection.Rtl,
                    ) {
                        AyahText(
                            text = text,
                            inlineContent = markers,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                player.playRange(
                                    surah = surah,
                                    verseIndices = listOf(verseIdx),
                                    repeatCountPasses = 1,
                                )
                            },
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Hear it")
                        }
                        TextButton(onClick = { revealed = !revealed }) {
                            Text(
                                text = if (revealed) "Hide the text" else "Show the text",
                                color = InkFaint,
                            )
                        }
                    }

                    player.error?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Gold,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    if (reciter.available) {
                        // Same tutor strip as the Focus lesson: thinking while
                        // the mic is open, pointing when the check came back
                        // short, content when the ayah is solid.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MemmuMascot(
                                mood = when {
                                    state.isReciting -> MemmuMood.THINKING
                                    result != null && !passed -> MemmuMood.CORRECTING
                                    result != null && passed -> MemmuMood.HAPPY
                                    else -> MemmuMood.HAPPY
                                },
                                size = 46.dp,
                                animate = state.isReciting,
                                contentDescription = if (state.isReciting) {
                                    "MEMMU, listening"
                                } else {
                                    null
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when {
                                    state.isDecoding -> "Checking what it heard…"
                                    state.isReciting -> "Listening. Read the whole ayah, then tap Done."
                                    result != null -> "Tap Try again to read it once more."
                                    else -> "Tap Recite, then read from the page."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (state.isReciting) CorrectGreen else InkSoft,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        if (state.transcript.isNotBlank()) {
                            Text(
                                text = "Heard: ${state.transcript}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkFaint,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }

                        result?.let { score ->
                            Text(
                                text = if (passed) {
                                    "$score% — still solid."
                                } else {
                                    "$score% — below $passMark%. Read it once more, " +
                                        "slowly, then check again."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (passed) CorrectGreen else WrongRed,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }

                        Row(
                            modifier = Modifier.padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when {
                                passed -> Button(
                                    onClick = {
                                        reciter.vm.skipUstadh()
                                        onContinue()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Primary,
                                        contentColor = OnPrimary,
                                    ),
                                ) {
                                    Text(
                                        "Continue to ayah ${surah.realAyahOf(nextVerseIdx)}",
                                    )
                                }

                                state.isReciting -> Button(
                                    onClick = ::check,
                                    enabled = !state.isDecoding,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Primary,
                                        contentColor = OnPrimary,
                                    ),
                                ) {
                                    Text(if (state.isDecoding) "Checking…" else "Done — check")
                                }

                                result != null -> Button(
                                    onClick = ::retry,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Primary,
                                        contentColor = OnPrimary,
                                    ),
                                ) {
                                    Text("Try again")
                                }

                                else -> Button(
                                    onClick = micGate,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Primary,
                                        contentColor = OnPrimary,
                                    ),
                                ) {
                                    Text("Recite")
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "The grader is not ready on this device, so this " +
                                "revision cannot be checked. Read it aloud, then carry on.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Gold,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        Button(
                            onClick = onContinue,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Primary,
                                contentColor = OnPrimary,
                            ),
                            modifier = Modifier.padding(top = 10.dp),
                        ) {
                            Text("I have read it")
                        }
                    }

                    TextButton(
                        onClick = onSkip,
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        Text("Skip revision for now", color = InkFaint)
                    }

                    state.error?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = WrongRed,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * A recogniser, voice and transcript scoped to exactly one ayah.
 *
 * One ayah rather than one surah for two reasons. The grammar is built from the
 * text, so a single ayah's vocabulary is far smaller and more accurate than a
 * surah's. And the score the flow needs is per ayah, which the surah-level session
 * cannot give without re-reading its alignment.
 */
internal class AyahReciter(
    val vm: RecitationViewModel,
    val wordCount: Int,
    val available: Boolean,
    val warning: String?,
    val recognizer: com.mutqin.core.recite.SpeechRecognizer,
)

@Composable
internal fun rememberAyahReciter(surah: Surah, verseIdx: Int): AyahReciter =
    rememberVerseRangeReciter(surah, verseIdx, verseIdx)

/**
 * The same plumbing scoped to a contiguous run of ayat.
 *
 * Deep Focus passes one index, Full Flow passes the group's first and last. The
 * recogniser only ever sees the lesson's own text, which keeps the grammar
 * small; callers map its verse indices back with `real = scoped + from`.
 */
@Composable
internal fun rememberVerseRangeReciter(surah: Surah, from: Int, to: Int): AyahReciter {
    val scoped = remember(surah.id, from, to) {
        surah.copy(
            hasBismillah = false,
            bismillahIsVerse = false,
            verses = surah.verses.subList(from, to + 1),
        )
    }
    return rememberReciter(
        scope = scoped,
        key = "verses-${surah.id}-$from-$to",
        wordCount = wordCountOf(surah, from, to),
    )
}

/**
 * The same plumbing, scoped to a whole surah.
 *
 * Revision reads straight through, so it needs the surah-level aligner: one
 * session that carries its pointer across ayat and can say which ayah the
 * learner is on, rather than a fresh one-ayah session per card.
 */
@Composable
internal fun rememberSurahReciter(surah: Surah): AyahReciter = rememberReciter(
    scope = surah,
    key = "surah-${surah.id}",
    wordCount = surah.verses.indices.sumOf { surah.wordsOf(it).size },
)

@Composable
private fun rememberReciter(scope: Surah, key: String, wordCount: Int): AyahReciter {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }

    var available by remember(scope) { mutableStateOf(true) }
    var warning by remember(scope) { mutableStateOf<String?>(null) }

    val vm: RecitationViewModel = viewModel(
        key = "$key-${store.engineInstalled}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val selection = SpeechEngineSelector(context).create()
                warning = selection.warning
                val recognizer = selection.recognizer
                if (recognizer == null) {
                    available = false
                    return RecitationViewModel(scope, UnusableRecognizer) as T
                }
                available = recognizer.isAvailable
                return RecitationViewModel(scope, recognizer) as T
            }
        },
    )

    val ustadhVoice = remember(vm) { UstadhVoice(context) { vm.onUstadhFinished() } }
    DisposableEffect(vm) {
        vm.attachVoice(object : RecitationViewModel.VoicePort {
            override fun speak(text: String) = ustadhVoice.speak(text)
            override fun stop() = ustadhVoice.stop()
            override val isVoiceMissing: Boolean get() = ustadhVoice.voiceMissing
        })
        onDispose {
            vm.attachVoice(null)
            ustadhVoice.release()
        }
    }

    return AyahReciter(
        vm = vm,
        wordCount = wordCount,
        available = available,
        warning = warning,
        recognizer = vm.recognizer,
    )
}

/** Percentage of words heard correctly; weak counts half. */
internal fun scoreOf(statuses: List<WordStatus>?): Int {
    if (statuses.isNullOrEmpty()) return 0
    var total = 0.0
    for (status in statuses) {
        when (status) {
            WordStatus.CORRECT -> total += 1.0
            WordStatus.WEAK -> total += 0.5
            else -> Unit
        }
    }
    return ((total / statuses.size) * 100).roundToInt().coerceIn(0, 100)
}

/**
 * One ayah with the tail of its words replaced by blocks.
 *
 * @param visibleFraction share of words still shown. 1 draws the whole ayah, 0
 *   hides all of it.
 *
 * The blocks are sized from the word they replace, so the line keeps its shape and
 * the learner still feels where the ayah turns. The ayah marker is always drawn —
 * it is not part of the words being recalled.
 */
internal fun buildHiddenAyah(
    surah: Surah,
    verseIdx: Int,
    visibleFraction: Float,
    colors: AyahTextColors,
): AnnotatedString {
    val words = surah.wordsOf(verseIdx)
    val visible = ceil(words.size * visibleFraction.coerceIn(0f, 1f)).toInt()
        .coerceIn(0, words.size)

    return buildAnnotatedString {
        words.forEachIndexed { index, word ->
            if (index < visible) {
                append(word)
            } else {
                pushStyle(
                    SpanStyle(
                        color = colors.missed.copy(alpha = 0.45f),
                        background = colors.currentHighlight.copy(alpha = 0.5f),
                        fontWeight = FontWeight.Medium,
                    ),
                )
                append("▬".repeat((word.length / 2).coerceIn(1, 7)))
                pop()
            }
            append(' ')
        }
        appendInlineContent(
            id = ayahMarkerId(verseIdx),
            alternateText = toArabicDigits(surah.realAyahOf(verseIdx)),
        )
        append("   ")
    }
}

/** Runtime permission gate for the microphone. */
@Composable
internal fun rememberMicGate(
    onGranted: () -> Unit,
    onDenied: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    // The caller's callbacks can change between compositions (the Tasbih's
    // selected phrase does). Holding the first pair would start the old
    // session after a permission prompt, so the gate always calls the latest.
    val latestGranted by rememberUpdatedState(onGranted)
    val latestDenied by rememberUpdatedState(onDenied)
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) latestGranted() else latestDenied() }

    return remember(context, launcher) {
        {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                latestGranted()
            } else {
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}
