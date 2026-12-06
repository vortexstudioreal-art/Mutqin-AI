package com.mutqin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mutqin.core.hifz.HIFZ_BLOCK_IDS
import com.mutqin.core.hifz.HIFZ_BLOCK_INFO
import com.mutqin.core.hifz.HifzBlockId
import com.mutqin.core.hifz.HifzBlockSummary
import com.mutqin.core.hifz.HifzPlanState
import com.mutqin.core.quran.Surah
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft

/**
 * The three blocks, as the plan actually stands.
 *
 * Without this the seeded ranges were invisible *and* unchangeable: only the
 * "Keep it fresh" card mentioned one of them, and only when it was already due.
 * Showing Sabaq/Sabqi/Manzil together is what makes the plan a plan rather than
 * three labels in storage.
 */
@Composable
fun HifzPlanCard(
    blocks: List<HifzBlockSummary>,
    onAdjust: () -> Unit,
    onOpen: (HifzBlockSummary) -> Unit,
) {
    AppCard {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Your plan",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                TextButton(onClick = onAdjust) {
                    Text("Adjust", color = Primary)
                }
            }

            blocks.forEach { block ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = block.surahId != null) { onOpen(block) }
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = block.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Ink,
                        )
                        Text(
                            text = block.rangeLabel ?: block.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                        )
                    }
                    Text(
                        text = when {
                            block.doneToday -> "Done"
                            block.due -> "Due"
                            else -> ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (block.doneToday) CorrectGreen else Gold,
                    )
                }
            }
        }
    }
}

/**
 * "This is my plan, not the starter one."
 *
 * The seeded Sabaq/Sabqi/Manzil ranges were the only plan the app ever had, so a
 * learner memorising Al-Mulk was told their new memorisation was Al-Ikhlas 2–3
 * and had no way to say otherwise. This dialog is that way: pick the block, pick
 * the surah, and set the two ayat.
 *
 * Ayat are shown and chosen as **ayah numbers**; the indices the plan stores are
 * derived through [Surah.indexOfRealAyah], so the Bismillah slot can never be
 * selected as if it were an ayah.
 */
@Composable
fun HifzPlanDialog(
    plan: HifzPlanState,
    surahs: List<Surah>,
    onDismiss: () -> Unit,
    onSave: (HifzBlockId, Int, Int, Int) -> Boolean,
) {
    var block by remember { mutableStateOf(HifzBlockId.SABAQ) }
    var query by remember { mutableStateOf("") }

    val stored = plan.ranges[block]
    var surahId by remember(block) {
        mutableStateOf(stored?.surahId ?: surahs.first().id)
    }
    val surah = surahs.firstOrNull { it.id == surahId } ?: surahs.first()

    // Changing the block or the surah starts from that block's own saved range
    // when it belongs to the surah on screen, and from the whole surah otherwise.
    var fromAyah by remember(block, surahId) {
        mutableStateOf(
            stored?.takeIf { it.surahId == surahId }?.let { surah.realAyahOf(it.fromVerse) } ?: 1,
        )
    }
    var toAyah by remember(block, surahId) {
        mutableStateOf(
            stored?.takeIf { it.surahId == surahId }?.let { surah.realAyahOf(it.toVerse) }
                ?: surah.ayahCount,
        )
    }

    val visible = remember(query, surahs) {
        val q = query.trim()
        if (q.isEmpty()) {
            surahs
        } else {
            surahs.filter { candidate ->
                candidate.name.contains(q, ignoreCase = true) ||
                    candidate.nameArabic.contains(q) ||
                    candidate.id.toString() == q
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Cream,
        title = {
            Text(
                text = "Adjust your plan",
                style = MaterialTheme.typography.titleLarge,
                color = Ink,
            )
        },
        text = {
            Column {
                Text(
                    text = "Which block?",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                )
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HIFZ_BLOCK_IDS.forEach { id ->
                        val selected = id == block
                        TextButton(
                            onClick = { block = id },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = if (selected) Primary else PrimarySoft,
                                contentColor = if (selected) OnPrimary else Primary,
                            ),
                        ) {
                            Text(HIFZ_BLOCK_INFO.getValue(id).title)
                        }
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search surah", color = InkFaint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 176.dp)
                        .padding(top = 6.dp),
                ) {
                    items(visible, key = { it.id }) { candidate ->
                        val selected = candidate.id == surahId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (selected) PrimarySoft else Cream,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable { surahId = candidate.id }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${candidate.id}. ${candidate.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) Primary else Ink,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${candidate.ayahCount} ayat",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkFaint,
                            )
                        }
                    }
                }

                Text(
                    text = "${surah.name} · ${surah.ayahCount} ayat",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp),
                )

                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    AyahStepper(
                        label = "From",
                        value = fromAyah,
                        min = 1,
                        max = surah.ayahCount,
                        onChange = { next ->
                            fromAyah = next
                            if (toAyah < next) toAyah = next
                        },
                    )
                    AyahStepper(
                        label = "To",
                        value = toAyah,
                        min = 1,
                        max = surah.ayahCount,
                        onChange = { next ->
                            toAyah = next
                            if (fromAyah > next) fromAyah = next
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val fromVerse = surah.indexOfRealAyah(fromAyah)
                    val toVerse = surah.indexOfRealAyah(toAyah)
                    if (fromVerse >= 0 && toVerse >= fromVerse &&
                        onSave(block, surah.id, fromVerse, toVerse)
                    ) {
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Primary,
                    contentColor = OnPrimary,
                ),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = InkSoft)
            }
        },
    )
}

/** One ayah number with a step either side, clamped to the surah. */
@Composable
private fun AyahStepper(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSoft,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onChange((value - 1).coerceAtLeast(min)) },
                enabled = value > min,
            ) {
                Icon(
                    imageVector = Icons.Filled.Remove,
                    contentDescription = "Lower $label",
                    modifier = Modifier.size(18.dp),
                    tint = if (value > min) Primary else InkFaint,
                )
            }
            Text(
                text = "$value",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                fontWeight = FontWeight.Bold,
            )
            IconButton(
                onClick = { onChange((value + 1).coerceAtMost(max)) },
                enabled = value < max,
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Raise $label",
                    modifier = Modifier.size(18.dp),
                    tint = if (value < max) Primary else InkFaint,
                )
            }
        }
    }
}
