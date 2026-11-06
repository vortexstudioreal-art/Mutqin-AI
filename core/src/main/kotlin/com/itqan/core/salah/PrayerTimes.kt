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
package com.itqan.core.salah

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

private const val FAJR_ANGLE = 18.0
private const val ISHA_ANGLE = 18.0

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

    return PrayerTimes(
        fajr = angleTime(FAJR_ANGLE, beforeNoon = true),
        sunrise = angleTime(0.833, beforeNoon = true),
        dhuhr = midDay(jd, longitude, timezone),
        asr = asr(),
        maghrib = angleTime(0.833, beforeNoon = false),
        isha = angleTime(ISHA_ANGLE, beforeNoon = false),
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
