package com.mutqin.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mutqin.core.hadith.Hadith
import com.mutqin.core.hadith.HadithTopic
import com.mutqin.core.hadith.bundledHadith
import com.mutqin.core.hadith.hadithFor
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.Primary

/**
 * Hadith by theme.
 *
 * The learner arrives with a question about their day ("I keep losing what I
 * memorised"), not with a collection in mind, so the themes are the navigation
 * and the collection is the attribution. Everything here is bundled: the screen
 * reads the same offline as online, which is the only way a memorisation aid can
 * be trusted in a masjid with no signal.
 */
@Composable
fun HadithScreen() {
    var selected by remember { mutableStateOf<HadithTopic?>(null) }

    // All themes is the grouped view; one theme is just its own list.
    val entries: List<Hadith> = remember(selected) {
        selected?.let { hadithFor(it) } ?: bundledHadith
    }

    PageScaffold(title = "Hadith", subtitle = "By theme") {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                AppChip(
                    label = "All",
                    selected = selected == null,
                    onClick = { selected = null },
                )
            }
            items(HadithTopic.entries) { topic ->
                AppChip(
                    label = topic.label,
                    selected = selected == topic,
                    onClick = { selected = if (selected == topic) null else topic },
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(entries.size) { index ->
                val hadith = entries[index]
                val previous = entries.getOrNull(index - 1)
                // A heading only where the theme changes, so "All" reads as
                // chapters rather than as thirteen labels.
                if (selected == null && previous?.topic != hadith.topic) {
                    Text(
                        text = hadith.topic.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Gold,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = if (index == 0) 0.dp else 12.dp),
                    )
                }
                AppCard {
                    Column {
                        Text(
                            text = hadith.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Ink,
                        )
                        Text(
                            text = "Narrated by ${hadith.narrator}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Primary,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        Text(
                            text = hadith.source,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }

            item {
                Text(
                    text = "All narrations are bundled with the app. Numbers are " +
                        "omitted deliberately: they differ between editions, so each " +
                        "entry names its narrator and collection instead.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}
