package com.mutqin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.foundation.border
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.GraphicEq

/**
 * The "Ustadh is speaking" indicator.
 *
 * Drawn as concentric rings expanding and fading, the way a voice level meter
 * looks. It matters because the app is otherwise **silent** during the Ustadh's
 * turn: a learner holding a phone at arm's length, reciting from memory, has
 * no other way of knowing the app is still working and has not frozen. The
 * animation is the only feedback that the pause is deliberate rather than a
 * crash.
 */
@Composable
private fun SpeakingRings(color: androidx.compose.ui.graphics.Color) {
    val transition = rememberInfiniteTransition(label = "ustadhRings")
    // Two rings at different phases so the motion never looks mechanical.
    listOf(0f, 0.5f).forEachIndexed { index, phase ->
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1_600, delayMillis = index * 400),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ring$index",
        )
        Box(
            Modifier
                .size(64.dp)
                .scale(1f + progress * 0.9f)
                .alpha((1f - progress) * 0.45f)
                .border(2.dp, color, CircleShape),
        )
    }
}

/**
 * The recitation control: one button when idle, three when running.
 *
 * Reciting is a long, two-handed-off activity — the phone is on a stand and the
 * learner is not holding it. So the control floats above the content and can be
 * dragged anywhere, staying reachable with a thumb without covering the ayah
 * being recited. It starts in the bottom-end corner; position is per-screen
 * rather than persisted, because a control you cannot find after an app update
 * is worse than one that resets predictably.
 *
 * While running it offers two distinct exits, because they mean different
 * things to a learner:
 *
 * - **Pause** freezes the session so the Ustadh can review what is done and say
 *   where to carry on from. The transcript stays settled.
 * - **Stop** ends the run entirely.
 */
@Composable
fun DraggableMicButton(
    isListening: Boolean,
    isPaused: Boolean,
    isUstadhSpeaking: Boolean,
    enabled: Boolean,
    onStartStop: () -> Unit,
    onPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val config = LocalConfiguration.current

    // Stored in pixels relative to the anchor so the whole control can be
    // dragged as one piece, not just the mic.
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    val maxX = (config.screenWidthDp - 200).coerceAtLeast(0) * density.density
    val maxY = (config.screenHeightDp - 200).coerceAtLeast(0) * density.density

    val pulse by animateFloatAsState(
        targetValue = if (isListening && !isPaused) 0.35f else 0f,
        label = "micPulse",
    )
    val scale by animateFloatAsState(
        targetValue = if (isListening && !isPaused) 1.06f else 1f,
        label = "micScale",
    )

    val micColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant
        isUstadhSpeaking -> MaterialTheme.colorScheme.secondary
        isPaused -> MaterialTheme.colorScheme.secondary
        isListening -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val onMicColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onPrimary
    }

    Box(
        modifier = modifier.offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) },
    ) {
        // Ustadh is speaking: expanding rings instead of a solid halo.
        if (isUstadhSpeaking) {
            SpeakingRings(micColor)
        } else if (isListening && !isPaused) {
            Box(
                Modifier
                    .size(64.dp)
                    .scale(1.5f)
                    .alpha(pulse)
                    .background(micColor, CircleShape),
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                // Drag anywhere on the control, including the buttons, so a
                // learner can reposition without hunting for empty space.
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = { dragging = false },
                        onDrag = { change, delta ->
                            change.consume()
                            offsetX = (offsetX + delta.x).coerceIn(-maxX, maxX)
                            offsetY = (offsetY + delta.y).coerceIn(-maxY, maxY)
                        },
                    )
                },
        ) {
            // Pause, revealed only while running.
            AnimatedVisibility(
                visible = isListening || isPaused,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                if (isPaused) {
                    CircleAction(
                        icon = Icons.Filled.PlayArrow,
                        description = "Continue reciting",
                        background = MaterialTheme.colorScheme.primary,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        onClick = onStartStop,
                    )
                } else {
                    CircleAction(
                        icon = Icons.Filled.Pause,
                        description = "Pause for review",
                        background = MaterialTheme.colorScheme.surfaceVariant,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onPause,
                    )
                }
            }

            // The main control. It IS the start/stop button: tapping while
            // listening stops the run, tapping while idle starts it.
            //
            // There was a separate Stop button sitting next to this one *and* the
            // mic already drawing a Stop icon — three buttons for two actions.
            // Removed. Two now: Pause, and this.
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(micColor, CircleShape)
                    .pointerInput(isListening, isPaused, enabled) {
                        if (!enabled) return@pointerInput
                        detectTapGestures { if (!dragging) onStartStop() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isUstadhSpeaking) {
                    // A live waveform, not a static icon.
                    //
                    // This is the only motion on screen during the Ustadh's turn,
                    // and it is what tells a learner holding the phone at arm's
                    // length that the pause is deliberate rather than a freeze.
                    // Tapping still cuts the Ustadh off and carries on.
                    SoundWave(color = onMicColor)
                } else {
                    Icon(
                        imageVector = when {
                            isPaused -> Icons.Filled.PlayArrow
                            isListening -> Icons.Filled.Stop
                            else -> Icons.Filled.Mic
                        },
                        contentDescription = when {
                            isPaused -> "Continue reciting"
                            isListening -> "Stop reciting"
                            else -> "Start reciting"
                        },
                        tint = onMicColor,
                        modifier = Modifier
                            .size(30.dp)
                            .scale(scale),
                    )
                }
            }
        }
    }
}

/**
 * Animated bars, like a voice meter.
 *
 * Five bars at staggered phases so the motion never looks like one blob pulsing
 * in and out. Heights are a sine of each bar's own phase rather than a shared
 * value, which is what stops it reading as a mechanical pulse.
 */
@Composable
private fun SoundWave(color: androidx.compose.ui.graphics.Color) {
    val transition = rememberInfiniteTransition(label = "ustadhWave")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // Odd counts look more organic than even ones.
        val barCount = 5
        for (index in 0 until barCount) {
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(760, delayMillis = index * 90),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "wave$index",
            )
            val heightDp = 8f + 18f * phase
            Box(
                Modifier
                    .width(3.dp)
                    .height(heightDp.dp)
                    .background(color, RoundedCornerShape(2.dp)),
            )
        }
    }
}

@Composable
private fun CircleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    background: androidx.compose.ui.graphics.Color,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(50.dp)
            .background(background, CircleShape)
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}
