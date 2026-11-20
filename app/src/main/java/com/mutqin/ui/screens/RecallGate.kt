package com.mutqin.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mutqin.core.ajr.AJR_PER_RECALL
import com.mutqin.core.hifz.RecallPass
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.MemmuMascot
import com.mutqin.ui.components.MemmuMood
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft

/**
 * The warm-up before a new ayah: recall old ground.
 *
 * The existing gate before new material shows *the previous ayah* and grades it
 * with the mic. That is the right test of the immediate link, but it only ever
 * protects one ayah, and it cannot notice that Al-Mulk — memorised four months
 * ago — has quietly gone. This gate happens first, once, and pulls four or five
 * ayat from the surah held longest (see `core.hifz.recallGate`).
 *
 * It is deliberately self-checked rather than graded. Grading five ayat from
 * another surah would mean five microphone sessions before the learner has
 * started; the retrieval is what does the work, and the reveal is the check. The
 * credit is real but deliberately modest, and the copy says so.
 *
 * Skipping is available and quiet. A learner with two minutes before work must
 * not be trapped behind a warm-up.
 */
@Composable
fun RecallGateScreen(
    pass: RecallPass,
    onDone: () -> Unit,
    onSkip: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val surah = remember(pass.surahId) {
        bundledSurahs.firstOrNull { it.id == pass.surahId }
    }
    val markers = remember(surah) { surah?.let { ayahInlineContent(it) } }
    val colors = ayahTextColors()

    var revealed by remember(pass.surahId) { mutableStateOf(emptySet<Int>()) }

    fun revealAll() {
        revealed = pass.ayat.toSet()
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
                        text = "BEFORE THE NEW AYAH",
                        style = MaterialTheme.typography.labelSmall,
                        color = Gold,
                    )
                    Text(
                        text = pass.rangeLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                    )
                }
                IconButton(onClick = onSkip) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Skip the warm-up",
                        tint = InkSoft,
                    )
                }
            }
        }

        item {
            AppCard(container = PrimarySoft) {
                Column {
                    Text(
                        text = "${pass.count} old ayat, said from memory",
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                    )
                    Text(
                        text = "These are the ayat you have held longest. Say each one before " +
                            "you look — the text stays covered until you tap it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MemmuMascot(
                            mood = MemmuMood.THINKING,
                            size = 44.dp,
                            contentDescription = "MEMMU, waiting while you recall",
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Recalling pays ${AJR_PER_RECALL} Ajr an ayah. It is not new " +
                                "memorisation, so it does not extend the streak.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        items(pass.ayat, key = { it }) { ayah ->
            val isRevealed = ayah in revealed
            val verseIdx = surah?.indexOfRealAyah(ayah) ?: -1
            AppCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Ayah $ayah",
                            style = MaterialTheme.typography.labelSmall,
                            color = Gold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            revealed = if (isRevealed) {
                                revealed - ayah
                            } else {
                                revealed + ayah
                            }
                        }) {
                            Icon(
                                Icons.Filled.Visibility,
                                contentDescription = null,
                                tint = InkFaint,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isRevealed) "Hide" else "Show",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkFaint,
                            )
                        }
                    }
                    if (surah != null && verseIdx >= 0) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides LayoutDirection.Rtl,
                        ) {
                            AyahText(
                                text = if (isRevealed) {
                                    buildAyahText(
                                        surah = surah,
                                        verseIdx = verseIdx,
                                        statuses = null,
                                        currentVerseIdx = -1,
                                        breathOn = false,
                                        colors = colors,
                                    )
                                } else {
                                    buildHiddenAyah(
                                        surah = surah,
                                        verseIdx = verseIdx,
                                        visibleFraction = 0f,
                                        colors = colors,
                                    )
                                },
                                inlineContent = markers.orEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (!isRevealed) revealed = revealed + ayah
                                    }
                                    .padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            Column {
                Button(
                    onClick = {
                        store.creditRecall(pass.surahId, revealed.toList())
                        onDone()
                    },
                    enabled = revealed.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Primary,
                        contentColor = OnPrimary,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (revealed.isEmpty()) {
                            "Reveal the ones you recited"
                        } else {
                            "I recited ${revealed.size} of ${pass.count} — start the lesson"
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = ::revealAll) {
                        Text("Show them all", color = InkFaint)
                    }
                    TextButton(onClick = onSkip) {
                        Text("Skip today", color = InkFaint)
                    }
                }
                Text(
                    text = "Only the ayat you reveal are credited. A warm-up is not the " +
                        "lesson — the new ayah is still ahead.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}
