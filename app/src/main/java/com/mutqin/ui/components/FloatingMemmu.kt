package com.mutqin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mutqin.ui.theme.Card
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import kotlin.math.roundToInt

/**
 * Memmu, docked to the side of every browsing screen.
 *
 * The Home card was a second full-width row asking for attention on a screen
 * that already has the day's work on it. Memmu is a companion, not a task: it
 * rides on the edge, out of the reading column, and opens on a **double tap** so
 * a single tap near the edge (scrolling, swiping) cannot pull the learner out of
 * what they were doing.
 *
 * It can be dragged up and down, because the right edge is where thumbs and
 * ayah cards both live; the position is per-run rather than persisted, so it
 * always comes back to the same place instead of hiding somewhere forgotten.
 */
@Composable
fun FloatingMemmu(
    mood: MemmuMood,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    var offsetY by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    // A third of the screen either way is enough to move it clear of a card
    // without letting it be parked off-screen.
    val limit = (config.screenHeightDp * 0.3f) * density.density

    Column(
        modifier = modifier
            .offset { IntOffset(0, offsetY.roundToInt()) }
            .semantics {
                contentDescription = "Memmu. Double tap to ask a question."
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onDrag = { change, delta ->
                        change.consume()
                        offsetY = (offsetY + delta.y).coerceIn(-limit, limit)
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (!dragging) onOpen()
                    },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .shadow(10.dp, CircleShape)
                .clip(CircleShape)
                .background(Card)
                .border(1.dp, Primary.copy(alpha = 0.25f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            MemmuMascot(
                mood = mood,
                size = 46.dp,
                contentDescription = null,
            )
        }
        Text(
            text = "Memmu",
            style = MaterialTheme.typography.labelSmall,
            color = InkSoft,
            modifier = Modifier
                .padding(top = 2.dp)
                .clip(CircleShape)
                .background(PrimarySoft.copy(alpha = 0.85f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}
