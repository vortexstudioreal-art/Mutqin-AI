package com.itqan.ui.screens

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itqan.core.hifz.dailyTargetReached
import com.itqan.core.hifz.firstUnpassedVerse
import com.itqan.core.learn.LearningStyle
import com.itqan.core.quran.Surah
import com.itqan.core.quran.bundledSurahs
import com.itqan.core.recite.WordStatus
import com.itqan.data.StoreHolder
import com.itqan.speech.SpeechEngineSelector
import com.itqan.speech.UnusableRecognizer
import com.itqan.speech.UstadhVoice
import com.itqan.ui.components.AppCard
import com.itqan.ui.components.PageScaffold
import com.itqan.ui.recite.RecitationViewModel
import com.itqan.ui.theme.CorrectGreen
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.OnPrimary
import com.itqan.ui.theme.Primary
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

    // No surah given means "wherever this learner's plan starts": the short
    // surahs at the back for one goal, Al-Baqarah for the other.
    val surahId = initialSurahId ?: store.profile.goal.startingSurahId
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

    FocusLessonScreen(
        surah = surah,
        verses = verses,
        modeLabel = "Deep Focus",
        onBack = onBack,
        onCredited = { score, durationSeconds ->
            val verseIdx = verses.first()
            store.recordPractice(
                surahId = surah.id,
                verseIdx = verseIdx,
                accuracy = score.toDouble(),
                totalWords = wordCountOf(surah, verses.first(), verses.last()),
                today = today,
                durationSeconds = durationSeconds,
            )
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

    fun groupFrom(start: Int): List<Int> {
        val size = store.dailyAyahEstimate().coerceAtLeast(1)
        return (start..surah.verses.lastIndex).take(size).toList()
    }

    var verses by remember(surah.id) {
        mutableStateOf(groupFrom(firstUnpassedVerse(surah, sessions)))
    }

    FocusLessonScreen(
        surah = surah,
        verses = verses,
        modeLabel = "Full Flow",
        onBack = onBack,
        onCredited = { score, durationSeconds ->
            store.recordPracticeRange(
                surahId = surah.id,
                fromVerse = verses.first(),
                toVerse = verses.last(),
                accuracy = score.toDouble(),
                totalWords = wordCountOf(surah, verses.first(), verses.last()),
                today = today,
                durationSeconds = durationSeconds,
            )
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
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) onGranted() else onDenied() }

    return remember(context, launcher) {
        {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                onGranted()
            } else {
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}
