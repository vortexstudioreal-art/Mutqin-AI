/**
 * Prayer times and qibla bearing, computed on the device.
 *
 * The web app called `api.aladhan.com` and the Android port was a shell waiting
 * for an HTTP layer. That is the wrong shape for this app: the brief says every
 * screen must work offline, and a prayer timetable that disappears in a tunnel is
 * worse than no timetable at all. The standard solar-position algorithm is a page
 * of trigonometry and needs no network, so it belongs here in `core` where it can
 * be reasoned about and tested.
 *
 * ## What this is and is not
 *
 * This is the **calculation** method, not the **observation** method. Angles are
 * the usual ones (Fajr 18°, Isha 18°, Asr at shadow factor 1, Maghrib at sunset),
 * which is a common convention but not the only one. A mosque that follows a
 * different convention — 15°, 17°, Umm al-Qura's 90-minute Isha — will differ by
 * a few minutes. The UI says so rather than pretending to be authoritative.
 */
package com.mutqin.core.salah

/** A prayer, in the order it occurs. */
enum class Prayer(val label: String) {
    FAJR("Fajr"),
    SUNRISE("Sunrise"),
    DHUHR("Dhuhr"),
    ASR("Asr"),
    MAGHRIB("Maghrib"),
    ISHA("Isha"),
}

/** Kaaba, for the qibla bearing. */
const val KAABA_LAT = 21.4225
const val KAABA_LNG = 39.8262

/**
 * A calculation convention.
 *
 * Fajr and Isha are not observable instants: they are defined by the sun's
 * depression below the horizon, and different bodies of scholarship chose
 * different angles. That is why two apps can be "right" and still disagree by
 * twenty minutes, and why the learner's mosque is the only authority that
 * matters to them. The angles are exposed rather than hard-coded so the
 * timetable can be brought into line without pretending the astronomy was wrong.
 *
 * @param ishaIntervalMinutes some conventions (Umm al-Qura) do not use an angle
 *   for Isha at all; they add a fixed interval after Maghrib.
 */
data class PrayerMethod(
    val id: String,
    val label: String,
    val fajrAngle: Double,
    val ishaAngle: Double,
    val ishaIntervalMinutes: Int? = null,
) {
    companion object {
        val MWL = PrayerMethod("mwl", "Muslim World League · 18°", 18.0, 18.0)
        val ISNA = PrayerMethod("isna", "ISNA · 15°", 15.0, 15.0)
        val EGYPT = PrayerMethod("egypt", "Egyptian · 19.5° / 17.5°", 19.5, 17.5)
        val KARACHI = PrayerMethod("karachi", "Karachi · 18°", 18.0, 18.0)
        val MAKKAH = PrayerMethod("makkah", "Umm al-Qura · 18.5° / 90 min", 18.5, 0.0, 90)

        val all: List<PrayerMethod> = listOf(MWL, ISNA, EGYPT, KARACHI, MAKKAH)

        /** The stored id, or [MWL] for an unknown or absent one. */
        fun byId(id: String?): PrayerMethod = all.firstOrNull { it.id == id } ?: MWL

        /** The angles this app shipped before the choice existed. */
        const val DEFAULT_ID: String = "mwl"
    }
}

/**
 * One day's timetable, as decimal hours in the device's local time.
 *
 * `null` means the sun never reaches that angle at this latitude on this date —
 * which happens above the polar circles, and is a real answer rather than an
 * error. Callers should render it as "—".
 */
data class PrayerTimes(
    val fajr: Double?,
    val sunrise: Double?,
    val dhuhr: Double?,
    val asr: Double?,
    val maghrib: Double?,
    val isha: Double?,
) {
    /** The prayer whose window is current, and the next one, for highlighting. */
    fun next(currentHour: Double): Prayer? =
        entriesOrdered().firstOrNull { it.second != null && it.second!! > currentHour }?.first
            ?: Prayer.FAJR

    fun nextTime(currentHour: Double): Double? =
        entriesOrdered().firstOrNull { it.second != null && it.second!! > currentHour }?.second
            ?: fajr

    private fun entriesOrdered(): List<Pair<Prayer, Double?>> = listOf(
        Prayer.FAJR to fajr,
        Prayer.SUNRISE to sunrise,
        Prayer.DHUHR to dhuhr,
        Prayer.ASR to asr,
        Prayer.MAGHRIB to maghrib,
        Prayer.ISHA to isha,
    )

    fun hours(prayer: Prayer): Double? = when (prayer) {
        Prayer.FAJR -> fajr
        Prayer.SUNRISE -> sunrise
        Prayer.DHUHR -> dhuhr
        Prayer.ASR -> asr
        Prayer.MAGHRIB -> maghrib
        Prayer.ISHA -> isha
    }
}

/** `null` for angles that are never reached. */
fun PrayerTimes.hoursOrNull(prayer: Prayer): Double? = hours(prayer)

/** The five obligatory prayers, in order. Sunrise is a marker, not a salah. */
val OBLIGATORY_PRAYERS: List<Prayer> = listOf(
    Prayer.FAJR,
    Prayer.DHUHR,
    Prayer.ASR,
    Prayer.MAGHRIB,
    Prayer.ISHA,
)

/**
 * Which prayer's time the clock is currently in.
 *
 * The rule is "the last prayer that has begun", not "the next one that has not".
 * That distinction is the whole point: at 06:00 the next prayer is Dhuhr, but the
 * learner is still inside Fajr's window, and a screen that tints itself for Dhuhr
 * at breakfast is lying about the hour.
 *
 * Before Fajr the answer is Isha, because the night that began with Isha has not
 * ended. That is why the Isha background and the sleeping mascot cover the small
 * hours — they are the same window, seen from the other side of midnight.
 */
fun PrayerTimes.currentWindow(currentHour: Double): Prayer =
    OBLIGATORY_PRAYERS.lastOrNull { prayer ->
        hours(prayer)?.let { it <= currentHour } == true
    } ?: Prayer.ISHA

/**
 * The window of the prayer that is current, as a clock range.
 *
 * A window ends when the next one begins, not at a fixed length: Fajr runs to
 * sunrise, Dhuhr to Asr, Asr to Maghrib, Maghrib to Isha, and Isha to the next
 * Fajr. The last one is why [end] can exceed 24: after midnight the clock is
 * still inside yesterday evening's Isha, and a 04:30 Fajr has to be written
 * 28.5 rather than 04:30 so that subtraction still means something.
 *
 * [start] is left in the same 0–24 space, so a timetable row and the window
 * label agree: Isha is "20:12" even when the clock is 02:00.
 */
data class PrayerWindow(
    val prayer: Prayer,
    val start: Double,
    val end: Double,
) {
    /**
     * Hours until this window closes, from a clock reading in local hours.
     *
     * Before Fajr the clock is numerically below [start] but chronologically
     * after it; the `+24` is that wraparound, made explicit rather than hidden
     * in a `% 24` that would return a large positive number for the wrong side
     * of midnight.
     */
    fun remainingHours(currentHour: Double): Double {
        val now = if (currentHour < start && currentHour < 12.0) currentHour + 24.0 else currentHour
        return (end - now).coerceIn(0.0, 24.0)
    }
}

/**
 * The current prayer and the range it may be prayed in.
 *
 * Returns null only when the timetable genuinely cannot answer — a polar day
 * with no Fajr or Isha crossing, or a malformed cache. Callers should render
 * that as unavailable rather than substitute a made-up window.
 */
fun PrayerTimes.prayerWindow(currentHour: Double): PrayerWindow? =
    windowFor(currentWindow(currentHour))

/**
 * The window for one named prayer, whether or not it is the current one.
 *
 * The Home Daily Goals list draws every remaining prayer and needs the same
 * start/end rule the Salah screen uses, so the rule lives here once rather than
 * being re-derived per row. Isha may end above 24; [formatClock] wraps it back
 * to a clock time for display.
 */
fun PrayerTimes.windowFor(prayer: Prayer): PrayerWindow? {
    val start = hours(prayer) ?: return null
    val end = when (prayer) {
        Prayer.FAJR -> sunrise
        Prayer.DHUHR -> asr
        Prayer.ASR -> maghrib
        Prayer.MAGHRIB -> isha
        // Isha ends at the next day's Fajr. If Fajr is numerically earlier
        // (the usual case), it belongs to tomorrow.
        Prayer.ISHA -> fajr?.let { if (it <= start) it + 24.0 else it }
        Prayer.SUNRISE -> null
    } ?: return null
    return PrayerWindow(prayer, start, end)
}

/**
 * Whether [prayer] can be prayed yet today.
 *
 * The prayer checklist is a record of what happened, so a tick is only offered
 * once the window has opened. At 00:30 nothing is tickable: yesterday's Isha
 * belongs to yesterday's list, and today's has not begun.
 *
 * A prayer the sun never reaches at this latitude (a polar summer) is never
 * tickable — the honest answer, not a guess.
 */
fun PrayerTimes.hasBegun(prayer: Prayer, currentHour: Double): Boolean {
    val start = hours(prayer) ?: return false
    return currentHour >= start
}

/**
 * The Isha window as a plain clock range, for the case where there is no
 * timetable yet (first run, location refused, nothing cached).
 *
 * 19:30–04:30 is the local default the app was asked for; once a timetable
 * exists, [currentWindow] supersedes it and the real Isha is used instead.
 */
const val FALLBACK_ISHA_START_HOUR: Double = 19.5
const val FALLBACK_ISHA_END_HOUR: Double = 4.5

fun isFallbackIshaWindow(currentHour: Double): Boolean =
    currentHour >= FALLBACK_ISHA_START_HOUR || currentHour < FALLBACK_ISHA_END_HOUR

/**
 * Compute the timetable for a Gregorian date.
 *
 * @param latitude degrees, north positive.
 * @param longitude degrees, east positive.
 * @param timezone hours offset from UTC for the local day (so DST is already
 *   applied by the caller).
 */
fun computePrayerTimes(
    year: Int,
    month: Int,
    day: Int,
    latitude: Double,
    longitude: Double,
    timezone: Double,
    method: PrayerMethod = PrayerMethod.MWL,
    /**
     * Minutes added to every time.
     *
     * A mosque routinely adds a few minutes after the calculated adhan — for
     * Dhuhr especially, so the sun has clearly passed the zenith — and a learner
     * comparing this screen with the masjid will read a raw calculation as
     * "early". This is that correction, explicit and visible, rather than a
     * silent fudge in the astronomy.
     */
    offsetMinutes: Int = 0,
): PrayerTimes {
    val jd = julianDay(year, month, day) - longitude / (15.0 * 24.0)

    fun angleTime(angle: Double, beforeNoon: Boolean): Double? {
        val noon = midDay(jd, longitude, timezone)
        val decl = sunDeclination(jd)
        val numerator = -sinDeg(angle) - sinDeg(decl) * sinDeg(latitude)
        val denominator = cosDeg(decl) * cosDeg(latitude)
        val ratio = numerator / denominator
        // The sun stays above (or below) this angle all day: no crossing exists.
        if (ratio < -1.0 || ratio > 1.0) return null
        val delta = arccosDeg(ratio) / 15.0
        return noon + if (beforeNoon) -delta else delta
    }

    fun asr(): Double? {
        val decl = sunDeclination(jd)
        // Shadow factor 1 (Shafi'i/Maliki/Hanbali). The angle is the sun's
        // elevation below the horizon at that shadow length, so it is negative.
        val angle = -arccotDeg(1.0 + kotlin.math.tan(Math.toRadians(Math.abs(latitude - decl))))
        return angleTime(angle, beforeNoon = false)
    }

    val maghrib = angleTime(0.833, beforeNoon = false)
    val isha = method.ishaIntervalMinutes?.let { minutes ->
        maghrib?.plus(minutes / 60.0)
    } ?: angleTime(method.ishaAngle, beforeNoon = false)

    val shift = offsetMinutes / 60.0
    fun later(hours: Double?): Double? = hours?.plus(shift)

    return PrayerTimes(
        fajr = later(angleTime(method.fajrAngle, beforeNoon = true)),
        sunrise = later(angleTime(0.833, beforeNoon = true)),
        dhuhr = later(midDay(jd, longitude, timezone)),
        asr = later(asr()),
        maghrib = later(maghrib),
        isha = later(isha),
    )
}

/**
 * Compass bearing from a point to the Kaaba, in degrees clockwise from north.
 *
 * Great-circle initial bearing, the same formula a navigation compass uses.
 */
fun qiblaBearing(latitude: Double, longitude: Double): Double {
    val phi1 = Math.toRadians(latitude)
    val phi2 = Math.toRadians(KAABA_LAT)
    val deltaLambda = Math.toRadians(KAABA_LNG - longitude)
    val y = Math.sin(deltaLambda) * Math.cos(phi2)
    val x = Math.cos(phi1) * Math.sin(phi2) -
        Math.sin(phi1) * Math.cos(phi2) * Math.cos(deltaLambda)
    val degrees = Math.toDegrees(Math.atan2(y, x))
    return (degrees + 360.0) % 360.0
}

// --- astronomy helpers -------------------------------------------------------

private fun julianDay(year: Int, month: Int, day: Int): Double {
    var y = year
    var m = month
    if (m <= 2) {
        y -= 1
        m += 12
    }
    val a = y / 100
    val b = 2 - a + a / 4
    return kotlin.math.floor(365.25 * (y + 4716)) +
        kotlin.math.floor(30.6001 * (m + 1)) +
        day + b - 1524.5
}

/** Solar declination in degrees. */
private fun sunDeclination(jd: Double): Double {
    val d = jd - 2451545.0
    val g = fixAngle(357.529 + 0.98560028 * d)
    val q = fixAngle(280.459 + 0.98564736 * d)
    val l = fixAngle(q + 1.915 * sinDeg(g) + 0.020 * sinDeg(2 * g))
    val e = 23.439 - 0.00000036 * d
    return asinDeg(sinDeg(e) * sinDeg(l))
}

/** Local solar noon, in local clock hours. */
private fun midDay(jd: Double, longitude: Double, timezone: Double): Double {
    val d = jd - 2451545.0
    val g = fixAngle(357.529 + 0.98560028 * d)
    val q = fixAngle(280.459 + 0.98564736 * d)
    val l = fixAngle(q + 1.915 * sinDeg(g) + 0.020 * sinDeg(2 * g))
    val e = 23.439 - 0.00000036 * d
    val ra = fixHour(Math.toDegrees(Math.atan2(cosDeg(e) * sinDeg(l), cosDeg(l))) / 15.0)
    val eqT = q / 15.0 - ra
    return fixHour(12.0 - eqT - longitude / 15.0) + timezone
}

private fun fixAngle(a: Double): Double = ((a % 360.0) + 360.0) % 360.0
private fun fixHour(a: Double): Double = ((a % 24.0) + 24.0) % 24.0
private fun sinDeg(d: Double) = Math.sin(Math.toRadians(d))
private fun cosDeg(d: Double) = Math.cos(Math.toRadians(d))
private fun asinDeg(x: Double) = Math.toDegrees(Math.asin(x.coerceIn(-1.0, 1.0)))
private fun arccosDeg(x: Double) = Math.toDegrees(Math.acos(x.coerceIn(-1.0, 1.0)))
private fun arccotDeg(x: Double) = Math.toDegrees(Math.atan(1.0 / x))

/** `13.5` -> `"13:30"`. */
fun formatClock(hours: Double?): String {
    if (hours == null) return "—"
    val total = ((hours % 24.0 + 24.0) % 24.0 * 60.0).toInt()
    val h = total / 60
    val m = total % 60
    return "%02d:%02d".format(h, m)
}
