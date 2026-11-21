package com.mutqin.ui.screens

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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.mutqin.BuildConfig
import com.mutqin.core.hifz.currentStreak
import com.mutqin.core.hifz.localDateKey
import com.mutqin.core.hifz.memorisedAyahsBySurah
import com.mutqin.core.hifz.totalAyahsMemorised
import com.mutqin.core.learn.DAILY_MINUTE_PRESETS
import com.mutqin.core.learn.LearningStyle
import com.mutqin.core.learn.StudyGuide
import com.mutqin.core.learn.formatDailyMinutes
import com.mutqin.core.quran.MushafLayout
import com.mutqin.core.quran.MushafViewMode
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.settings.ThemeMode
import com.mutqin.data.StoreHolder
import com.mutqin.diagnostics.CrashLog
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.components.ProgressBar
import com.mutqin.ui.components.SegmentedToggle
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.CorrectGreenBg
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import com.mutqin.ui.theme.QuranTextStyle
import com.mutqin.ui.theme.WeakAmber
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
 * Device-wide settings.
 *
 * Appearance used to sit inside Quran Settings, which made a theme switch look
 * like a mushaf option. It is not: the theme colours every screen, and a learner
 * who wants the app dark should not have to open the Quran section to find it.
 * Everything here is about the app itself; anything that changes how the Quran
 * is read or learned stays in [QuranSettingsScreen].
 */
@Composable
fun AppSettingsScreen(
    onBack: () -> Unit,
    onSpeechEngine: () -> Unit,
    onParentalControls: () -> Unit,
    onAbout: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }

    SubPage(title = "Settings", subtitle = "This Device", onBack = onBack) {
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
                AppCard {
                    Column {
                        MoreRow(
                            icon = Icons.Filled.Mic,
                            title = "Speech Engine",
                            subtitle = "Offline model status and a microphone test",
                            onClick = onSpeechEngine,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        MoreRow(
                            icon = Icons.Filled.Lock,
                            title = "Parental controls",
                            subtitle = "A guardian PIN, locked areas and a daily Quran limit",
                            onClick = onParentalControls,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        MoreRow(
                            icon = Icons.Filled.Info,
                            title = "About MUTQIN AI",
                            subtitle = "Version, sources, and what works offline",
                            onClick = onAbout,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Everything that changes how the Quran is shown or learned.
 *
 * Appearance lives in the device Settings screen now; this page is only about
 * the mushaf and the memorisation plan.
 */
@Composable
fun QuranSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val profile = store.profile

    SubPage(title = "Quran Settings", subtitle = "Reading & Learning", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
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
                                text = "Per-ayah recordings, downloaded once, then offline.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoft,
                            )
                        }
                    }
                    Text(
                        text = "Only Mishary is bundled in V1. The recitation is stored on the " +
                            "phone, one file per ayah, so it plays with no connection.",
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
                    Text(
                        text = "This is the app's layout choice, not the printed edition. " +
                            "Whose page breaks the Mushaf follows is the next setting.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            item {
                SettingsCard(
                    title = "Printed layout",
                    detail = "Whose page breaks the pager follows.",
                ) {
                    SegmentedToggle(
                        options = MushafLayout.entries.map { it.label },
                        selectedIndex = MushafLayout.entries.indexOf(store.mushafLayout),
                        onSelect = { store.changeMushafLayout(MushafLayout.entries[it]) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = store.mushafLayout.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        text = "This is the edition: it changes where pages break, not " +
                            "whether you see a printed page or a list.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (store.mushafLayout == MushafLayout.INDO_PAK) {
                        // Said plainly rather than quietly faking it: the page
                        // numbers on this setting are Madani until the 13-line
                        // table is sourced. A learner who memorised from the
                        // Indo-Pak print would notice a wrong page within seconds,
                        // so the app says which map it is actually using.
                        Text(
                            text = "Page numbers and breaks currently follow the Madani " +
                                "print. The Indo-Pak 13-line table is not bundled yet, so " +
                                "this setting does not change where pages break.",
                            style = MaterialTheme.typography.labelSmall,
                            color = WeakAmber,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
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
                val previous = Duas.entries.getOrNull(index - 1)
                // Grouped by when a learner reaches for it, not alphabetically:
                // these are picked by the moment, not looked up.
                if (previous?.topic != dua.topic) {
                    Text(
                        text = dua.topic.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Gold,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = if (index == 0) 0.dp else 10.dp),
                    )
                }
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
    val topic: String,
    val title: String,
    val arabic: String,
    val translation: String,
    val source: String,
) {
    KNOWLEDGE(
        topic = "Study & memory",
        title = "Before you begin",
        arabic = "رَبِّ زِدْنِي عِلْمًا",
        translation = "My Lord, increase me in knowledge.",
        source = "Qur'an 20:114",
    ),
    EASE(
        topic = "When it is hard",
        title = "When it feels hard",
        arabic = "اللَّهُمَّ لَا سَهْلَ إِلَّا مَا جَعَلْتَهُ سَهْلًا",
        translation = "O Allah, nothing is easy except what You make easy.",
        source = "Ibn Hibban",
    ),
    ANXIETY(
        topic = "The heart",
        title = "When the words will not stay",
        arabic = "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْهَمِّ وَالْحَزَنِ",
        translation = "O Allah, I seek refuge in You from worry and grief.",
        source = "Sahih al-Bukhari",
    ),
    STEADFAST(
        topic = "The heart",
        title = "For steadfastness",
        arabic = "يَا مُقَلِّبَ الْقُلُوبِ ثَبِّتْ قَلْبِي عَلَى دِينِكَ",
        translation = "O Turner of hearts, make my heart firm upon Your religion.",
        source = "Sunan at-Tirmidhi",
    ),
    FORGETTING(
        topic = "Study & memory",
        title = "Against forgetting",
        arabic = "اللَّهُمَّ ارْزُقْنِي حِفْظَ كِتَابِكَ",
        translation = "O Allah, grant me the memorisation of Your Book.",
        source = "Reported in the sunan",
    ),
    GRATITUDE(
        topic = "Gratitude",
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
    SubPage(title = "About MUTQIN AI", subtitle = "Version & Sources", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AppCard {
                    Column {
                        Text(
                            text = "MUTQIN AI",
                            style = MaterialTheme.typography.displaySmall,
                            color = Primary,
                        )
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} " +
                                "(build ${BuildConfig.VERSION_CODE})",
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

            // Diagnostics live here because there is no crash service: if the
            // app dies on a phone the developer is not holding, this row is the
            // only way the trace leaves the device.
            item {
                val context = LocalContext.current
                var hasReport by remember { mutableStateOf(CrashLog.latest(context) != null) }
                AppCard {
                    Column {
                        Text(
                            text = "If something goes wrong",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink,
                        )
                        Text(
                            text = if (hasReport) {
                                CrashLog.summary(context) + ". The last reports are stored on " +
                                    "this phone and never uploaded by themselves."
                            } else {
                                "No crash reports stored. If the app ever closes on its own, " +
                                    "the reason is written here, ready to share."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        if (hasReport) {
                            Row(modifier = Modifier.padding(top = 4.dp)) {
                                TextButton(onClick = { CrashLog.share(context) }) {
                                    Text("Share report", color = Primary)
                                }
                                TextButton(
                                    onClick = {
                                        CrashLog.clear(context)
                                        hasReport = false
                                    },
                                ) {
                                    Text("Clear", color = InkFaint)
                                }
                            }
                        }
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
    var nameDraft by remember { mutableStateOf(store.username) }

    SubPage(title = "Profile", subtitle = "Streak & Progress", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                AppCard {
                    Column {
                        Text(
                            text = "Your name",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink,
                        )
                        Text(
                            text = "Home greets you by this name. It stays on this device.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        OutlinedTextField(
                            value = nameDraft,
                            onValueChange = { nameDraft = it.take(24) },
                            singleLine = true,
                            label = { Text("Name") },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                        )
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { store.changeUsername(nameDraft) },
                                enabled = nameDraft.isNotBlank() && nameDraft.trim() != store.username,
                            ) {
                                Text("Save name", color = Primary)
                            }
                            if (nameDraft.trim() == store.username) {
                                Text(
                                    text = "Saved",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkFaint,
                                )
                            }
                        }

                        Text(
                            text = "Guide",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Text(
                            text = "Who speaks the correction after you recite.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                        )
                        Row(
                            modifier = Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StudyGuide.entries.forEach { option ->
                                AppChip(
                                    label = option.label,
                                    selected = store.profile.guide == option,
                                    onClick = { store.changeGuide(option) },
                                )
                            }
                        }
                        Text(
                            text = "This build uses the phone's installed English voice; " +
                                "recorded voice packs are a later download.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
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
