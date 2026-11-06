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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itqan.core.hifz.currentStreak
import com.itqan.core.hifz.localDateKey
import com.itqan.core.hifz.memorisedAyahsBySurah
import com.itqan.core.hifz.totalAyahsMemorised
import com.itqan.core.learn.DAILY_MINUTE_PRESETS
import com.itqan.core.learn.LearningStyle
import com.itqan.core.learn.formatDailyMinutes
import com.itqan.core.quran.MushafViewMode
import com.itqan.core.quran.bundledSurahs
import com.itqan.core.settings.ThemeMode
import com.itqan.data.StoreHolder
import com.itqan.ui.components.AppCard
import com.itqan.ui.components.AppChip
import com.itqan.ui.components.PageScaffold
import com.itqan.ui.components.ProgressBar
import com.itqan.ui.components.SegmentedToggle
import com.itqan.ui.theme.CorrectGreen
import com.itqan.ui.theme.CorrectGreenBg
import com.itqan.ui.theme.Gold
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkFaint
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.OnPrimary
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.PrimarySoft
import com.itqan.ui.theme.QuranTextStyle
import java.time.LocalDate

/** Shared chrome for a More sub-page: title, subtitle, and an explicit back arrow. */
@Composable
private fun SubPage(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    PageScaffold(
        title = title,
        subtitle = subtitle,
        headerAccessory = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Primary,
                )
            }
        },
    ) { content() }
}

/**
 * Everything that changes how the Quran is shown or learned.
 *
 * Appearance joined this page rather than keeping a settings tab of its own: the
 * light/dark switch is the same kind of decision as the mushaf style, and a learner
 * looking for "how do I read this" should find both in one place.
 */
@Composable
fun QuranSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val profile = store.profile

    SubPage(title = "Quran Settings", subtitle = "Appearance & Learning", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SettingsCard(
                    title = "Appearance",
                    detail = "Warm parchment by day, black-green by night.",
                ) {
                    SegmentedToggle(
                        options = ThemeMode.entries.map { it.label },
                        selectedIndex = ThemeMode.entries.indexOf(store.themeMode),
                        onSelect = { store.changeThemeMode(ThemeMode.entries[it]) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = ThemeMode.entries[store.themeMode.ordinal].detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            item {
                SettingsCard(
                    title = "Reciter",
                    detail = "Audio for Listen and the reading page.",
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = OnPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Mishary Rashid Alafasy",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink,
                            )
                            Text(
                                text = "Per-ayah recordings, streamed or cached per ayah.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoft,
                            )
                        }
                    }
                    Text(
                        text = "Only Mishary is bundled in V1. More reciters will be added " +
                            "once the audio cache is in place, so switching does not download " +
                            "a second full set.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            item {
                SettingsCard(
                    title = "Mushaf style",
                    detail = "How the ayat are laid out while reading.",
                ) {
                    SegmentedToggle(
                        options = MushafViewMode.entries.map { it.label },
                        selectedIndex = store.viewMode.ordinal,
                        onSelect = { store.changeViewMode(MushafViewMode.entries[it]) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = when (store.viewMode) {
                            MushafViewMode.LIST -> "One ayah per block, with its own play button."
                            MushafViewMode.MUSHAF -> "One continuous page, like a printed mushaf."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            item {
                SettingsCard(
                    title = "Learning style",
                    detail = "Which memorisation flow opens from Memorize.",
                ) {
                    LearningStyle.entries.forEach { style ->
                        ChoiceTile(
                            title = "${style.label}  (${style.shortLabel})",
                            detail = style.detail,
                            selected = profile.style == style,
                            onClick = { store.changeStyle(style) },
                        )
                    }
                }
            }

            item {
                SettingsCard(
                    title = "Daily time",
                    detail = "Drives today's target. The ayah estimate recalibrates as you finish lessons.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DAILY_MINUTE_PRESETS.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { minutes ->
                                    AppChip(
                                        label = formatDailyMinutes(minutes),
                                        selected = profile.dailyMinutes == minutes,
                                        onClick = {
                                            store.saveProfile(profile.copy(dailyMinutes = minutes))
                                        },
                                    )
                                }
                            }
                        }
                        Text(
                            text = "≈ ${store.dailyAyahEstimate()} ayat a day at your measured pace. " +
                                "Deep Focus works one ayah per sitting; Full Flow groups the estimate.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    detail: String,
    content: @Composable () -> Unit,
) {
    AppCard {
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSoft,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )
            content()
        }
    }
}

@Composable
private fun ChoiceTile(
    title: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) PrimarySoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) Primary else InkFaint.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = OnPrimary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) Primary else Ink,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(detail, style = MaterialTheme.typography.labelSmall, color = InkSoft)
        }
    }
}

/**
 * Duas for memorising.
 *
 * Small on purpose: these are the supplications a learner actually reaches for
 * around a sitting, not a devotional anthology. Arabic is Arabic — the translation
 * sits underneath rather than replacing it, because a transliteration is not the
 * dua.
 */
@Composable
fun DuasScreen(onBack: () -> Unit) {
    SubPage(title = "Duas", subtitle = "For Memorising & Ease", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(Duas.entries.size) { index ->
                val dua = Duas.entries[index]
                AppCard {
                    Column {
                        Text(
                            text = dua.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink,
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = dua.arabic,
                                style = QuranTextStyle,
                                color = Primary,
                                textAlign = TextAlign.Start,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                            )
                        }
                        Text(
                            text = dua.translation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        Text(
                            text = dua.source,
                            style = MaterialTheme.typography.labelSmall,
                            color = Gold,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private enum class Duas(
    val title: String,
    val arabic: String,
    val translation: String,
    val source: String,
) {
    KNOWLEDGE(
        title = "Before you begin",
        arabic = "رَبِّ زِدْنِي عِلْمًا",
        translation = "My Lord, increase me in knowledge.",
        source = "Qur'an 20:114",
    ),
    EASE(
        title = "When it feels hard",
        arabic = "اللَّهُمَّ لَا سَهْلَ إِلَّا مَا جَعَلْتَهُ سَهْلًا",
        translation = "O Allah, nothing is easy except what You make easy.",
        source = "Ibn Hibban",
    ),
    ANXIETY(
        title = "When the words will not stay",
        arabic = "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْهَمِّ وَالْحَزَنِ",
        translation = "O Allah, I seek refuge in You from worry and grief.",
        source = "Sahih al-Bukhari",
    ),
    STEADFAST(
        title = "For steadfastness",
        arabic = "يَا مُقَلِّبَ الْقُلُوبِ ثَبِّتْ قَلْبِي عَلَى دِينِكَ",
        translation = "O Turner of hearts, make my heart firm upon Your religion.",
        source = "Sunan at-Tirmidhi",
    ),
    FORGETTING(
        title = "Against forgetting",
        arabic = "اللَّهُمَّ ارْزُقْنِي حِفْظَ كِتَابِكَ",
        translation = "O Allah, grant me the memorisation of Your Book.",
        source = "Reported in the sunan",
    ),
    GRATITUDE(
        title = "After a good sitting",
        arabic = "الْحَمْدُ لِلَّهِ الَّذِي بِنِعْمَتِهِ تَتِمُّ الصَّالِحَاتُ",
        translation = "All praise is for Allah, by whose favour good deeds are completed.",
        source = "Sunan Ibn Majah",
    ),
}

/**
 * About the app.
 *
 * Says plainly which parts need a connection. A page that claims "fully offline"
 * while the recitation audio streams from everyayah.com is the kind of claim a
 * learner only discovers in an aeroplane.
 */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    SubPage(title = "About ITQAN AI", subtitle = "Version & Sources", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AppCard {
                    Column {
                        Text(
                            text = "ITQAN AI",
                            style = MaterialTheme.typography.displaySmall,
                            color = Primary,
                        )
                        Text(
                            text = "Version 1.0 (build 1)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Gold,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            text = "A Quran memorisation trainer built around three daily " +
                                "blocks: sabaq (new), sabqi (recent revision) and manzil " +
                                "(long-term revision). The Ustadh speaks his feedback aloud " +
                                "rather than printing it, so the learner listens instead of " +
                                "reading.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
            }

            item {
                AppCard {
                    Column {
                        Text("What works offline", style = MaterialTheme.typography.titleMedium, color = Ink)
                        listOf(
                            "The full Quran text — bundled, all 114 surahs.",
                            "Memorisation, grading rules and the daily plan.",
                            "Prayer times and qibla — computed on the phone.",
                            "The Hijri date (tabular calculation, approximate by a day).",
                        ).forEach { line -> Bullet(line) }
                    }
                }
            }

            item {
                AppCard {
                    Column {
                        Text("What needs a connection", style = MaterialTheme.typography.titleMedium, color = Ink)
                        listOf(
                            "Per-ayah recitation audio, from everyayah.com.",
                            "Nothing else. The offline speech model is a one-time download " +
                                "and then needs no network.",
                        ).forEach { line -> Bullet(line) }
                    }
                }
            }

            item {
                AppCard {
                    Column {
                        Text("Sources", style = MaterialTheme.typography.titleMedium, color = Ink)
                        listOf(
                            "Quran text: Tanzil Uthmani edition.",
                            "Recitation: Mishary Rashid Alafasy, via everyayah.com.",
                            "Type: Amiri and Amiri Quran (SIL Open Font License).",
                        ).forEach { line -> Bullet(line) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Row(modifier = Modifier.padding(top = 6.dp)) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(Gold),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSoft,
        )
    }
}

/**
 * Profile: the numbers that are not today's work.
 *
 * Streak and total coverage live here rather than only on Home because Home is a
 * dashboard for today; this is the page you open when you want to know how the
 * month is going. The seven-day strip is the same session log drawn twice, so it
 * can never contradict the streak.
 */
@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val surahs = remember { bundledSurahs }
    val plan = remember(store.planRevision) { store.planFor(surahs) }
    val today = remember { store.today() }

    val streak = remember(plan, today) { currentStreak(plan.sessions, today) }
    val total = remember(plan) { totalAyahsMemorised(plan.sessions) }
    val covered = remember(plan) { memorisedAyahsBySurah(plan.sessions) }
    val completed = remember(covered) {
        surahs.count { surah -> (covered[surah.id]?.size ?: 0) >= surah.ayahCount }
    }
    val activeDays = remember(plan, today) { plan.sessions.map { it.date }.toSet() }
    val last7 = remember(today) {
        val end = runCatching { LocalDate.parse(today) }.getOrNull() ?: LocalDate.now()
        (6 downTo 0).map { offset -> end.minusDays(offset.toLong()) }
    }

    SubPage(title = "Profile", subtitle = "Streak & Progress", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                AppCard(container = PrimarySoft) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.LocalFireDepartment,
                            contentDescription = null,
                            tint = Gold,
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "$streak",
                                style = MaterialTheme.typography.displaySmall,
                                color = Primary,
                            )
                            Text(
                                text = if (streak == 1) "day in a row" else "days in a row",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoft,
                            )
                        }
                    }
                }
            }

            item {
                AppCard {
                    Column {
                        Text("Last 7 days", style = MaterialTheme.typography.titleMedium, color = Ink)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            last7.forEach { date ->
                                val key = localDateKey(date)
                                val active = key in activeDays
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (active) CorrectGreenBg else PrimarySoft),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (active) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = CorrectGreen,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = date.dayOfWeek.name.take(1),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkFaint,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MiniStat(
                        modifier = Modifier.weight(1f),
                        value = "$total",
                        label = "AYAT MEMORISED",
                    )
                    MiniStat(
                        modifier = Modifier.weight(1f),
                        value = "$completed",
                        label = "SURAHS DONE",
                    )
                }
            }

            item {
                AppCard {
                    Column {
                        Text(
                            text = "Your plan",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink,
                        )
                        Text(
                            text = "${store.profile.goal.label} · " +
                                "${formatDailyMinutes(store.profile.dailyMinutes)} a day · " +
                                "${store.profile.style.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            text = "Change any of this in More → Quran Settings.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }

            if (covered.isNotEmpty()) {
                item {
                    Text(
                        text = "SURAH PROGRESS",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                }
                items(covered.keys.sorted()) { surahId ->
                    val surah = surahs.firstOrNull { it.id == surahId } ?: return@items
                    val memorised = covered[surahId]?.size ?: 0
                    val fraction = memorised.toFloat() / surah.ayahCount.coerceAtLeast(1)
                    AppCard {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(surah.name, style = MaterialTheme.typography.bodyMedium, color = Ink)
                                Text(
                                    text = "$memorised / ${surah.ayahCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSoft,
                                )
                            }
                            ProgressBar(
                                progress = fraction,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStat(modifier: Modifier, value: String, label: String) {
    AppCard(modifier = modifier) {
        Column {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = Primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = InkSoft,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
