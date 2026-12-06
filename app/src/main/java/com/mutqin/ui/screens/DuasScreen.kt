package com.mutqin.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.outlined.BookmarkAdd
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.R
import com.mutqin.audio.NarrationVoice
import com.mutqin.audio.rememberNarrationVoice
import android.widget.Toast
import com.mutqin.core.azkar.AzkarKind
import com.mutqin.core.azkar.TASBIH_GROUP
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.components.ArabicBand
import com.mutqin.ui.components.CardShape
import com.mutqin.ui.components.GoldRule
import com.mutqin.ui.components.ListenPill
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.theme.Card
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.QuranTextStyle

/**
 * Duas for memorising.
 *
 * Opened the same way as Hadith now: a shelf of moments with a photograph each
 * — study, a hard day, the heart, gratitude — then the list itself. The list is
 * searchable, and every supplication can be read aloud in English or saved into
 * Bookmarks under a group the learner names.
 *
 * Arabic is Arabic: it sits on its own band in the Quranic face, and the
 * translation underneath supports it rather than replacing it. The Arabic is
 * never synthesised — a machine reading of a supplication is neither the dua nor
 * a recitation of it.
 */
@Composable
fun DuasScreen(onBack: () -> Unit) {
    val voice = rememberNarrationVoice()
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    var topic by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf<Duas?>(null) }

    val open = topic
    if (open == null) {
        DuasMosaic(onOpen = { topic = it }, onBack = onBack)
    } else {
        DuasList(
            topic = open,
            voice = voice,
            onBack = { topic = null },
            onAddToAzkar = { saving = it },
            onAddToTasbih = { dua ->
                // Filed under the Tasbih group in the same saved collection: one
                // source of truth, and it is countable from the next open.
                store.addAzkar(
                    azkarEntry(
                        group = TASBIH_GROUP,
                        kind = AzkarKind.DHIKR,
                        title = dua.title,
                        arabic = dua.arabic,
                        meaning = dua.translation,
                        source = dua.source,
                        contentKey = "tasbih:dua:${dua.name}",
                    ),
                )
                Toast.makeText(
                    context,
                    "Added to Tasbih — count it in More → Tasbih.",
                    Toast.LENGTH_SHORT,
                ).show()
            },
        )
    }

    // One dialog for the screen: the entry is built when Save is pressed, so a
    // dismissed dialog never leaves a saved passage behind.
    saving?.let { dua ->
        AddToAzkarDialog(
            title = dua.title,
            groups = store.azkar.groups,
            onSave = { group ->
                store.addAzkar(
                    azkarEntry(
                        group = group,
                        kind = AzkarKind.DUA,
                        title = dua.title,
                        arabic = dua.arabic,
                        meaning = dua.translation,
                        source = dua.source,
                        contentKey = "dua:${dua.name}",
                    ),
                )
                saving = null
            },
            onDismiss = { saving = null },
        )
    }
}

private val duaTopics: List<String> get() = Duas.entries.map { it.topic }.distinct()

/** The landing shelf: one photograph per moment. */
@Composable
private fun DuasMosaic(onOpen: (String) -> Unit, onBack: () -> Unit) {
    PageScaffold(
        title = "Duas",
        subtitle = "By Moment · For Memorising",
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
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 14.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(GoldWash.copy(alpha = 0.5f))
                        .border(1.dp, Gold.copy(alpha = 0.22f), CardShape)
                        .padding(18.dp),
                ) {
                    Text(
                        text = "ASK FOR THE SITTING",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldDeep,
                    )
                    Text(
                        text = "Supplications for the moments around memorising: " +
                            "before you begin, when a page will not stay, and when it " +
                            "finally does.",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        ),
                        color = InkSoft,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            items(duaTopics) { moment ->
                MomentTile(
                    topic = moment,
                    count = Duas.entries.count { it.topic == moment },
                    onClick = { onOpen(moment) },
                )
            }
        }
    }
}

@Composable
private fun MomentTile(topic: String, count: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Image(
            painter = painterResource(imageForTopic(topic)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.35f to Color.Transparent,
                        1f to Ink.copy(alpha = 0.9f),
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp)),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            Text(
                text = topic,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (count == 1) "1 dua" else "$count duas",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** One moment's supplications, searchable, each with listen and save. */
@Composable
private fun DuasList(
    topic: String,
    voice: NarrationVoice,
    onBack: () -> Unit,
    onAddToAzkar: (Duas) -> Unit,
    onAddToTasbih: (Duas) -> Unit,
) {
    val all = remember(topic) { Duas.entries.filter { it.topic == topic } }
    var query by remember(topic) { mutableStateOf("") }
    val entries = remember(all, query) {
        val q = query.trim()
        if (q.isEmpty()) {
            all
        } else {
            all.filter {
                it.title.contains(q, true) ||
                    it.translation.contains(q, true) ||
                    it.arabic.contains(q, true) ||
                    it.source.contains(q, true)
            }
        }
    }

    PageScaffold(
        title = topic,
        subtitle = "${all.size} supplications",
        headerAccessory = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to moments",
                    tint = Primary,
                )
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 12.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(60) },
                    placeholder = { Text("Search duas…", color = InkFaint) },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = InkFaint)
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Clear search",
                                    tint = InkFaint,
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (entries.isEmpty()) {
                item {
                    Text(
                        text = "Nothing here matches “${query.trim()}”.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }

            items(entries.size) { index ->
                val dua = entries[index]
                DuaEntry(
                    dua = dua,
                    number = all.indexOf(dua) + 1,
                    speaking = voice.speakingKey == dua.name,
                    canSpeak = voice.available,
                    onListen = {
                        voice.toggle(
                            dua.name,
                            "${dua.title}. ${dua.translation} From ${dua.source}.",
                        )
                    },
                    onAddToAzkar = { onAddToAzkar(dua) },
                    onAddToTasbih = { onAddToTasbih(dua) },
                )
            }

            item {
                Text(
                    text = "The Arabic is from the Qur'an where a verse is named, and " +
                        "from the recorded supplication where a collection is named. " +
                        "Translations are the app's own and sit under the Arabic.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** One supplication: number, Arabic band, meaning, source, listen and save. */
@Composable
private fun DuaEntry(
    dua: Duas,
    number: Int,
    speaking: Boolean,
    canSpeak: Boolean,
    onListen: () -> Unit,
    onAddToAzkar: () -> Unit,
    onAddToTasbih: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Card)
            .border(
                width = 1.dp,
                color = if (speaking) Gold.copy(alpha = 0.8f) else Gold.copy(alpha = 0.18f),
                shape = CardShape,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "DUA %02d".format(number),
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = dua.topic.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = GoldDeep,
            )
        }

        Text(
            text = dua.title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp),
            color = Ink,
            modifier = Modifier.padding(top = 6.dp),
        )

        ArabicBand(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = dua.arabic,
                    style = QuranTextStyle.copy(fontSize = 24.sp, lineHeight = 52.sp),
                    color = Primary,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Text(
            text = dua.translation,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSoft,
            modifier = Modifier.padding(top = 12.dp),
        )

        GoldRule(Modifier.padding(top = 12.dp), width = 30.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = dua.source,
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onAddToTasbih) {
                Icon(
                    Icons.Filled.PlaylistAdd,
                    contentDescription = "Add ${dua.title} to the Tasbih",
                    tint = GoldDeep,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onAddToAzkar) {
                Icon(
                    Icons.Outlined.BookmarkAdd,
                    contentDescription = "Add ${dua.title} to Azkar",
                    tint = GoldDeep,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (canSpeak) {
                ListenPill(speaking = speaking, onClick = onListen)
            }
        }
    }
}

/** The photograph for a moment. Bundled so it reads offline. */
@DrawableRes
private fun imageForTopic(topic: String): Int = when (topic) {
    "Study & memory" -> R.drawable.dua_study
    "When it is hard" -> R.drawable.dua_hard
    "The heart" -> R.drawable.dua_heart
    "Gratitude" -> R.drawable.dua_gratitude
    else -> R.drawable.dua_study
}
