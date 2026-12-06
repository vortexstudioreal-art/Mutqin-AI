package com.mutqin.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mutqin.core.calendar.hijriFromGregorian
import com.mutqin.core.goal.DailyGoalItem
import com.mutqin.core.goal.SalahState
import com.mutqin.core.goal.buildDailyGoals
import com.mutqin.core.hifz.HifzBlockId
import com.mutqin.core.hifz.dailyTargetReached
import com.mutqin.core.hifz.firstUnpassedVerse
import com.mutqin.core.hifz.isSurahMemorised
import com.mutqin.core.hifz.memorisedAyahsBySurah
import com.mutqin.core.hifz.nextSurahToMemorise
import com.mutqin.core.hifz.summarizeHifzToday
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.salah.Prayer
import com.mutqin.core.salah.formatClock
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.MemmuMascot
import com.mutqin.ui.components.ProgressBar
import com.mutqin.ui.components.memmuMoodForStreak
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Home: today, in one screen.
 *
 * The order is the day's order: how the streak and the remaining time stand,
 * who you are, when you are, what is due from the Quran, the five prayers, and
 * the older memorisation that is starting to fade. The logo moved to the
 * launcher: the dashboard opens with figures, not a mark that pushes the day
 * down the screen.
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

    // The streak that decides MEMMU's face is the Ajr one, not the plan's: it
    // counts a day only when an ayah was actually credited, which is the rule
    // the brief states and the number the learner can verify from their own
    // memory of the week.
    val ajrPoints = store.ajrPoints
    val streak = store.streak(today)

    val todaySessions = remember(plan, today) { plan.sessions.filter { it.date == today } }
    val secondsToday = remember(todaySessions) { todaySessions.sumOf { it.durationSeconds } }
    val covered = remember(plan) { memorisedAyahsBySurah(plan.sessions) }
    val surahsDone = remember(covered, surahs) {
        surahs.count { surah -> (covered[surah.id]?.size ?: 0) >= surah.ayahCount }
    }

    val older = blocks.firstOrNull {
        it.blockId != HifzBlockId.SABAQ && it.due && it.rangeLabel != null
    }

    // Where the learner actually is, not where the starter plan was written.
    // The fixed Sabaq range used to make this card reopen the same surah even
    // after every one of its ayat had been passed.
    val currentSurah = remember(plan, profile.goal) {
        nextSurahToMemorise(surahs, plan.sessions, profile.goal)
    }
    val currentVerse = remember(currentSurah, plan) {
        currentSurah?.let { firstUnpassedVerse(it, plan.sessions) }
    }
    val surahComplete = currentSurah != null && isSurahMemorised(currentSurah, plan.sessions)
    val dailyDone = remember(plan, today, profile) {
        dailyTargetReached(plan.sessions, today, profile.dailyAyahTarget)
    }

    // A countdown of the sitting the learner committed to, not a stopwatch of
    // what they have already spent. Revision and listening are part of the
    // sitting; only the pre-lesson revision gate is excluded from it.
    val remainingSeconds = (profile.dailyMinutes * 60 - secondsToday).coerceAtLeast(0)

    val dates = remember { DateScroll() }
    val prayerWeek = store.prayerWeek
    val todayPrayer = remember(prayerWeek, today) { prayerWeek?.dayFor(today) }

    // A prayer can only be ticked once it has begun. This is the one piece of
    // state on Home that time changes by itself, so it refreshes every half
    // minute rather than pretending the screen was opened at the right moment.
    // `mutableStateOf` with an equal Double does not recompose, so the ticker is
    // free between the boundaries that matter.
    val nowHour = remember { mutableStateOf(currentHourOfDay()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            nowHour.value = currentHourOfDay()
        }
    }

    // The Home list is rebuilt from the clock on every tick, so a prayer becomes
    // active, missed, or due without a background job.
    val dailyGoals = buildDailyGoals(
        goals = store.goals,
        times = todayPrayer?.times,
        nowHour = nowHour.value,
        donePrayers = Prayer.entries
            .filter { store.isPrayerDone(today, it.name) }
            .map { it.name }
            .toSet(),
        today = today,
    )

    val username = store.username

    // Whether the range editor is open. The starter plan is a starting point, so
    // it has to be reachable and changeable from the screen that shows it.
    var editingPlan by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Cream),
    ) {
        // --- the fixed header: the four figures only. The greeting below scrolls
        // with the day, so the streak, the clock and Ajr are always in view
        // without pinning a panel to the top of the screen. ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HomeStat(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.LocalFireDepartment,
                    value = "$streak",
                    tint = Gold,
                )
                HomeStat(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.Timer,
                    value = formatRemaining(remainingSeconds),
                    tint = Primary,
                )
                // Ajr sits in the row, not in a headline of its own. It is one
                // number, so it gets one slot — the same shape as the streak and
                // the clock beside it.
                HomeStat(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.AutoAwesome,
                    value = formatAjr(ajrPoints),
                    tint = Primary,
                )
                ProfileStat(
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("/account") },
                )
            }

        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 2.dp,
                bottom = LIST_BOTTOM_PADDING,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // --- the greeting scrolls with the day. Only the utility row is
            // fixed, so the first thing read on opening Home is the person the
            // app is talking to, not a panel. ---
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // MEMMU opens the day. Its mood is the streak, so the first
                    // thing on screen is an answer rather than an ornament.
                    MemmuMascot(
                        mood = memmuMoodForStreak(streak),
                        size = 74.dp,
                        contentDescription = memmuDescription(streak),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        Text(
                            text = "Salam $username",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Ink,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = memmuGreeting(streak),
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Text(
                            text = dates.hijri,
                            style = MaterialTheme.typography.labelMedium,
                            color = Gold,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Text(
                            text = dates.gregorian,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                }
            }

            // --- today's memorisation ---
            item {
                AppCard(container = PrimarySoft) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Today's memorisation",
                                style = MaterialTheme.typography.titleMedium,
                                color = Primary,
                            )
                            Text(
                                text = if (dailyDone) "Done" else "$dueCount due",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (dailyDone) CorrectGreen else Gold,
                            )
                        }
                        Text(
                            text = when {
                                currentSurah == null ->
                                    "Your plan is ready — choose a surah to begin."
                                surahComplete -> "${currentSurah.name} is complete — revise it."
                                else -> "${currentSurah.name} · Ayah " +
                                    currentSurah.realAyahOf(
                                        currentVerse ?: currentSurah.firstAyahIndex,
                                    )
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = Ink,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(
                            text = "$surahsDone of ${surahs.size} surahs · " +
                                "${store.dailyAyahEstimate()} ayat/day · " +
                                profile.style.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                        Button(
                            onClick = {
                                val id = currentSurah?.id
                                val route = when {
                                    id == null -> "/hifz"
                                    surahComplete -> "/revision/read/$id"
                                    else -> "/hifz/surah/$id"
                                }
                                onNavigate(route)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Primary,
                                contentColor = OnPrimary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .height(46.dp),
                        ) {
                            Icon(
                                if (surahComplete) {
                                    Icons.AutoMirrored.Filled.MenuBook
                                } else {
                                    Icons.Filled.PlayArrow
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    surahComplete -> "Revise this surah"
                                    dailyDone -> "Practise again"
                                    else -> "Continue memorising"
                                },
                            )
                        }
                    }
                }
            }

            // --- the three Hifz blocks, in one place ---
            item {
                HifzPlanCard(
                    blocks = blocks,
                    onAdjust = { editingPlan = true },
                    onOpen = { block ->
                        block.surahId?.let { id ->
                            onNavigate(
                                if (block.blockId == HifzBlockId.SABAQ) {
                                    "/hifz/surah/$id"
                                } else {
                                    "/fresh/$id"
                                },
                            )
                        }
                    },
                )
            }

            // --- daily goals: the open Salah first, then the Quran goals due
            // today, then the rest of the day's prayers. Ticked prayers are
            // removed, so the card is only what is still ahead. ---
            item {
                AppCard {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Daily Goals",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink,
                            )
                            TextButton(onClick = { onNavigate("/salah") }) {
                                Text("Times", color = Primary)
                            }
                        }

                        if (dailyGoals.isEmpty()) {
                            Text(
                                text = if (todayPrayer == null) {
                                    "Set your location once and today's five prayers appear here."
                                } else {
                                    "Today's prayers are logged. Add a Quran goal to keep the day moving."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoft,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            TextButton(onClick = { onNavigate("/quran") }) {
                                Text("Add a Quran goal", color = Primary)
                            }
                        } else {
                            dailyGoals.forEach { item ->
                                when (item) {
                                    is DailyGoalItem.Salah -> DailyGoalSalahRow(
                                        item = item,
                                        onTick = {
                                            store.completePrayer(today, item.prayer.name)
                                        },
                                    )

                                    is DailyGoalItem.Goal -> DailyGoalQuranRow(
                                        item = item,
                                        onClick = { onNavigate("/quran/goal/${item.goal.id}") },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // --- older memorisation, only when there is something fading.
            // A brand-new learner has no history, so the card would be a
            // promise about work that does not exist yet. ---
            if (older != null && plan.sessions.isNotEmpty()) {
                item {
                    AppCard {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = Gold,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Keep it fresh",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Ink,
                                )
                            }
                            Text(
                                text = older.rangeLabel.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Primary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Text(
                                text = "Text covered. Say it from memory, then check.",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSoft,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            TextButton(
                                onClick = {
                                    val id = older.surahId ?: return@TextButton
                                    onNavigate("/fresh/$id")
                                },
                            ) {
                                Text("Start a pass", color = Primary)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }

        if (editingPlan) {
            HifzPlanDialog(
                plan = plan,
                surahs = surahs,
                onDismiss = { editingPlan = false },
                onSave = { block, surahId, fromVerse, toVerse ->
                    store.setPlanRange(block, surahId, fromVerse, toVerse)
                },
            )
        }
    }
}

/** One figure in the four-up row: the icon and its value share a line. */
@Composable
private fun HomeStat(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    value: String,
    tint: Color,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = Ink,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** The fourth slot: a person mark that opens Profile. */
@Composable
private fun ProfileStat(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(PrimarySoft)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = "Profile",
                tint = Primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * One Salah in the Daily Goals list.
 *
 * The tick is the whole interaction: tapping it logs the prayer and credits the
 * five Ajr, and the row disappears. A prayer whose window has not opened cannot
 * be ticked, because a tick is a record of something that happened; a missed
 * one still can, until midnight, which is why it stays visible as **Missed**
 * instead of being swept away.
 */
@Composable
private fun DailyGoalSalahRow(
    item: DailyGoalItem.Salah,
    onTick: () -> Unit,
) {
    val active = item.state == SalahState.ACTIVE
    val canTick = item.state != SalahState.UPCOMING
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) PrimarySoft else Color.Transparent)
            .clickable(enabled = canTick, onClick = onTick)
            .padding(horizontal = if (active) 10.dp else 0.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (canTick) Cream else InkFaint.copy(alpha = 0.08f))
                .border(
                    width = 1.5.dp,
                    color = when {
                        active -> Primary
                        canTick -> Gold
                        else -> InkFaint.copy(alpha = 0.4f)
                    },
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {}
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp),
        ) {
            Text(
                text = item.prayer.label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (active) Primary else Ink,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                text = when (item.state) {
                    SalahState.ACTIVE -> "Now · until ${formatClock(item.end)}"
                    SalahState.MISSED -> "Missed · tap to log it"
                    SalahState.UPCOMING -> "Starts ${formatClock(item.start)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = when (item.state) {
                    SalahState.ACTIVE -> Primary
                    SalahState.MISSED -> Gold
                    SalahState.UPCOMING -> InkFaint
                },
            )
        }
        Text(
            text = "+5 Ajr",
            style = MaterialTheme.typography.labelSmall,
            color = if (canTick) Gold else InkFaint.copy(alpha = 0.6f),
        )
    }
}

/**
 * One Quran goal in the Daily Goals list.
 *
 * The bar is the goal's own progress, not today's share: a goal completes when
 * its whole range is covered, and a percentage that reset at midnight would
 * hide how close that is.
 */
@Composable
private fun DailyGoalQuranRow(
    item: DailyGoalItem.Goal,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                tint = Gold,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "${item.goal.type.label} · ${item.goal.range.label()}",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp),
            )
            Text(
                text = "${item.progress.covered} of ${item.progress.total}",
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
            )
        }
        ProgressBar(
            progress = item.progress.fraction,
            modifier = Modifier.padding(top = 8.dp),
            progressColor = Gold,
        )
    }
}

/** Local wall clock as decimal hours; DST comes for free from Calendar. */
private fun currentHourOfDay(): Double {
    val now = Calendar.getInstance()
    return now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0
}

/** MEMMU's one line under the greeting, chosen by the streak. */
private fun memmuGreeting(streak: Int): String = when {
    streak <= 0 -> "A new chain starts with one ayah."
    streak == 1 -> "Day one. Keep the chain going."
    streak < 7 -> "$streak days in a row. MashaAllah."
    else -> "$streak days in a row — that has become a habit."
}

/** What a screen reader says for the mascot, since the drawing says it visually. */
private fun memmuDescription(streak: Int): String = when {
    streak <= 0 -> "MEMMU, encouraging you to begin"
    streak < 3 -> "MEMMU, happy"
    streak < 7 -> "MEMMU, thinking"
    else -> "MEMMU, celebrating your streak"
}

/**
 * Ajr in a quarter-row slot.
 *
 * 62,360 is the ceiling (every ayah once, ten each), which does not fit next to
 * a timer. From ten thousand up it is shortened rather than shrunk: a number
 * that has to be squinted at is worse than one that is approximate.
 */
private fun formatAjr(points: Int): String =
    if (points < 10_000) points.toString() else "%.1fk".format(Locale.US, points / 1000f)

/**
 * The daily sitting still ahead: "12m", "45s", "1h 4m".
 *
 * This is deliberately a countdown. A figure that says how much has already
 * been spent answers a question nobody asked; the learner wants to know what
 * is left of the time they committed to.
 */
private fun formatRemaining(seconds: Int): String {
    if (seconds <= 0) return "0m"
    if (seconds < 60) return "${seconds}s"
    val minutes = seconds / 60
    if (minutes < 60) return "${minutes}m"
    val hours = minutes / 60
    return "${hours}h ${minutes % 60}m"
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
