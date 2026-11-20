/**
 * Hijri date, computed rather than fetched.
 *
 * Lives in `core` for two reasons: date rules are domain rules (AGENTS.md), and
 * the alternative — `java.time.chrono.HijrahDate` — needs API 26 or core-library
 * desugaring, while this module ships to `minSdk 24`.
 *
 * ## Which calendar
 *
 * This is the **tabular** Islamic calendar (the "Kuwaiti algorithm"). It is
 * deterministic and needs no data, which is what offline-first requires, but it
 * is calculated from arithmetic rather than from the local moon sighting, so it
 * can differ from the date a community observes by a day either side. That is
 * why the UI labels it as approximate rather than presenting it as the authority.
 */
package com.mutqin.core.calendar

/** A date in the Islamic (Hijri) calendar. */
data class HijriDate(
    val year: Int,
    val month: Int,
    val day: Int,
) {
    /** 1-based month, so index into this with `month - 1`. */
    val monthName: String get() = MONTH_NAMES[(month - 1).coerceIn(0, 11)]

    /** e.g. "22 Jumada al-Awwal 1448". */
    fun format(): String = "$day $monthName $year"
}

val HIJRI_MONTH_NAMES: List<String> = listOf(
    "Muharram",
    "Safar",
    "Rabi al-Awwal",
    "Rabi al-Thani",
    "Jumada al-Awwal",
    "Jumada al-Thani",
    "Rajab",
    "Shaban",
    "Ramadan",
    "Shawwal",
    "Dhu al-Qadah",
    "Dhu al-Hijjah",
)

private val MONTH_NAMES = HIJRI_MONTH_NAMES

/**
 * Julian Day Number for a Gregorian date.
 *
 * Integer arithmetic throughout: a Julian Day is conventionally a `.5` value
 * because it starts at noon, but every use here only needs the day, and keeping
 * it integral removes a whole class of rounding bugs.
 */
fun julianDayNumber(year: Int, month: Int, day: Int): Int {
    val a = (14 - month) / 12
    val y = year + 4800 - a
    val m = month + 12 * a - 3
    return day + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
}

/**
 * Convert a Gregorian date to Hijri.
 *
 * @param month 1-based Gregorian month, as `Calendar.MONTH` + 1.
 */
fun hijriFromGregorian(year: Int, month: Int, day: Int): HijriDate {
    val jdn = julianDayNumber(year, month, day)

    // Epoch of the tabular calendar: 16 July 622 CE (civil, Friday epoch).
    val l0 = jdn - 1948440 + 10632
    val n = (l0 - 1) / 10631
    var l = l0 - 10631 * n + 354

    val j = ((10985 - l) / 5316) * ((50 * l) / 17719) +
        (l / 5670) * ((43 * l) / 15238)

    l = l - ((30 - j) / 15) * ((17719 * j) / 50) -
        (j / 16) * ((15238 * j) / 43) + 29

    val hijriMonth = (24 * l) / 709
    val hijriDay = l - (709 * hijriMonth) / 24
    val hijriYear = 30 * n + j - 30

    return HijriDate(hijriYear, hijriMonth, hijriDay)
}
