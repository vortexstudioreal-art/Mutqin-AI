package com.mutqin.ui.screens

import android.Manifest
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mutqin.core.salah.DEFAULT_PRAYER_PLACE
import com.mutqin.core.salah.PRAYER_CITIES
import com.mutqin.core.salah.Prayer
import com.mutqin.core.salah.PrayerDay
import com.mutqin.core.salah.PrayerPlace
import com.mutqin.core.salah.PrayerWeek
import com.mutqin.core.salah.buildPrayerWeek
import com.mutqin.core.salah.formatClock
import com.mutqin.core.salah.qiblaBearing
import com.mutqin.data.StoreHolder
import com.mutqin.salah.SalahLocation
import com.mutqin.salah.SalahReminders
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * **Salah**: the qibla, the next prayer, and the week ahead.
 *
 * The times are computed for the learner's **actual** location, read from the
 * device once and cached as seven days ([PrayerWeek]). That cache is the whole
 * point of this screen's design: a Muslim checks the timetable several times a
 * day, often away from a signal, and the app must answer instantly and offline.
 * The cache is refreshed when it no longer contains today, or when the learner
 * has moved more than five kilometres.
 *
 * Location is asked for once. If it is refused, the screen does not nag: it
 * offers the bundled city list, computes exactly the same timetable for the
 * chosen place, and keeps a "Use my location" route back for later.
 *
 * Everything here is computed on the device. The web app called
 * `api.aladhan.com`; a timetable that vanishes in a tunnel is worse than one
 * that is a few minutes out, so the astronomy lives in `core` and needs no
 * network at all.
 */
@Composable
fun SalahScreen() {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    var clock by remember { mutableStateOf(ClockSnapshot()) }
    val scope = rememberCoroutineScope()

    var locating by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var showCities by remember { mutableStateOf(false) }
    var selectedKey by remember { mutableStateOf(clock.key) }
    // Set by "Use my location" when the permission is missing; a LaunchedEffect
    // below owns the launcher, which is declared after these local functions.
    var requestPermission by remember { mutableStateOf(false) }

    fun buildAndSave(place: PrayerPlace) {
        store.savePrayerWeek(
            buildPrayerWeek(
                place = place,
                year = clock.year,
                month = clock.month,
                day = clock.day,
                timezone = clock.timezoneHours,
                computedAtMillis = System.currentTimeMillis(),
            ),
        )
        selectedKey = clock.key
    }

    fun refreshFromDevice() {
        if (locating) return
        scope.launch {
            locating = true
            notice = null
            val place = SalahLocation.currentPlace(context)
            if (place == null) {
                notice = "No location fix. Choose a city below — the timetable is still " +
                    "computed on this device."
            } else {
                // A real fix always beats a hand-picked city.
                store.choosePrayerPlace(null)
                buildAndSave(place)
            }
            locating = false
        }
    }

    fun useMyLocation() {
        if (SalahLocation.hasPermission(context)) {
            refreshFromDevice()
        } else {
            store.markLocationAsked()
            notice = null
            requestPermission = true
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        store.markLocationAsked()
        if (granted.values.any { it }) {
            refreshFromDevice()
        } else {
            notice = "Location is off, so the times are for a city you choose."
            if (store.prayerWeek == null) showCities = true
        }
    }

    LaunchedEffect(requestPermission) {
        if (!requestPermission) return@LaunchedEffect
        requestPermission = false
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ),
        )
    }

    val chosen = store.prayerPlace
    val cached = store.prayerWeek

    // The clock on this page has to move. A timetable is fixed for the day, but
    // "current time" and "17 min left" are not: a screen that says 06:03 at
    // 06:40 is worse than one with no clock at all. One tick a minute is enough
    // for a minute display; the extra minute is because 20 s keeps a minute
    // boundary from being visibly late.
    var nowMinute by remember { mutableIntStateOf(clock.hourOfDay * 60 + clock.minute) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000)
            val current = Calendar.getInstance()
            nowMinute = current.get(Calendar.HOUR_OF_DAY) * 60 + current.get(Calendar.MINUTE)

            // Midnight rollover. An app left open overnight must not keep showing
            // yesterday's date, timetable or selected day. Replacing the snapshot
            // re-keys the day effects below, and a selection that was "today"
            // follows the new today instead of freezing on the old one.
            val key = "%04d-%02d-%02d".format(
                current.get(Calendar.YEAR),
                current.get(Calendar.MONTH) + 1,
                current.get(Calendar.DAY_OF_MONTH),
            )
            if (key != clock.key) {
                val previous = clock.key
                clock = ClockSnapshot()
                // A learner looking at "today" should follow the clock across
                // midnight; a day that has just become the past cannot be shown
                // any more, so both fall back to the new today.
                if (selectedKey <= previous) selectedKey = key
            }
        }
    }

    // One automatic decision per app open: keep a fresh cache, rebuild for a
    // chosen city, refresh from the device, or ask once.
    LaunchedEffect(clock.key) {
        when {
            cached != null && !cached.needsRefresh(clock.key, chosen) -> Unit
            chosen != null -> buildAndSave(chosen)
            SalahLocation.hasPermission(context) -> refreshFromDevice()
            !store.locationAsked -> {
                store.markLocationAsked()
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                    ),
                )
            }
            else -> showCities = true
        }
    }

    val fallbackPlace = chosen ?: DEFAULT_PRAYER_PLACE
    val placeholderWeek = remember(clock.key, fallbackPlace) {
        buildPrayerWeek(
            place = fallbackPlace,
            year = clock.year,
            month = clock.month,
            day = clock.day,
            timezone = clock.timezoneHours,
        )
    }
    val week = cached ?: placeholderWeek
    val day = week.dayFor(selectedKey) ?: week.days.first()
    val isToday = day.key == clock.key
    val nowHours = nowMinute / 60.0
    val next = if (isToday) day.times.next(nowHours) else null

    val bearing = remember(week.place.latitude, week.place.longitude) {
        qiblaBearing(week.place.latitude, week.place.longitude)
    }
    val azimuth = rememberCompassAzimuth()

    // --- reminders -------------------------------------------------------
    //
    // Asked once, on the first Salah open, for the same reason location is: the
    // prompt is the system's, the learner answers it, and re-asking after a
    // refusal is a silent no-op that makes the switch look broken.
    var showReminderHelp by remember { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        store.markNotificationsAsked()
        if (granted) {
            store.setRemindersEnabled(true)
            SalahReminders.ensureChannel(context)
        } else {
            notice = "Reminders need notification permission. You can grant it later in " +
                "Settings → Apps → Mutqin AI → Notifications."
        }
    }

    // A plain read, refreshed by recomposition whenever the switch or the
    // permission result changes state. Kept in a value because the card asks
    // three times and a permission check per read is a binder call per read.
    val notificationsAllowed = SalahReminders.canPost(context)

    fun toggleReminders(wantsOn: Boolean) {
        when {
            !wantsOn -> store.setRemindersEnabled(false)
            notificationsAllowed -> store.setRemindersEnabled(true)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> notice = "Notifications are blocked for Mutqin AI. Turn them on in " +
                "Settings → Apps → Mutqin AI → Notifications."
        }
    }

    LaunchedEffect(Unit) {
        if (!store.notificationsAsked && !SalahReminders.canPost(context)) {
            store.markNotificationsAsked()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Re-arm whenever a cached week is in hand. Alarms are dropped by a reboot,
    // an app update, or a clock change, so opening the screen is a cheap chance
    // to put them back rather than trusting one scheduling pass forever.
    LaunchedEffect(cached) {
        if (cached != null) SalahReminders.sync(context, cached)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Cream),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 12.dp,
                bottom = LIST_BOTTOM_PADDING,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SalahArcHero(
                    dateLabel = clock.longDate,
                    placeName = week.place.name,
                    times = day.times,
                    nowHour = nowHours,
                    isToday = isToday,
                    bearing = bearing,
                    azimuth = azimuth,
                    locating = locating,
                    onPlaceClick = { showCities = true },
                )
            }

            item {
                SalahWindowCard(
                    times = day.times,
                    nowHour = nowHours,
                    isToday = isToday,
                )
            }

            notice?.let { message ->
                item { SalahNoteCard(text = message, tone = Gold) }
            }

            // --- the week strip ---------------------------------------------
            item {
                AppCard {
                    Column {
                        Text(
                            text = if (isToday) clock.gregorian else dayLabel(day),
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                        )
                        Spacer(Modifier.size(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            week.days.forEach { each ->
                                DayChip(
                                    day = each,
                                    selected = each.key == day.key,
                                    isToday = each.key == clock.key,
                                    modifier = Modifier.weight(1f),
                                    onClick = { selectedKey = each.key },
                                )
                            }
                        }
                        Spacer(Modifier.size(12.dp))
                        PRAYER_ROWS.forEach { prayer ->
                            PrayerRow(
                                prayer = prayer,
                                time = formatClock(day.times.hours(prayer)),
                                isNext = prayer == next,
                            )
                        }
                    }
                }
            }

            // --- reminders ---------------------------------------------------
            //
            // The one notification this app exists to give. It belongs here,
            // beside the times it is about, rather than in a settings list: a
            // learner who has just checked the timetable is exactly the person
            // who wants to be told about the next one.
            item {
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Salah reminders",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Ink,
                                )
                                Text(
                                    text = if (notificationsAllowed) {
                                        "MEMMU nudges you 5 minutes before each prayer. " +
                                            "Scheduled on this device — no account, no data."
                                    } else {
                                        "Allow notifications and MEMMU will nudge you five " +
                                            "minutes before each prayer."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkSoft,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Switch(
                                checked = store.salahReminders && notificationsAllowed,
                                onCheckedChange = ::toggleReminders,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Primary,
                                    uncheckedThumbColor = InkFaint,
                                ),
                            )
                        }
                        // Exactness is a permission, not a promise. When it is
                        // refused the reminders still fire; saying so is more
                        // honest than a switch that looks like it guarantees
                        // five minutes and quietly delivers twenty.
                        if (!SalahReminders.canScheduleExact(context)) {
                            Text(
                                text = "Exact alarms are off for Mutqin AI, so a reminder may " +
                                    "arrive a few minutes late.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Gold,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            TextButton(onClick = { showReminderHelp = true }) {
                                Text("Allow exact alarms", color = Primary)
                            }
                        }
                    }
                }
            }

            // --- provenance and controls -------------------------------------
            item {
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Seven days, cached on this device",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink,
                        )
                        Text(
                            text = if (cached == null) {
                                "Times shown are for ${fallbackPlace.name}. Allow location and they " +
                                    "switch to where you are."
                            } else {
                                "Computed for ${week.place.name} ${updatedLabel(week)} and kept for " +
                                    "the next ${week.daysRemaining(clock.key) + 1} day(s)."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { showCities = true }) {
                                Icon(
                                    Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = Primary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Change city", color = Primary)
                            }
                            TextButton(onClick = ::useMyLocation) {
                                Text("Use my location", color = Primary)
                            }
                        }
                        Text(
                            text = "Calculated for ${week.place.coordinates} (Fajr/Isha 18°, " +
                                "Asr shadow 1). A mosque following another convention may " +
                                "differ by a few minutes.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                        )
                    }
                }
            }
        }
    }

    if (showCities) {
        CityPickerDialog(
            selected = chosen,
            onDismiss = { showCities = false },
            onPick = { place ->
                showCities = false
                notice = null
                store.choosePrayerPlace(place)
                buildAndSave(place)
            },
            onUseLocation = {
                showCities = false
                useMyLocation()
            },
        )
    }

    if (showReminderHelp) {
        AlertDialog(
            onDismissRequest = { showReminderHelp = false },
            title = { Text("Allow exact alarms", color = Ink) },
            text = {
                Text(
                    text = "Android delays inexact alarms to save battery, which can turn a " +
                        "five-minute warning into a late one. Allowing exact alarms lets the " +
                        "reminder land when the timetable says it should.",
                    color = InkSoft,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showReminderHelp = false
                        // Some OEM builds ship without this settings screen; the
                        // reminder still works inexactly, so a missing activity
                        // must not crash the screen.
                        SalahReminders.exactAlarmSettingsIntent(context)?.let { intent ->
                            runCatching { context.startActivity(intent) }
                        }
                    },
                ) { Text("Open settings", color = Primary) }
            },
            dismissButton = {
                TextButton(onClick = { showReminderHelp = false }) {
                    Text("Not now", color = InkFaint)
                }
            },
        )
    }
}

private val PRAYER_ROWS = listOf(
    Prayer.FAJR,
    Prayer.DHUHR,
    Prayer.ASR,
    Prayer.MAGHRIB,
    Prayer.ISHA,
)

/** One day in the week strip: weekday letter, date, and a dot for today. */
@Composable
private fun DayChip(
    day: PrayerDay,
    selected: Boolean,
    isToday: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Primary else if (isToday) PrimarySoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = weekdayLetter(day.year, day.month, day.day),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else InkFaint,
        )
        Text(
            text = "%02d".format(day.day),
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else if (isToday) Primary else Ink,
        )
    }
}

/** A quiet inline remark: a location fallback or a cache note. */
@Composable
private fun SalahNoteCard(text: String, tone: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tone.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = tone,
        )
    }
}

/** Pick a city when there is no usable fix. Same timetable, different place. */
@Composable
private fun CityPickerDialog(
    selected: PrayerPlace?,
    onDismiss: () -> Unit,
    onPick: (PrayerPlace) -> Unit,
    onUseLocation: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a city", color = Ink) },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(PrimarySoft)
                            .clickable(onClick = onUseLocation)
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.MyLocation,
                            contentDescription = null,
                            tint = Primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Use my location",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Primary,
                            modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                }
                items(PRAYER_CITIES, key = { it.name }) { place ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (place.name == selected?.name) PrimarySoft else Color.Transparent,
                            )
                            .clickable { onPick(place) }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = place.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (place.name == selected?.name) Primary else Ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = place.coordinates,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = Primary) }
        },
    )
}

/**
 * One row of the timetable.
 *
 * The next prayer is filled rather than merely bold: it is the only row with a
 * time the learner is waiting for, and it has to be findable at a glance from arm's
 * length while the phone is on a table.
 */
@Composable
private fun PrayerRow(prayer: Prayer, time: String, isNext: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isNext) PrimarySoft else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = prayer.label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isNext) Primary else Ink,
                fontWeight = if (isNext) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (isNext) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Primary)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "NEXT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
        Text(
            text = time,
            style = MaterialTheme.typography.titleMedium,
            color = if (isNext) Primary else InkSoft,
        )
    }
}

// --- dates -------------------------------------------------------------------

private fun weekdayLetter(year: Int, month: Int, day: Int): String {
    val calendar = Calendar.getInstance().apply {
        set(year, month - 1, day)
    }
    return when (calendar.get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> "M"
        Calendar.TUESDAY -> "T"
        Calendar.WEDNESDAY -> "W"
        Calendar.THURSDAY -> "T"
        Calendar.FRIDAY -> "F"
        Calendar.SATURDAY -> "S"
        else -> "S"
    }
}

private fun dayLabel(day: PrayerDay): String =
    "%d %s %d".format(day.day, MONTHS[day.month - 1], day.year)

private fun updatedLabel(week: PrayerWeek): String {
    if (week.computedAtMillis <= 0L) return "when downloaded"
    val format = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
    return "on ${format.format(Date(week.computedAtMillis))}"
}

private val MONTHS = listOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

/**
 * Today and the local UTC offset, read once per composition.
 *
 * The offset is taken from [TimeZone] rather than assumed, because the timetable
 * has to be right during DST as well as outside it.
 */
private class ClockSnapshot {
    private val calendar = Calendar.getInstance()
    private val zone = TimeZone.getDefault()

    val year: Int = calendar.get(Calendar.YEAR)
    val month: Int = calendar.get(Calendar.MONTH) + 1
    val day: Int = calendar.get(Calendar.DAY_OF_MONTH)
    val hourOfDay: Int = calendar.get(Calendar.HOUR_OF_DAY)
    val minute: Int = calendar.get(Calendar.MINUTE)

    val key: String = "%04d-%02d-%02d".format(year, month, day)

    val timezoneHours: Double =
        zone.getOffset(System.currentTimeMillis()).toDouble() / 3_600_000.0

    val gregorian: String =
        "%d %s %d".format(day, MONTHS[month - 1], year)

    /** The mock's top line: "Thu, Nov 12, 2026". */
    val longDate: String =
        SimpleDateFormat("EEE, MMM d, yyyy", Locale.US).format(calendar.time)
}

/**
 * Device heading in degrees clockwise from magnetic north.
 *
 * Uses the rotation vector, which the platform already fuses from accelerometer,
 * gyroscope and magnetometer — doing that fusion by hand is how compasses end up
 * jittering. The matrix is remapped to portrait (`AXIS_X`, `AXIS_Z`) because
 * without it a phone held upright reports the direction it is *lying* in rather
 * than the direction it is *pointing*.
 *
 * A low-pass filter smooths sensor noise. It is deliberately gentle: a compass
 * that lags is worse than one that twitches, since the learner is turning towards
 * a marker that has to keep up.
 *
 * Returns 0 when the phone has no usable sensor; the pointer then simply points
 * at the true bearing with no phone heading applied.
 */
@Composable
private fun rememberCompassAzimuth(): Float {
    val context = LocalContext.current
    var azimuth by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (manager == null || sensor == null) return@DisposableEffect onDispose { }

        val matrix = FloatArray(9)
        val remapped = FloatArray(9)
        val orientation = FloatArray(3)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                SensorManager.remapCoordinateSystem(
                    matrix,
                    SensorManager.AXIS_X,
                    SensorManager.AXIS_Z,
                    remapped,
                )
                SensorManager.getOrientation(remapped, orientation)
                val raw = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()

                // Shortest-path smoothing, so 359° → 1° does not swing the card
                // all the way round.
                val delta = ((raw - azimuth + 540f) % 360f) - 180f
                azimuth = (azimuth + delta * 0.18f + 360f) % 360f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }

    return azimuth
}
