/**
 * A week of prayer times, cached as a plain value.
 *
 * The timetable itself is astronomy ([computePrayerTimes]); this file is the
 * contract that keeps a computed week around. The brief asks for the next seven
 * days to be cached, and the reason is practical: the Salah screen is opened
 * several times a day, often with no signal, and recomputing seven days of
 * solar positions on every open is wasted work. It also gives the screen
 * something honest to show when the location cannot be refreshed — a timetable
 * that was right when it was made, labelled with the place and the day it was
 * made for.
 *
 * Everything here is UI- and platform-free. The only Android-specific part is
 * where the string is written, and that is the storage adapter's problem.
 */
package com.mutqin.core.salah

/** A place the timetable is computed for. */
data class PrayerPlace(
    val name: String,
    val latitude: Double,
    val longitude: Double,
) {
    /** "10.32°N 9.84°E", for when there is no name to show. */
    val coordinates: String
        get() {
            val ns = if (latitude >= 0) "N" else "S"
            val ew = if (longitude >= 0) "E" else "W"
            return "%.2f°%s %.2f°%s".format(Math.abs(latitude), ns, Math.abs(longitude), ew)
        }
}

/** One cached day: the date it is for, and the times themselves. */
data class PrayerDay(
    val year: Int,
    val month: Int,
    val day: Int,
    val times: PrayerTimes,
) {
    /** `2026-11-05`, the same shape the hifz log uses for a day. */
    val key: String get() = dateKey(year, month, day)
}

/**
 * Seven consecutive days starting at [startKey], for one place.
 *
 * [computedAtMillis] is deliberately not used for freshness. A phone whose clock
 * has jumped, or a week cached in a different timezone, would otherwise look
 * stale or fresh for the wrong reason; the question "does this cache contain
 * today?" is answered from the dates themselves.
 */
data class PrayerWeek(
    val place: PrayerPlace,
    val days: List<PrayerDay>,
    val computedAtMillis: Long = 0L,
) {
    init {
        require(days.isNotEmpty()) { "A prayer week needs at least one day." }
    }

    val startKey: String get() = days.first().key
    val endKey: String get() = days.last().key

    fun dayFor(key: String): PrayerDay? = days.firstOrNull { it.key == key }

    /** True when [todayKey] falls inside the cached window. */
    fun covers(todayKey: String): Boolean = days.any { it.key == todayKey }

    /** How many days until the cache runs out; 0 means today is the last day. */
    fun daysRemaining(todayKey: String): Int {
        val index = days.indexOfFirst { it.key == todayKey }
        return if (index < 0) 0 else days.lastIndex - index
    }

    /**
     * Whether a new week is warranted.
     *
     * Two reasons, and no others: the window no longer contains today, or the
     * learner has moved far enough that the old place's times are wrong. Five
     * kilometres is about the distance at which prayer times shift by a minute,
     * which is the finest resolution the screen shows.
     */
    fun needsRefresh(todayKey: String, place: PrayerPlace? = null): Boolean {
        if (!covers(todayKey)) return true
        if (place == null) return false
        return distanceKm(this.place, place) > REFRESH_DISTANCE_KM
    }

    // --- persistence ---------------------------------------------------------

    /**
     * Compact, line-per-day storage.
     *
     * Hand-rolled rather than a JSON dependency because the shape is fixed, the
     * data is a dozen doubles, and `core` has no serialisation library. `-` marks
     * a null time (a latitude where the sun never reaches the angle).
     */
    fun toStorage(): String = buildString {
        append(STORAGE_VERSION).append('|')
        append(place.name.replace('|', ' ')).append('|')
        append(place.latitude).append('|')
        append(place.longitude).append('|')
        append(computedAtMillis).append('\n')
        days.forEach { d ->
            append(d.year).append('|')
            append(d.month).append('|')
            append(d.day).append('|')
            append(d.times.fajr.orNull()).append('|')
            append(d.times.sunrise.orNull()).append('|')
            append(d.times.dhuhr.orNull()).append('|')
            append(d.times.asr.orNull()).append('|')
            append(d.times.maghrib.orNull()).append('|')
            append(d.times.isha.orNull()).append('\n')
        }
    }

    companion object {
        const val STORAGE_VERSION = "pw1"
        const val REFRESH_DISTANCE_KM = 5.0
        const val DEFAULT_DAYS = 7

        private fun Double?.orNull(): String = this?.toString() ?: "-"

        /** `null` for absent, unreadable, or foreign data — never throws. */
        fun fromStorage(raw: String?): PrayerWeek? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val lines = raw.trim().lines()
                val head = lines.first().split('|')
                if (head.size < 5 || head[0] != STORAGE_VERSION) return null
                val place = PrayerPlace(head[1], head[2].toDouble(), head[3].toDouble())
                val computedAt = head[4].toLongOrNull() ?: 0L
                val days = lines.drop(1).mapNotNull { line ->
                    val p = line.split('|')
                    if (p.size < 9) return@mapNotNull null
                    PrayerDay(
                        year = p[0].toInt(),
                        month = p[1].toInt(),
                        day = p[2].toInt(),
                        times = PrayerTimes(
                            fajr = p[3].toDoubleOrNull(),
                            sunrise = p[4].toDoubleOrNull(),
                            dhuhr = p[5].toDoubleOrNull(),
                            asr = p[6].toDoubleOrNull(),
                            maghrib = p[7].toDoubleOrNull(),
                            isha = p[8].toDoubleOrNull(),
                        ),
                    )
                }
                if (days.isEmpty()) return null
                PrayerWeek(place, days, computedAt)
            }.getOrNull()
        }
    }
}

/** `2026-11-05`. Zero-padded so the keys sort and compare as strings. */
fun dateKey(year: Int, month: Int, day: Int): String =
    "%04d-%02d-%02d".format(year, month, day)

/**
 * Compute [days] consecutive timetables from the given date.
 *
 * The caller supplies the timezone offset so DST is the platform's answer, not
 * this module's guess. Only the starting day's offset is used: a week that
 * crosses a DST boundary shifts by an hour in the middle, which the UI shows as
 * a slightly different clock time rather than a wrong one.
 */
fun buildPrayerWeek(
    place: PrayerPlace,
    year: Int,
    month: Int,
    day: Int,
    timezone: Double,
    days: Int = PrayerWeek.DEFAULT_DAYS,
    computedAtMillis: Long = 0L,
    method: PrayerMethod = PrayerMethod.MWL,
    offsetMinutes: Int = 0,
): PrayerWeek {
    require(days > 0) { "A prayer week needs at least one day." }
    val out = ArrayList<PrayerDay>(days)
    var y = year
    var m = month
    var d = day
    repeat(days) {
        out += PrayerDay(
            year = y,
            month = m,
            day = d,
            times = computePrayerTimes(
                year = y,
                month = m,
                day = d,
                latitude = place.latitude,
                longitude = place.longitude,
                timezone = timezone,
                method = method,
                offsetMinutes = offsetMinutes,
            ),
        )
        val next = nextDate(y, m, d)
        y = next.first
        m = next.second
        d = next.third
    }
    return PrayerWeek(place = place, days = out, computedAtMillis = computedAtMillis)
}

/** The following calendar day, without pulling in `java.time`. */
fun nextDate(year: Int, month: Int, day: Int): Triple<Int, Int, Int> {
    val length = daysInMonth(year, month)
    return when {
        day < length -> Triple(year, month, day + 1)
        month < 12 -> Triple(year, month + 1, 1)
        else -> Triple(year + 1, 1, 1)
    }
}

fun daysInMonth(year: Int, month: Int): Int = when (month) {
    1, 3, 5, 7, 8, 10, 12 -> 31
    4, 6, 9, 11 -> 30
    2 -> if (isLeapYear(year)) 29 else 28
    else -> 30
}

fun isLeapYear(year: Int): Boolean =
    year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

/** Great-circle distance, for deciding whether the cached place is still right. */
fun distanceKm(a: PrayerPlace, b: PrayerPlace): Double {
    val r = 6371.0
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLng = Math.toRadians(b.longitude - a.longitude)
    val lat1 = Math.toRadians(a.latitude)
    val lat2 = Math.toRadians(b.latitude)
    val h = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
        kotlin.math.cos(lat1) * kotlin.math.cos(lat2) *
        kotlin.math.sin(dLng / 2) * kotlin.math.sin(dLng / 2)
    return 2 * r * kotlin.math.asin(kotlin.math.sqrt(h).coerceIn(0.0, 1.0))
}
