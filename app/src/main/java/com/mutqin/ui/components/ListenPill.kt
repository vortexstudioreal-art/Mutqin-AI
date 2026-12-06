package com.mutqin.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep

/**
 * The LISTEN control shared by hadith and dua cards.
 *
 * One definition, because the two lists had drifted: a tap on either one has to
 * behave the same — start, become STOP with a wave, and stop. It is drawn even
 * while the device voice is still starting, so a tap before the engine is ready
 * is *accepted* rather than making the control vanish (see `NarrationVoice`).
 */
@Composable
fun ListenPill(
    speaking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .border(
                width = 1.dp,
                color = if (speaking) Gold else Gold.copy(alpha = 0.35f),
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (speaking) {
            ListeningWave(active = true, color = GoldDeep, bars = 4, height = 14.dp)
            Spacer(Modifier.width(8.dp))
        } else {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = GoldDeep,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = if (speaking) "STOP" else "LISTEN",
            style = MaterialTheme.typography.labelSmall,
            color = GoldDeep,
        )
    }
}
