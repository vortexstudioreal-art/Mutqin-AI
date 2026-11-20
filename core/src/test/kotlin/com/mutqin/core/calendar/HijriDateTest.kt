package com.mutqin.core.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Hijri date is computed, not fetched, so it has to be checked here.
 *
 * No network conversion is available to compare against in a unit test and the
 * tabular calendar is deliberately *not* the observed one, so these tests pin the
 * arithmetic (a known Julian Day, sane ranges) and then prove the calendar is
 * internally consistent: every consecutive Gregorian day must produce the next
 * Hijri day, with month lengths of 29 or 30 and a twelfth-month rollover.
 */
class HijriDateTest {

    @Test
    fun `julian day numbers match the standard epoch`() {
        // J2000.0: 1 January 2000 is JDN 2451545. If this is wrong every
        // conversion below is wrong by the same amount, in a way that still looks
        // plausible.
        assertEquals(2451545, julianDayNumber(2000, 1, 1))
        assertEquals(2440588, julianDayNumber(1970, 1, 1))
        assertEquals(2451546, julianDayNumber(2000, 1, 2))
    }

    @Test
    fun `fields are always inside their ranges`() {
        var date = java.time.LocalDate.of(2020, 1, 1)
        repeat(1200) {
            val hijri = hijriFromGregorian(date.year, date.monthValue, date.dayOfMonth)
            assertTrue("month ${hijri.month} on $date", hijri.month in 1..12)
            assertTrue("day ${hijri.day} on $date", hijri.day in 1..30)
            assertTrue("year ${hijri.year} on $date", hijri.year in 1440..1455)
            date = date.plusDays(1)
        }
    }

    @Test
    fun `each Gregorian day advances the Hijri day by exactly one`() {
        var date = java.time.LocalDate.of(2024, 1, 1)
        var previous = hijriFromGregorian(date.year, date.monthValue, date.dayOfMonth)

        repeat(800) {
            date = date.plusDays(1)
            val current = hijriFromGregorian(date.year, date.monthValue, date.dayOfMonth)

            val stayedInMonth =
                current.year == previous.year &&
                    current.month == previous.month &&
                    current.day == previous.day + 1

            val nextMonth =
                current.year == previous.year &&
                    current.month == previous.month + 1 &&
                    current.day == 1 &&
                    previous.day in 29..30

            val nextYear =
                current.year == previous.year + 1 &&
                    current.month == 1 &&
                    current.day == 1 &&
                    previous.month == 12 &&
                    previous.day in 29..30

            assertTrue(
                "$previous followed by $current is not one day apart",
                stayedInMonth || nextMonth || nextYear,
            )
            previous = current
        }
    }

    @Test
    fun `ten Gregorian years are about ten and a bit Hijri years`() {
        // 3653 Gregorian days over 354.37 days per lunar year is ~10.3, so the
        // Hijri year must advance by ten or eleven. Faster or slower means the
        // mean year length constant in the algorithm has drifted.
        val from = hijriFromGregorian(2020, 1, 1)
        val to = hijriFromGregorian(2030, 1, 1)
        val advance = to.year - from.year
        assertTrue("advanced $advance Hijri years", advance in 10..11)
    }

    @Test
    fun `format reads like a date`() {
        assertEquals("22 Jumada al-Awwal 1448", HijriDate(1448, 5, 22).format())
        assertEquals("1 Ramadan 1447", HijriDate(1447, 9, 1).format())
        // Defensive: a corrupt month must not throw while drawing the header.
        assertEquals("Dhu al-Hijjah", HijriDate(1448, 99, 1).monthName)
    }
}
