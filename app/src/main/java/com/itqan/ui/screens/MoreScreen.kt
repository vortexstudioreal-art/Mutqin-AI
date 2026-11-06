package com.itqan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.itqan.ui.components.AppCard
import com.itqan.ui.components.SectionHeader
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.PrimarySoft

/**
 * The fourth tab: a drawer, not an activity.
 *
 * The bar used to be Home · Quran · Salah · Settings, which spent a whole tab on a
 * screen opened once a month. Everything optional — appearance, the speech model,
 * Hadith, duas — lives behind this one row, while the three tabs beside it stay the
 * three things done every day.
 */
@Composable
fun MoreScreen(
    onQuranSettings: () -> Unit,
    onHadith: () -> Unit,
    onSpeechEngine: () -> Unit,
    onDuas: () -> Unit,
    onAbout: () -> Unit,
    onProfile: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { SectionHeader(title = "More", subtitle = "Your Path & Tools") }

        item {
            AppCard {
                Column {
                    MoreRow(
                        icon = Icons.Filled.Person,
                        title = "Profile & Streak",
                        subtitle = "Days in a row, ayat memorised, surahs learned",
                        onClick = onProfile,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    MoreRow(
                        icon = Icons.Filled.Settings,
                        title = "Quran Settings",
                        subtitle = "Appearance, reciter, mushaf style, learning style",
                        onClick = onQuranSettings,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    MoreRow(
                        icon = Icons.Filled.Mic,
                        title = "Speech Engine",
                        subtitle = "Offline model status and a microphone test",
                        onClick = onSpeechEngine,
                    )
                }
            }
        }

        item {
            AppCard {
                Column {
                    MoreRow(
                        icon = Icons.Filled.AutoStories,
                        title = "Hadith",
                        subtitle = "Sayings of the Prophet \uFDFA",
                        onClick = onHadith,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    MoreRow(
                        icon = Icons.Filled.Insights,
                        title = "Duas",
                        subtitle = "Supplications for memorising and for ease",
                        onClick = onDuas,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    MoreRow(
                        icon = Icons.Filled.Info,
                        title = "About ITQAN AI",
                        subtitle = "Version, sources, and what works offline",
                        onClick = onAbout,
                    )
                }
            }
        }

        item {
            AppCard {
                Column {
                    Text(
                        text = "ITQAN AI",
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                    )
                    Text(
                        text = "Quran memorisation trainer with a spoken Ustadh. " +
                            "Reading, prayer times and qibla work with no connection; " +
                            "recitation audio and the speech model need setting up once.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MoreRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(PrimarySoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = InkSoft)
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = InkSoft,
            modifier = Modifier.size(20.dp),
        )
    }
}
