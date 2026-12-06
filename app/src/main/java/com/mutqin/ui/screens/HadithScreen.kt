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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.R
import com.mutqin.audio.NarrationVoice
import com.mutqin.audio.rememberNarrationVoice
import com.mutqin.core.hadith.Hadith
import com.mutqin.core.hadith.HadithGrade
import com.mutqin.core.hadith.HadithTopic
import com.mutqin.core.hadith.bundledHadith
import com.mutqin.core.hadith.hadithFor
import com.mutqin.ui.components.ArabicBand
import com.mutqin.ui.components.CardShape
import com.mutqin.ui.components.GradeBadge
import com.mutqin.ui.components.GoldRule
import com.mutqin.ui.components.ListenPill
import com.mutqin.ui.components.OrnamentRule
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
 * Hadith, opened as a picture shelf rather than a decorated list.
 *
 * Every theme now has a photograph of the thing it is about — a lit lamp, a
 * prayer hall, dates on a cloth — because that is what the reference apps do and
 * what makes a category recognisable before its label is read. The names are
 * still there, but the tile is an image first.
 *
 * Choosing one opens the reading list: English, then the Arabic wording, then
 * the narrator and collection and the grade. Search sits at the top, because
 * once a learner knows what they are looking for, browsing is the long way
 * round.
 */
@Composable
fun HadithScreen() {
    var open by remember { mutableStateOf<HadithTopic?>(null) }
    val voice = rememberNarrationVoice()

    val topic = open
    if (topic == null) {
        HadithMosaic(onOpen = { open = it })
    } else {
        HadithReader(
            topic = topic,
            voice = voice,
            onBack = { open = null },
        )
    }
}

/** The landing screen: a featured narration, then the themes as photographs. */
@Composable
private fun HadithMosaic(onOpen: (HadithTopic) -> Unit) {
    val featured = bundledHadith.first { it.topic == HadithTopic.INTENTION }

    PageScaffold(title = "Hadith", subtitle = "By Theme · As Narrated") {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 14.dp)) {
                    FeaturedHadith(hadith = featured, onOpen = { onOpen(featured.topic) })
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "CHOOSE A THEME",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldDeep,
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(Gold.copy(alpha = 0.35f)),
                    )
                }
            }

            items(HadithTopic.entries) { topic ->
                val entries = hadithFor(topic)
                TopicTile(
                    topic = topic,
                    count = entries.size,
                    onClick = { onOpen(topic) },
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                GradeLegend(modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

/** The one narration the screen leads with, over its own photograph. */
@Composable
private fun FeaturedHadith(hadith: Hadith, onOpen: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Card)
            .border(1.dp, Gold.copy(alpha = 0.28f), CardShape)
            .clickable(onClick = onOpen),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
        ) {
            Image(
                painter = painterResource(imageFor(hadith.topic)),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Ink.copy(alpha = 0.72f)),
                        ),
                    ),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TODAY'S ENTRY",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
            GradeBadge(
                grade = hadith.grade,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp),
            )
            Text(
                text = hadith.topic.label,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "“${hadith.text}”",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 20.sp,
                    lineHeight = 29.sp,
                ),
                color = Ink,
                textAlign = TextAlign.Center,
            )

            OrnamentRule(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 10.dp),
            )

            Text(
                text = "${hadith.narrator.uppercase()} · ${hadith.source.uppercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = InkSoft,
                textAlign = TextAlign.Center,
            )

            TextButton(onClick = onOpen) {
                Text(
                    text = "Explore ${hadith.topic.label}",
                    color = Primary,
                )
            }
        }
    }
}

/**
 * One theme as a photograph: the image carries the tile, the label sits over it.
 *
 * No brass medallion and no drawn frame — the picture is the design. A bottom
 * scrim keeps the white label legible over any of them, and the count stays
 * small because it is a detail, not the subject.
 */
@Composable
private fun TopicTile(
    topic: HadithTopic,
    count: Int,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Image(
            painter = painterResource(imageFor(topic)),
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
                text = topic.label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$count narrations",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** What the three grades mean, said once and plainly. */
@Composable
private fun GradeLegend(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(GoldWash.copy(alpha = 0.5f))
            .border(1.dp, Gold.copy(alpha = 0.22f), CardShape)
            .padding(18.dp),
    ) {
        Text(
            text = "HOW STRONG IS IT?",
            style = MaterialTheme.typography.labelSmall,
            color = GoldDeep,
        )
        Text(
            text = "A narration is not quoted in this app without its grade. " +
                "Numbers are omitted deliberately: they differ between editions, " +
                "so each entry names its narrator and collection instead.",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = InkSoft,
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        HadithGrade.entries.forEach { grade ->
            Row(
                modifier = Modifier.padding(vertical = 5.dp),
                verticalAlignment = Alignment.Top,
            ) {
                GradeBadge(grade)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = grade.detail,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 17.sp),
                    color = InkSoft,
                )
            }
        }
    }
}

/** One theme's narrations: searchable, English first, then the Arabic. */
@Composable
private fun HadithReader(
    topic: HadithTopic,
    voice: NarrationVoice,
    onBack: () -> Unit,
) {
    val all = remember(topic) { hadithFor(topic) }
    var query by remember(topic) { mutableStateOf("") }
    val entries = remember(all, query) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter { it.matches(q) }
    }

    PageScaffold(
        title = topic.label,
        subtitle = "${all.size} narrations · graded",
        headerAccessory = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to themes",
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
                    placeholder = { Text("Search ${topic.label}…", color = InkFaint) },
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
                        text = "Nothing in ${topic.label} matches “${query.trim()}”. " +
                            "Search the hadith text, the Arabic, or a narrator's name.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }

            items(entries.size) { index ->
                HadithEntry(
                    hadith = entries[index],
                    number = all.indexOf(entries[index]) + 1,
                    voice = voice,
                )
            }

            item {
                Text(
                    text = "Graded from the collection each narration is carried by. " +
                        "Where scholars differ, the collection named under the text is " +
                        "the place to check.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** One narration: number, grade, English, Arabic, chain, and a voice to read it. */
@Composable
private fun HadithEntry(
    hadith: Hadith,
    number: Int,
    voice: NarrationVoice,
) {
    val key = "hadith-${hadith.topic.name}-$number"
    val speaking = voice.speakingKey == key

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Card)
            .border(
                width = 1.dp,
                color = if (speaking) Gold.copy(alpha = 0.75f) else Gold.copy(alpha = 0.18f),
                shape = CardShape,
            )
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "№ %02d".format(number),
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
            )
            Spacer(Modifier.weight(1f))
            GradeBadge(hadith.grade)
        }

        // English first, as asked, so the meaning is read before the wording.
        Text(
            text = hadith.text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 19.sp,
                lineHeight = 28.sp,
            ),
            color = Ink,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.padding(top = 10.dp),
        )

        if (hadith.arabic.isNotBlank()) {
            ArabicBand(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = hadith.arabic,
                        style = QuranTextStyle.copy(fontSize = 24.sp, lineHeight = 52.sp),
                        color = Primary,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        OrnamentRule(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "NARRATED BY ${hadith.narrator.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldDeep,
                )
                Text(
                    text = hadith.source,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            if (voice.available) {
                ListenPill(
                    speaking = speaking,
                    onClick = {
                        voice.toggle(
                            key,
                            "${hadith.text} Narrated by ${hadith.narrator}. ${hadith.source}.",
                        )
                    },
                )
            }
        }
    }
}

/** True when any searchable field of the narration contains [query]. */
private fun Hadith.matches(query: String): Boolean =
    text.contains(query, ignoreCase = true) ||
        arabic.contains(query, ignoreCase = true) ||
        narrator.contains(query, ignoreCase = true) ||
        source.contains(query, ignoreCase = true) ||
        topic.label.contains(query, ignoreCase = true)

/** The photograph for a theme. One per category, bundled so it works offline. */
@DrawableRes
private fun imageFor(topic: HadithTopic): Int = when (topic) {
    HadithTopic.INTENTION -> R.drawable.hadith_intention
    HadithTopic.PRAYER -> R.drawable.hadith_prayer
    HadithTopic.QURAN -> R.drawable.hadith_quran
    HadithTopic.CHARACTER -> R.drawable.hadith_character
    HadithTopic.PATIENCE -> R.drawable.hadith_patience
    HadithTopic.GRATITUDE -> R.drawable.hadith_gratitude
    HadithTopic.KNOWLEDGE -> R.drawable.hadith_knowledge
    HadithTopic.FAMILY -> R.drawable.hadith_family
    HadithTopic.CHARITY -> R.drawable.hadith_charity
    HadithTopic.REPENTANCE -> R.drawable.hadith_repentance
    HadithTopic.DHIKR -> R.drawable.hadith_dhikr
    HadithTopic.SPEECH -> R.drawable.hadith_speech
    HadithTopic.BROTHERHOOD -> R.drawable.hadith_brotherhood
    HadithTopic.SINCERITY -> R.drawable.hadith_sincerity
}
