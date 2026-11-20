package com.mutqin.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mutqin.ui.components.PageScaffold

/**
 * Hadith browser.
 *
 * The web app used `random-hadith-generator.vercel.app/{book}/`, which returns a
 * single random narration and is not browsable. It also built jsDelivr URLs for
 * the full fawazahmed0 dataset but never fetched them — dead code that is not
 * worth porting. A real browse/search screen should use the jsDelivr dataset,
 * cached locally.
 */
@Composable
fun HadithScreen() {
    val collections = remember {
        listOf("Bukhari" to 7563, "Muslim" to 3032, "Abu Dawud" to 4590, "Tirmidzi" to 3625, "Nasa'i" to 5364)
    }
    var selected by remember { mutableStateOf(collections.first().first) }

    PageScaffold(title = "Hadith", subtitle = "Narrations") {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(collections.size) { index ->
                val (name, _) = collections[index]
                FilterChip(
                    selected = name == selected,
                    onClick = { selected = name },
                    label = { Text(name) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Network layer not wired yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "The web app only fetched a single random narration per load " +
                                "and had no caching, so nothing worked offline.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}