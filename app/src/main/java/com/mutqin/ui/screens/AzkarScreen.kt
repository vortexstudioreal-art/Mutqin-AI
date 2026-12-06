package com.mutqin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.core.azkar.AzkarEntry
import com.mutqin.core.azkar.AzkarKind
import com.mutqin.core.azkar.DEFAULT_AZKAR_GROUP
import com.mutqin.core.azkar.TASBIH_GROUP
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.components.ArabicBand
import com.mutqin.ui.components.CardShape
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.theme.Card
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.QuranTextStyle
import java.util.UUID

/**
 * My Bookmarks: the passages this learner chose to keep.
 *
 * Not a second Duas screen. The app already ships supplications and the whole
 * mushaf; what it did not do was let a learner pin the three ayat they read
 * before a lesson and the one dua they need on a bad day. Those are saved from
 * where they are read — Duas and the Quran reader — and grouped here by the
 * moment they are reached for.
 *
 * Groups are just names on entries. Deleting the last entry of a group removes
 * its heading, so the screen can never show an empty section.
 */
@Composable
fun AzkarScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val book = store.azkar

    PageScaffold(
        title = "Bookmarks",
        subtitle = "Passages You Saved",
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
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 14.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { AzkarIntro() }

            if (book.entries.isEmpty()) {
                item { AzkarEmpty() }
            } else {
                book.groups.forEach { group ->
                    item(key = "group-$group") {
                        GroupHeader(group = group, count = book.inGroup(group).size)
                    }
                    items(book.inGroup(group), key = { it.id }) { entry ->
                        AzkarCard(
                            entry = entry,
                            onRemove = { store.removeAzkar(entry.id) },
                            onCount = {
                                // Same passage, filed under the Tasbih group. The
                                // bookmark stays where it is; this adds a copy the
                                // counter can hold beads for.
                                store.addAzkar(
                                    entry.copy(
                                        id = UUID.randomUUID().toString(),
                                        group = TASBIH_GROUP,
                                        kind = AzkarKind.DHIKR,
                                        contentKey = "tasbih:${entry.contentKey}",
                                    ),
                                )
                            },
                        )
                    }
                }
            }

            item {
                Text(
                    text = "To save a passage, open Duas or tap an ayah in the Qur'an and " +
                        "choose Add to Bookmark. The playlist button files a copy under " +
                        "Tasbih so it can be counted. Everything here stays on this device.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun AzkarIntro() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(GoldWash.copy(alpha = 0.55f))
            .border(1.dp, Gold.copy(alpha = 0.22f), CardShape)
            .padding(18.dp),
    ) {
        Text(
            text = "YOUR OWN COLLECTION",
            style = MaterialTheme.typography.labelSmall,
            color = GoldDeep,
        )
        Text(
            text = "Ayahs and supplications you saved, kept under the moment you reach " +
                "for them. Nothing is recommended here automatically: this page only " +
                "holds what you put in it.",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = InkSoft,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun AzkarEmpty() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Card)
            .border(1.dp, Gold.copy(alpha = 0.18f), CardShape)
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Nothing saved yet",
            style = MaterialTheme.typography.titleMedium,
            color = Ink,
        )
        Text(
            text = "Open Duas and tap the bookmark on a supplication, or tap any ayah " +
                "in the Qur'an and choose Add to Bookmark. Name a group — \"Morning\", " +
                "\"Before a lesson\" — and it appears here.",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = InkSoft,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun GroupHeader(group: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = group.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = GoldDeep,
        )
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Gold.copy(alpha = 0.35f)),
        )
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
        )
    }
}

@Composable
private fun AzkarCard(
    entry: AzkarEntry,
    onRemove: () -> Unit,
    onCount: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Card)
            .border(1.dp, Gold.copy(alpha = 0.18f), CardShape)
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.kind.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = GoldDeep,
            )
            Spacer(Modifier.weight(1f))
            if (entry.group != TASBIH_GROUP) {
                IconButton(onClick = onCount) {
                    Icon(
                        Icons.Filled.PlaylistAdd,
                        contentDescription = "Count ${entry.title} in the Tasbih",
                        tint = GoldDeep,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Remove ${entry.title}",
                    tint = InkFaint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Column(Modifier.padding(end = 8.dp)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                color = Ink,
            )

            if (entry.arabic.isNotBlank()) {
                ArabicBand(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = entry.arabic,
                            style = QuranTextStyle.copy(fontSize = 24.sp, lineHeight = 50.sp),
                            color = Primary,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Text(
                text = entry.meaning,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSoft,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = entry.source,
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/**
 * The group picker shown by Duas and the Quran reader.
 *
 * Existing groups are one tap; a new one is typed. Both paths end at the same
 * place — a name on the saved entry — so there is no separate "create group"
 * step that could leave an empty heading behind.
 */
@Composable
fun AddToAzkarDialog(
    title: String,
    groups: List<String>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val known = remember(groups) { groups.ifEmpty { listOf(DEFAULT_AZKAR_GROUP) } }
    var selected by remember(known) { mutableStateOf(known.first()) }
    var custom by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Cream,
        title = {
            Text(
                text = "Add to Bookmark",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
            )
        },
        text = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
                Text(
                    text = "GROUP",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldDeep,
                    modifier = Modifier.padding(top = 14.dp),
                )
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(known.size) { index ->
                        AppChip(
                            label = known[index],
                            selected = custom.isBlank() && known[index] == selected,
                            onClick = {
                                selected = known[index]
                                custom = ""
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it.take(30) },
                    label = { Text("New group") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(custom.trim().ifEmpty { selected }) },
            ) {
                Text("Save", color = Primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = InkSoft)
            }
        },
    )
}

/**
 * Build a saved entry with a fresh id.
 *
 * [contentKey] identifies the passage itself (`dua:EASE`, `ayah:2:255`) so the
 * same passage cannot be saved twice into one group, while the id lets the same
 * passage live in two groups as two separate, individually removable cards.
 */
internal fun azkarEntry(
    group: String,
    kind: AzkarKind,
    title: String,
    arabic: String,
    meaning: String,
    source: String,
    contentKey: String,
): AzkarEntry = AzkarEntry(
    id = UUID.randomUUID().toString(),
    group = group,
    kind = kind,
    title = title,
    arabic = arabic,
    meaning = meaning,
    source = source,
    contentKey = contentKey,
)
