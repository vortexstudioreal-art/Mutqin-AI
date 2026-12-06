package com.mutqin.ui.screens

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.core.azkar.TASBIH_GROUP
import com.mutqin.core.tasbih.DhikrPhrase
import com.mutqin.core.tasbih.TASBIH_PHRASES
import com.mutqin.core.tasbih.VoiceDhikrCounter
import com.mutqin.data.StoreHolder
import com.mutqin.speech.SpeechEngineSelector
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.theme.CardAlt
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldBright
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.OutlineWarm
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.QuranTextStyle
import com.mutqin.ui.theme.WrongRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * A physical-feeling tasbih: thirty-three beads on a string that turn as the
 * count advances, instead of a number and a button.
 *
 * The ring rotates so the next bead always arrives at the fixed gold marker at
 * twelve o'clock. That is the motion a hand makes with a real misbaha, and it
 * means the filled beads trail behind the count rather than lighting up in
 * place. The count is kept per phrase, so switching from SubhanAllah to
 * Alhamdulillah does not throw away the first round.
 *
 * ## Voice
 *
 * The same beads can be moved by saying the dhikr. The recogniser's cumulative
 * transcript is fed to [VoiceDhikrCounter], which returns only the repetitions
 * that have not been counted yet; the tap path is untouched, so a learner can
 * say two and tap one and end on three. Listening stops when the round is full
 * rather than leaving a microphone open behind a finished counter.
 */
@Composable
fun TasbihScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }

    // The classical three, then anything the learner filed under Tasbih. Any
    // dua in the app can be counted; the counter does not care whether the
    // phrase is a classical dhikr or a supplication someone wanted to repeat.
    val saved = remember(store.azkar) { store.azkar.inGroup(TASBIH_GROUP) }
    val phrases = remember(saved) {
        TASBIH_PHRASES + saved.map { entry ->
            DhikrPhrase(
                id = "saved:${entry.id}",
                arabic = entry.arabic,
                transliteration = entry.title,
                meaning = entry.meaning,
                target = 33,
            )
        }
    }

    // Counts are keyed by phrase id, not by position: adding a saved dua to the
    // front of the list must not move SubhanAllah's beads onto it.
    val counts = remember { mutableStateMapOf<String, Int>() }
    var selectedId by rememberSaveable { mutableStateOf(TASBIH_PHRASES.first().id) }
    val selectedIndex = phrases.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val selected = phrases[selectedIndex]
    val count = counts[selected.id] ?: 0
    val complete = count >= selected.target

    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val selection = remember(context) { SpeechEngineSelector(context).create() }
    val engine = selection.recognizer
    val activeCounter = remember { mutableStateOf<VoiceDhikrCounter?>(null) }
    var listening by remember { mutableStateOf(false) }
    var voiceError by remember { mutableStateOf<String?>(null) }

    fun countOne() {
        if (!complete) counts[selected.id] = count + 1
    }

    fun stopListening() {
        listening = false
        activeCounter.value = null
        val running = engine ?: return
        // `stop()` flushes and waits for the last decode, which can take a
        // second; doing that on the main thread would freeze the ring.
        scope.launch(Dispatchers.IO) { runCatching { running.stop() } }
    }

    fun startListening(phraseIndex: Int) {
        if (listening) return
        voiceError = null
        val running = engine
        if (running == null) {
            voiceError = selection.warning ?: "The speech engine is not ready."
            return
        }
        if (!running.isAvailable) {
            voiceError = "Mutqin's Arabic model is not installed. Set it up in " +
                "More \u2192 Speech Engine, then come back."
            return
        }

        val counter = VoiceDhikrCounter(phrases[phraseIndex])
        activeCounter.value = counter
        listening = true
        running.start(
            onTranscript = { transcript ->
                mainHandler.post {
                    if (activeCounter.value !== counter) return@post
                    val added = counter.update(transcript)
                    if (added > 0) {
                        val phrase = phrases[phraseIndex]
                        val next = ((counts[phrase.id] ?: 0) + added).coerceAtMost(phrase.target)
                        counts[phrase.id] = next
                        if (next >= phrase.target) stopListening()
                    }
                }
            },
            onInterim = {},
            onError = { error ->
                mainHandler.post {
                    if (activeCounter.value !== counter) return@post
                    listening = false
                    activeCounter.value = null
                    voiceError = error.message ?: "The microphone stopped."
                }
            },
            fresh = true,
        )
    }

    val micGate = rememberMicGate(
        onGranted = { startListening(selectedIndex) },
        onDenied = { voiceError = "Microphone permission is needed to count by voice." },
    )

    fun requestVoice() {
        voiceError = null
        if (engine == null || !engine.isAvailable) {
            voiceError = selection.warning ?: "The speech engine is not ready."
            return
        }
        micGate()
    }

    DisposableEffect(Unit) {
        onDispose {
            activeCounter.value = null
            val running = engine ?: return@onDispose
            // The scope that belongs to this screen is already cancelled here,
            // so the wait for the last decode runs on its own short-lived thread.
            Thread {
                runCatching { running.stop() }
                runCatching { running.release() }
            }.apply { isDaemon = true }.start()
        }
    }

    PageScaffold(
        title = "Tasbih",
        subtitle = "Remembrance & Counting",
        headerAccessory = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Primary,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = LIST_BOTTOM_PADDING),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                phrases.forEachIndexed { index, phrase ->
                    AppChip(
                        label = phrase.transliteration,
                        selected = index == selectedIndex,
                        onClick = {
                            if (index == selectedIndex) return@AppChip
                            // The counter is bound to one phrase and one
                            // cumulative transcript. A new phrase needs a new
                            // session, otherwise the old phrase's words would
                            // be counted against the new one.
                            if (listening) stopListening()
                            selectedId = phrases[index].id
                        },
                    )
                }
            }

            if (saved.isEmpty()) {
                Text(
                    text = "Any dua can be counted here: open Duas or Bookmarks and " +
                        "choose Add to Tasbih.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            }

            Spacer(Modifier.height(22.dp))

            Text(
                text = selected.arabic,
                style = QuranTextStyle.copy(fontSize = 34.sp, lineHeight = 76.sp),
                color = Ink,
                textAlign = TextAlign.Center,
            )
            Text(
                text = selected.transliteration,
                style = MaterialTheme.typography.titleMedium,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = selected.meaning,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSoft,
                modifier = Modifier.padding(top = 2.dp),
            )

            Spacer(Modifier.height(12.dp))

            TasbihRing(
                count = count,
                target = selected.target,
                complete = complete,
                listening = listening,
                onTap = { countOne() },
            )

            Spacer(Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = if (complete) {
                        "Round complete · ${selected.target} of ${selected.target}"
                    } else {
                        "${selected.target - count} to go"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (complete) GoldDeep else InkFaint,
                )
                TextButton(
                    onClick = {
                        if (listening) stopListening()
                        counts[selected.id] = 0
                    },
                    enabled = count > 0,
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Reset")
                }
            }

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = { if (listening) stopListening() else requestVoice() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (listening) WrongRed else Primary,
                    contentColor = OnPrimary,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Icon(
                    imageVector = if (listening) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = if (listening) "Stop voice counting" else "Count by voice",
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = voiceError ?: if (listening) {
                    "Listening \u2014 say ${selected.transliteration}. Tap the beads any time."
                } else {
                    "Hands-free: say the dhikr and the beads move. Tapping still works."
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (voiceError != null) WrongRed else InkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun TasbihRing(
    count: Int,
    target: Int,
    complete: Boolean,
    listening: Boolean,
    onTap: () -> Unit,
) {
    val step = 360f / target
    val rotation by animateFloatAsState(
        targetValue = -count * step,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "tasbihRotation",
    )

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tasbihPress",
    )

    val latestOnTap by rememberUpdatedState(onTap)

    val gold = Gold
    val goldBright = GoldBright
    val goldDeep = GoldDeep
    val goldWash = GoldWash
    val emptyBead = CardAlt
    val string = OutlineWarm
    val ink = Ink
    val inkSoft = InkSoft
    val inkFaint = InkFaint

    Box(
        modifier = Modifier
            .widthIn(max = 340.dp)
            .fillMaxWidth()
            .aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { latestOnTap() } },
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - 20.dp.toPx()
            val markerY = center.y - radius

            // The string the beads sit on.
            drawCircle(
                color = string,
                radius = radius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )

            // Fixed marker at twelve o'clock: the bead being counted lands here.
            drawCircle(
                color = goldDeep,
                radius = 3.5.dp.toPx(),
                center = Offset(center.x, markerY - 13.dp.toPx()),
            )
            drawLine(
                color = goldDeep,
                start = Offset(center.x, markerY - 8.dp.toPx()),
                end = Offset(center.x, markerY - 2.dp.toPx()),
                strokeWidth = 1.5.dp.toPx(),
            )

            for (i in 0 until target) {
                val angle = Math.toRadians((-90f + i * step + rotation).toDouble())
                val position = Offset(
                    x = center.x + radius * cos(angle).toFloat(),
                    y = center.y + radius * sin(angle).toFloat(),
                )
                val filled = i < count
                val next = i == count && !complete
                val beadRadius = if (next) 8.5.dp.toPx() else 6.dp.toPx()

                if (next) {
                    drawCircle(
                        color = goldWash,
                        radius = beadRadius * 2.4f,
                        center = position,
                    )
                    drawCircle(
                        color = gold.copy(alpha = 0.35f),
                        radius = beadRadius * 1.55f,
                        center = position,
                    )
                }

                if (filled || next) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(goldBright, gold),
                            center = position - Offset(beadRadius * 0.35f, beadRadius * 0.35f),
                            radius = beadRadius * 1.9f,
                        ),
                        radius = beadRadius,
                        center = position,
                    )
                    drawCircle(
                        color = goldDeep.copy(alpha = 0.55f),
                        radius = beadRadius,
                        center = position,
                        style = Stroke(width = 0.8.dp.toPx()),
                    )
                } else {
                    drawCircle(color = emptyBead, radius = beadRadius, center = position)
                    drawCircle(
                        color = string,
                        radius = beadRadius,
                        center = position,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
        }

        // The counter sits inside the ring and is itself the largest bead.
        Box(
            modifier = Modifier
                .size(178.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(CircleShape)
                .background(if (complete) goldWash else MaterialTheme.colorScheme.surface)
                .border(1.dp, gold.copy(alpha = 0.65f), CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { latestOnTap() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.displaySmall,
                    color = if (complete) goldDeep else ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "of $target",
                    style = MaterialTheme.typography.labelMedium,
                    color = inkSoft,
                )
                Text(
                    text = when {
                        complete -> "Complete"
                        listening -> "Listening"
                        else -> "Tap to count"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        complete -> goldDeep
                        listening -> Primary
                        else -> inkFaint
                    },
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}
