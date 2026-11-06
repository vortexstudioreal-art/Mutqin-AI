package com.itqan.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.itqan.core.calendar.hijriFromGregorian
import com.itqan.core.hifz.HifzBlockId
import com.itqan.core.hifz.currentStreak
import com.itqan.core.hifz.summarizeHifzToday
import com.itqan.core.hifz.totalAyahsMemorised
import com.itqan.core.learn.formatDailyMinutes
import com.itqan.core.quran.Surah
import com.itqan.core.quran.bundledSurahs
import com.itqan.data.StoreHolder
import com.itqan.ui.components.AppCard
import com.itqan.ui.components.ProgressBar
import com.itqan.ui.theme.Gold
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.OnPrimary
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.PrimarySoft
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/**
 * Home: today, in one screen.
 *
 * Deliberately short. It used to carry an Explore section, a Hadith card and a
 * list of all 114 surahs, which made the daily dashboard indistinguishable from
 * a table of contents. Anything that is browsing rather than today's work lives
 * in the Quran tab; Hadith moved to More.
 */
@Composable
fun HomeScreen(onNavigate: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { StoreHolder.state(context) }

    val surahs = remember { bundledSurahs }
    val today = remember { store.today() }
    val plan = remember(today, store.planRevision) { store.planFor(surahs) }
    val profile = store.profile

    val blocks = remember(plan, today) { summarizeHifzToday(plan, surahs, today) }
    val dueCount = remember(blocks) { blocks.count { it.due } }
    val revisionCount = remember(blocks) { blocks.count { it.due && it.blockId != HifzBlockId.SABAQ } }
    val streak = remember(plan, today) { currentStreak(plan.sessions, today) }
    val memorised = remember(plan) { totalAyahsMemorised(plan.sessions) }

    val sabak = blocks.firstOrNull { it.blockId == HifzBlockId.SABAQ }
    val currentSurah: Surah? = sabak?.surahId?.let { id -> surahs.firstOrNull { it.id == id } }
    val currentAyah: Int = plan.ranges[HifzBlockId.SABAQ]?.fromVerse?.let { idx ->
        currentSurah?.realAyahOf(idx) ?: 1
    } ?: 1
    val currentPercent: Int = currentSurah?.let {
        ((currentAyah.toFloat() / it.ayahCount) * 100).toInt().coerceIn(0, 100)
    } ?: 0

    val dates = remember { DateScroll() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // --- brand + profile ---
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "ITQAN AI",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Primary,
                    )
                    Text(
                        text = "Assalamu Alaikum",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                }
                IconButton(
                    onClick = { onNavigate("/more/profile") },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(PrimarySoft),
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = "Profile",
                        tint = Primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // --- dates ---
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = dates.gregorian,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                )
                Box(
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .size(3.dp)
                        .clip(CircleShape)
                        .background(Gold),
                )
                Text(
                    text = dates.hijri,
                    style = MaterialTheme.typography.labelSmall,
                    color = Gold,
                )
            }
        }

        // --- today's plan ---
        item {
            AppCard(container = PrimarySoft) {
                Column {
                    Text(
                        text = "Today's Plan",
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                    )
                    Text(
                        text = "${store.dailyAyahEstimate()} New  +  $revisionCount Revision",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        text = "${formatDailyMinutes(profile.dailyMinutes)} a day · ${profile.style.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        // --- continue learning ---
        item {
            AppCard {
                Column {
                    Text(
                        text = "Continue Learning",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = if (currentSurah != null) {
                            "${currentSurah.name} · Ayah $currentAyah of ${currentSurah.ayahCount}"
                        } else {
                            "No surah in your plan yet"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Row(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProgressBar(
                            progress = currentPercent / 100f,
                            modifier = Modifier.weight(1f),
                            progressColor = Primary,
                        )
                        Text(
                            text = "  $currentPercent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = Primary,
                        )
                    }
                    Button(
                        onClick = { onNavigate("/revision/surah/${currentSurah?.id ?: 1}") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Primary,
                            contentColor = OnPrimary,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp)
                            .height(46.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Continue")
                    }
                }
            }
        }

        // --- revision due ---
        item {
            AppCard {
                Column {
                    Text(
                        text = "Revision Due",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    val sabqi = blocks.firstOrNull { it.blockId == HifzBlockId.SABQI }
                    val sabqiRange = sabqi?.rangeLabel
                    if (sabqi != null && sabqiRange != null) {
                        Text(
                            text = sabqiRange,
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            text = sabqi.subtitle.takeIf { it != sabqiRange } ?: "Sabaq of the last three days",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Button(
                            onClick = { onNavigate("/revision/surah/${sabqi.surahId ?: 1}") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Primary,
                                contentColor = OnPrimary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .height(44.dp),
                        ) {
                            Text("Revise Now")
                        }
                    } else {
                        Text(
                            text = "Nothing due for revision. Your recent sabaq is still fresh.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }

        // --- stats ---
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    modifier = Modifier.weight(1f),
                    value = "$streak",
                    label = if (streak == 1) "DAY STREAK" else "DAYS STREAK",
                    icon = true,
                )
                StatCard(
                    modifier = Modifier.weight(1f),
                    value = "$memorised",
                    label = "AYAHS MEMORISED",
                    icon = false,
                )
            }
        }

        // --- quotation ---
        item {
            AppCard {
                Column {
                    Text(
                        text = "\u201cAnd We will surely make the Quran easy for you to remember.\u201d",
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = FontStyle.Italic,
                        color = InkSoft,
                    )
                    Text(
                        text = "\u2014 Q 54:17",
                        style = MaterialTheme.typography.labelSmall,
                        color = Primary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun StatCard(
    modifier: Modifier = Modifier,
    value: String,
    label: String,
    icon: Boolean,
) {
    AppCard(modifier = modifier) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon) {
                    Icon(
                        Icons.Filled.LocalFireDepartment,
                        contentDescription = null,
                        tint = Gold,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Primary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = InkSoft,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Today's two dates, formatted once per composition rather than per frame. */
private class DateScroll {
    private val now = Calendar.getInstance()

    val gregorian: String = DateFormat
        .getDateInstance(DateFormat.MEDIUM)
        .format(Date())

    val hijri: String = hijriFromGregorian(
        year = now.get(Calendar.YEAR),
        month = now.get(Calendar.MONTH) + 1,
        day = now.get(Calendar.DAY_OF_MONTH),
    ).format()
}
