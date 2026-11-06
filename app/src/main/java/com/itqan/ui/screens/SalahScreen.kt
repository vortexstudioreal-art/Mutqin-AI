package com.itqan.ui.screens

import android.Manifest
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itqan.core.salah.DEFAULT_PRAYER_PLACE
import com.itqan.core.salah.PRAYER_CITIES
import com.itqan.core.salah.Prayer
import com.itqan.core.salah.PrayerDay
import com.itqan.core.salah.PrayerPlace
import com.itqan.core.salah.PrayerWeek
import com.itqan.core.salah.buildPrayerWeek
import com.itqan.core.salah.formatClock
import com.itqan.core.salah.qiblaBearing
import com.itqan.data.StoreHolder
import com.itqan.salah.SalahLocation
import com.itqan.ui.components.AppCard
import com.itqan.ui.components.SectionHeader
import com.itqan.ui.theme.Gold
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkFaint
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.PrimarySoft
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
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
    val clock = remember { ClockSnapshot() }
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
    val next = remember(day.key, isToday) {
        if (isToday) day.times.next(clock.hourOfDay + clock.minute / 60.0) else null
    }

    val bearing = remember(week.place.latitude, week.place.longitude) {
        qiblaBearing(week.place.latitude, week.place.longitude)
    }
    val azimuth = rememberCompassAzimuth()
    val turn = ((bearing.toFloat() - azimuth) % 360f + 360f) % 360f

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                title = "Salah",
                subtitle = week.place.name,
                accessory = {
                    IconButton(onClick = ::useMyLocation, enabled = !locating) {
                        if (locating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Primary,
                            )
                        } else {
                            Icon(
                                Icons.Filled.MyLocation,
                                contentDescription = "Find my location",
                                tint = Primary,
                            )
                        }
                    }
                },
            )
        }

        notice?.let { message ->
            item { SalahNoteCard(text = message, tone = Gold) }
        }

        item {
            QiblaCard(bearing = bearing, azimuth = azimuth, turn = turn)
        }

        // --- the week strip ---------------------------------------------------
        item {
            AppCard {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Prayer Times",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink,
                        )
                        Text(
                            text = if (isToday) clock.gregorian else dayLabel(day),
                            style = MaterialTheme.typography.labelSmall,
                            color = InkFaint,
                        )
                    }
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

        // --- provenance and controls -----------------------------------------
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
                        text = "Calculated for ${week.place.coordinates} (Fajr/Isha 18°, Asr shadow 1). " +
                            "A mosque following another convention may differ by a few minutes.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                    )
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
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a city", color = Ink) },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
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

/**
 * The compass: a rotating rose, the qibla pointer, and the heading in degrees.
 *
 * The rose turns, the pointer turns with it, and the centre stays put — the same
 * contract as a physical compass card. When the Kaaba marker is at the top of the
 * screen the phone is facing the qibla.
 *
 * A turn of 0° means aligned; the caption converts that into words because "000°"
 * is not a sentence.
 */
@Composable
private fun QiblaCard(bearing: Double, azimuth: Float, turn: Float) {
    AppCard {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Qibla",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
            )
            Text(
                text = "%.0f° from north".format(bearing),
                style = MaterialTheme.typography.labelSmall,
                color = Gold,
                modifier = Modifier.padding(top = 2.dp),
            )

            Box(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center,
            ) {
                CompassBezel(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                )

                // The rotating card: cardinal labels and ticks.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(34.dp)
                        .rotate(-azimuth),
                ) {
                    CompassTicks(modifier = Modifier.fillMaxSize())
                    Cardinal("N", Modifier.align(Alignment.TopCenter))
                    Cardinal("E", Modifier.align(Alignment.CenterEnd))
                    Cardinal("S", Modifier.align(Alignment.BottomCenter))
                    Cardinal("W", Modifier.align(Alignment.CenterStart))
                }

                // The qibla pointer, on its own rotation so it can be a different
                // angle from the rose.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(46.dp)
                        .rotate(bearing.toFloat() - azimuth),
                ) {
                    Column(
                        modifier = Modifier.align(Alignment.TopCenter),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        KaabaMark()
                        Box(
                            modifier = Modifier
                                .size(width = 2.dp, height = 34.dp)
                                .background(Gold, RoundedCornerShape(50)),
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "%.0f°".format(turn),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Primary,
                    )
                    Text(
                        text = when {
                            turn < 4f || turn > 356f -> "Facing the Qibla"
                            turn < 180f -> "Turn right ${turn.toInt()}°"
                            else -> "Turn left ${(360f - turn).toInt()}°"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Text(
                text = "Hold the phone flat. The reading is the magnetic compass, " +
                    "so nearby metal or a magnet can pull it off by a few degrees.",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun Cardinal(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (label == "N") Gold else InkSoft,
        fontWeight = FontWeight.Bold,
        modifier = modifier,
    )
}

/** Outer ring with a soft track, so the card has an edge to turn inside. */
@Composable
private fun CompassBezel(modifier: Modifier = Modifier) {
    val track = PrimarySoft
    val edge = Gold
    Canvas(modifier) {
        val radius = size.minDimension / 2f
        drawCircle(color = track, radius = radius, style = Stroke(width = 2f))
        drawCircle(color = edge, radius = radius - 4f, style = Stroke(width = 1f))
    }
}

/** 72 ticks, every fifth one longer and brass. */
@Composable
private fun CompassTicks(modifier: Modifier = Modifier) {
    val major = Gold
    val minor = InkFaint
    Canvas(modifier) {
        val radius = size.minDimension / 2f
        for (i in 0 until 72) {
            val isMajor = i % 18 == 0
            val isMedium = i % 6 == 0
            rotate(degrees = i * 5f) {
                drawLine(
                    color = if (isMajor) major else minor,
                    start = Offset(center.x, center.y - radius + 6f),
                    end = Offset(
                        center.x,
                        center.y - radius + if (isMajor) 18f else if (isMedium) 13f else 9f,
                    ),
                    strokeWidth = if (isMajor) 3f else 1.5f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * The Kaaba, drawn rather than imported.
 *
 * material-icons-extended has no Kaaba glyph, and a generic mosque icon would
 * point at "a mosque" instead of "the direction of the Kaaba", which are different
 * claims. Three rectangles read instantly at this size.
 */
@Composable
private fun KaabaMark() {
    // Palette colours are composition reads, so they are captured here and
    // handed to the DrawScope extension rather than read inside it.
    val gold = Gold
    Canvas(Modifier.size(26.dp)) {
        drawKaaba(band = gold)
    }
}

private fun DrawScope.drawKaaba(band: Color) {
    val w = size.width
    val h = size.height
    val body = Color(0xFF14161A)
    // Body.
    drawRoundRect(
        color = body,
        topLeft = Offset(w * 0.12f, h * 0.18f),
        size = androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.70f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.06f),
    )
    // The gold kiswah band.
    drawRect(
        color = band,
        topLeft = Offset(w * 0.12f, h * 0.36f),
        size = androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.08f),
    )
    // The door.
    drawRect(
        color = band.copy(alpha = 0.85f),
        topLeft = Offset(w * 0.44f, h * 0.55f),
        size = androidx.compose.ui.geometry.Size(w * 0.14f, h * 0.24f),
    )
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
