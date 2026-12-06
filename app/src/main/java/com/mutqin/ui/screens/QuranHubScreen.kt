package com.mutqin.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mutqin.core.goal.QuranGoal
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.components.PillShape
import com.mutqin.ui.components.ProgressBar
import com.mutqin.ui.theme.CardAlt
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft


/**
 * The Quran tab is a chooser, not a mode switch.
 *
 * Recite and Memorize were the only two modes when this screen was a segmented
 * toggle, but they are not the only two things the Quran section does. A
 * vertical list of destinations grows by one row per mode without redesigning
 * the tab, and each mode gets the whole screen instead of sharing it with a
 * control strip.
 *
 * Goals sit above the modes because they are the part of the tab that belongs
 * to this learner rather than to the app: an active goal is a promise with a
 * progress bar, and the New Goal button is the one action that creates one.
 */
@Composable
fun QuranHubScreen(
    onOpenRecite: () -> Unit,
    onOpenMemorize: () -> Unit,
    onOpenRevision: () -> Unit,
    onOpenGoal: (String) -> Unit,
) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val today = remember { store.today() }
    var showGoalDialog by rememberSaveable { mutableStateOf(false) }
    var goalToDelete by remember { mutableStateOf<QuranGoal?>(null) }

    val activeGoals = store.goals.filter { it.isActiveOn(today) }

    Box(Modifier.fillMaxSize()) {
        PageScaffold(title = "Quran", subtitle = "Recite \u00b7 Memorize \u00b7 Revise") {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 16.dp, bottom = LIST_BOTTOM_PADDING),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (activeGoals.isNotEmpty()) {
                    item {
                        Text(
                            text = "YOUR GOALS",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    items(activeGoals, key = { it.id }) { goal ->
                        ActiveGoalCard(
                            goal = goal,
                            today = today,
                            onClick = { onOpenGoal(goal.id) },
                            onDelete = { goalToDelete = goal },
                        )
                    }
                    item {
                        Text(
                            text = "MODES",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }

                item {
                    ModeCard(
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        title = "Recite",
                        body = "Read and listen to all 114 surahs.",
                        onClick = onOpenRecite,
                    )
                }
                item {
                    ModeCard(
                        icon = Icons.Filled.Star,
                        title = "Memorize",
                        body = "Your hifz dashboard and daily lessons.",
                        onClick = onOpenMemorize,
                    )
                }
                item {
                    ModeCard(
                        icon = Icons.Filled.RecordVoiceOver,
                        title = "Revision",
                        body = "Choose a surah and read it to the Ustadh.",
                        onClick = onOpenRevision,
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showGoalDialog = true },
            containerColor = Primary,
            contentColor = OnPrimary,
            icon = {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            text = { Text("New Goal") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 104.dp),
        )
    }

    if (showGoalDialog) {
        QuranGoalDialog(
            onDismiss = { showGoalDialog = false },
            onCreate = { goal ->
                store.addGoal(goal)
                showGoalDialog = false
            },
        )
    }

    // Deleting is the only way out of a goal that was set by mistake, and
    // there was no way to do it at all: goals could be created but never
    // removed, so a wrong range sat on Home for good. The confirmation is
    // deliberate — the covered-ayat record goes with it.
    goalToDelete?.let { goal ->
        AlertDialog(
            onDismissRequest = { goalToDelete = null },
            containerColor = Cream,
            title = {
                Text(
                    text = "Delete this goal?",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                )
            },
            text = {
                Text(
                    text = "${goal.type.label} \u00b7 ${goal.range.label()}. Its recorded " +
                        "progress is removed too. Memorised ayat stay credited.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.deleteGoal(goal.id)
                    goalToDelete = null
                }) {
                    Text("Delete", color = Gold)
                }
            },
            dismissButton = {
                TextButton(onClick = { goalToDelete = null }) {
                    Text("Keep", color = InkSoft)
                }
            },
        )
    }
}

/**
 * One active goal: what it is, how far it has come, and whether it is late.
 *
 * The bar is the whole range, not today's share. A goal completes when every
 * ayah in it has been covered, so a percentage that reset at midnight would
 * make a nearly-finished goal look untouched.
 */
@Composable
private fun ActiveGoalCard(
    goal: QuranGoal,
    today: String,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val progress = goal.progress()
    val overdue = goal.isOverdueOn(today)
    AppCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(PrimarySoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${goal.type.label} \u00b7 ${goal.range.label()}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = goal.statusLabel(today),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (overdue) Gold else InkSoft,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete goal",
                        tint = InkFaint,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = InkFaint,
                )
            }
            ProgressBar(
                progress = progress.fraction,
                modifier = Modifier.padding(top = 12.dp),
                progressColor = Gold,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${progress.covered} of ${progress.total} ayat",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                )
                Text(
                    text = "${(progress.fraction * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = Primary,
                )
            }
        }
    }
}

/** One destination: icon, name, what it is for, and a chevron. */
@Composable
private fun ModeCard(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
) {
    AppCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(PrimarySoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = InkFaint,
            )
        }
    }
}

/** The 114-surah table of contents, for reading. */
@Composable
fun ReciteScreen(
    onOpenSurah: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val audioStore = remember(context) { com.mutqin.audio.AudioStoreHolder.get(context) }
    PageScaffold(
        title = "Recite",
        subtitle = "All 114 surahs",
        headerAccessory = { BackButton(onBack) },
    ) {
        Column(Modifier.fillMaxSize()) {
            DownloadAllCard(
                audioStore = audioStore,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            ReciteSurahList(
                onOpenSurah = onOpenSurah,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * One download for the whole recitation.
 *
 * The per-surah download still exists in the reader; this is the other intent —
 * "make the Quran available offline" — which used to mean opening 114 screens.
 */
@Composable
private fun DownloadAllCard(
    audioStore: com.mutqin.audio.AudioStore,
    modifier: Modifier = Modifier,
) {
    val revision = audioStore.revision
    val bulk = audioStore.bulk
    val totalSurahs = remember { bundledSurahs.size }
    val storedSurahs = remember(revision, totalSurahs) {
        bundledSurahs.count { audioStore.isComplete(it) }
    }

    AppCard(modifier = modifier.fillMaxWidth(), container = PrimarySoft) {
        Column {
            Text(
                text = if (storedSurahs == totalSurahs) "The recitation is offline" else "Recitation audio",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
            )
            Text(
                text = when {
                    bulk?.running == true ->
                        "Downloading ${bulk.done} of ${bulk.total} ayat · ${storedSurahs} of $totalSurahs surahs"
                    bulk?.failed != null -> bulk.failed
                    storedSurahs == totalSurahs -> "All 114 surahs are on this device. Listening works with no connection."
                    else -> "$storedSurahs of $totalSurahs surahs downloaded. Mishary Alafasy, one download then offline."
                },
                style = MaterialTheme.typography.labelSmall,
                color = InkSoft,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (bulk?.running == true) {
                ProgressBar(
                    progress = bulk.fraction,
                    modifier = Modifier.padding(top = 8.dp),
                    progressColor = Primary,
                )
                TextButton(onClick = { audioStore.cancelDownloadAll() }) {
                    Text("Cancel", color = InkSoft)
                }
            } else if (storedSurahs < totalSurahs) {
                TextButton(
                    onClick = { audioStore.downloadAll() },
                    enabled = bulk?.running != true,
                ) {
                    Text("Download the whole recitation", color = Primary)
                }
            }
        }
    }
}

/** The Memorize dashboard, as its own screen rather than half of the Quran tab. */
@Composable
fun MemorizeScreen(
    onStartSurah: (Int) -> Unit,
    onBack: () -> Unit,
) {
    PageScaffold(
        title = "Memorize",
        subtitle = "Your hifz dashboard",
        headerAccessory = { BackButton(onBack) },
    ) {
        MemorizeDashboard(onStartSurah = onStartSurah)
    }
}

@Composable
internal fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            tint = Primary,
        )
    }
}

/**
 * All 114 surahs, for reading.
 *
 * Number, Arabic name, transliterated name and juz — the four things needed to
 * find a surah. The Arabic name is the one a learner actually recognises, so it
 * carries the visual weight.
 *
 * Search is a filter over the same 114 rows, not a separate result model: a
 * learner typing "kahf" or "18" or "الكهف" is looking for one row and should see
 * the list close around it.
 */
@Composable
internal fun ReciteSurahList(
    onOpenSurah: (Int) -> Unit,
    placeholder: String = "Search surah name or number",
    modifier: Modifier = Modifier,
) {
    val surahs = remember { bundledSurahs }
    var query by rememberSaveable { mutableStateOf("") }

    val visible = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            surahs
        } else {
            surahs.filter { surah ->
                surah.name.lowercase().contains(q) ||
                    surah.nameArabic.contains(query.trim()) ||
                    surah.id.toString() == q
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SurahSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = placeholder,
            )
        }

        if (visible.isEmpty()) {
            item {
                Text(
                    text = "No surah matches \u201c$query\u201d.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        items(visible, key = { it.id }) { surah ->
            SurahListRow(
                surah = surah,
                onClick = { onOpenSurah(surah.id) },
            )
        }
    }
}

/** Pill search field, matching the one on the Memorize dashboard. */
@Composable
private fun SurahSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium,
                color = InkFaint,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = InkFaint,
                modifier = Modifier.size(20.dp),
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        shape = PillShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = CardAlt,
            unfocusedContainerColor = CardAlt,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = Ink,
            unfocusedTextColor = Ink,
            cursorColor = Primary,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
}

/**
 * One row in a surah list: number, names, juz, and whatever the caller puts on
 * the right.
 */
@Composable
internal fun SurahListRow(
    surah: Surah,
    onClick: (() -> Unit)?,
    trailing: @Composable (() -> Unit) = {},
) {
    AppCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(PillShape)
                    .background(PrimarySoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${surah.id}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = surah.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                Text(
                    text = "Juz ${surah.juz} \u00b7 ${surah.ayahCount} verses",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = surah.nameArabic,
                    style = MaterialTheme.typography.titleMedium,
                    color = Primary,
                )
            }
            trailing()
        }
    }
}
