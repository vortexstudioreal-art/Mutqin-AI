package com.mutqin.core.salah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The week cache is what makes Salah work offline and across app restarts, so
 * the parts that could silently go wrong are pinned here: the dates must run
 * consecutively across month and year ends, the cache must say honestly whether
 * it still covers today, and it must survive a round trip through storage
 * without losing a single time.
 */
class PrayerWeekTest {

    private val bauchi = PrayerPlace("Bauchi, Nigeria", 10.3158, 9.8442)

    @Test
    fun `a week has seven consecutive days`() {
        val week = buildPrayerWeek(bauchi, 2026, 11, 4, timezone = 1.0)
        assertEquals(7, week.days.size)
        assertEquals("2026-11-04", week.startKey)
        assertEquals("2026-11-10", week.endKey)
        assertEquals(week.days.map { it.key }.distinct().size, week.days.size)
    }

    @Test
    fun `the week rolls over a month boundary`() {
        val week = buildPrayerWeek(bauchi, 2026, 1, 29, timezone = 1.0, days = 4)
        assertEquals(
            listOf("2026-01-29", "2026-01-30", "2026-01-31", "2026-02-01"),
            week.days.map { it.key },
        )
    }

    @Test
    fun `the week rolls over a year boundary and leap day`() {
        val week = buildPrayerWeek(bauchi, 2027, 12, 30, timezone = 1.0, days = 4)
        assertEquals(
            listOf("2027-12-30", "2027-12-31", "2028-01-01", "2028-01-02"),
            week.days.map { it.key },
        )
        assertEquals(29, daysInMonth(2028, 2))
        assertEquals(28, daysInMonth(2027, 2))
        // 1900 is not a leap year; 2000 is.
        assertFalse(isLeapYear(1900))
        assertTrue(isLeapYear(2000))
    }

    @Test
    fun `every cached day has usable times`() {
        val week = buildPrayerWeek(bauchi, 2026, 11, 4, timezone = 1.0)
        week.days.forEach { day ->
            assertNotNull("fajr on ${day.key}", day.times.fajr)
            assertNotNull("isha on ${day.key}", day.times.isha)
        }
    }

    @Test
    fun `the cache covers today and knows when it runs out`() {
        val week = buildPrayerWeek(bauchi, 2026, 11, 4, timezone = 1.0)
        assertTrue(week.covers("2026-11-04"))
        assertTrue(week.covers("2026-11-10"))
        assertFalse(week.covers("2026-11-11"))
        assertEquals(6, week.daysRemaining("2026-11-04"))
        assertEquals(0, week.daysRemaining("2026-11-10"))
        assertEquals(0, week.daysRemaining("2026-11-11"))
    }

    @Test
    fun `refresh is due when the window ends or the learner has moved`() {
        val week = buildPrayerWeek(bauchi, 2026, 11, 4, timezone = 1.0)

        assertFalse(week.needsRefresh("2026-11-06"))
        assertTrue("window expired", week.needsRefresh("2026-11-12"))

        // Same city under a different name is not a move.
        assertFalse(week.needsRefresh("2026-11-06", bauchi.copy(name = "Home")))

        // Kano is roughly 300 km away, so the old place's times are wrong.
        val kano = PrayerPlace("Kano, Nigeria", 12.0022, 8.5920)
        assertTrue("moved", week.needsRefresh("2026-11-06", kano))
    }

    @Test
    fun `distance is in kilometres and symmetric`() {
        val kano = PrayerPlace("Kano, Nigeria", 12.0022, 8.5920)
        val there = distanceKm(bauchi, kano)
        val back = distanceKm(kano, bauchi)
        assertTrue("distance was $there", there in 200.0..300.0)
        assertEquals(there, back, 0.0001)
        assertEquals(0.0, distanceKm(bauchi, bauchi), 0.0001)
    }

    @Test
    fun `storage round trip keeps every time and the place`() {
        val week = buildPrayerWeek(bauchi, 2026, 11, 4, timezone = 1.0, computedAtMillis = 42L)
        val restored = PrayerWeek.fromStorage(week.toStorage())

        assertNotNull(restored)
        assertEquals(bauchi, restored!!.place)
        assertEquals(42L, restored.computedAtMillis)
        assertEquals(week.days.size, restored.days.size)
        week.days.zip(restored.days).forEach { (a, b) ->
            assertEquals(a.key, b.key)
            assertEquals(a.times.fajr, b.times.fajr)
            assertEquals(a.times.dhuhr, b.times.dhuhr)
            assertEquals(a.times.isha, b.times.isha)
        }
    }

    @Test
    fun `storage keeps a missing time missing`() {
        val polar = PrayerPlace("Longyearbyen", 78.2232, 15.6267)
        val week = buildPrayerWeek(polar, 2026, 6, 21, timezone = 2.0)
        // Both twilights are absent at midsummer this far north, and `-` in the
        // file has to come back as null rather than as 0.0 (which would be a
        // believable but completely wrong midnight time).
        assertNull(week.days.first().times.fajr)
        val restored = PrayerWeek.fromStorage(week.toStorage())!!
        assertNull(restored.days.first().times.fajr)
        assertNull(restored.days.first().times.isha)
    }

    @Test
    fun `unreadable storage is absent rather than fatal`() {
        assertNull(PrayerWeek.fromStorage(null))
        assertNull(PrayerWeek.fromStorage(""))
        assertNull(PrayerWeek.fromStorage("garbage"))
        assertNull(PrayerWeek.fromStorage("pw9|place|1|2|3\n2026|1|1"))
        assertNull(
            PrayerWeek.fromStorage("pw1|place|1|2|3\nnot|a|day|at|all|nope|here|now"),
        )
    }

    @Test
    fun `the city list is searchable and has a default`() {
        assertEquals(DEFAULT_PRAYER_PLACE, PRAYER_CITIES.first())
        assertEquals(PRAYER_CITIES.size, searchPrayerCities("").size)
        assertTrue(searchPrayerCities("kano").any { it.name == "Kano, Nigeria" })
        assertTrue(searchPrayerCities("KANO").isNotEmpty())
        assertTrue(searchPrayerCities("zzzz").isEmpty())
        // Every entry must be a real coordinate, not a placeholder.
        assertTrue(PRAYER_CITIES.all { it.latitude in -90.0..90.0 })
        assertTrue(PRAYER_CITIES.all { it.longitude in -180.0..180.0 })
        assertTrue(PRAYER_CITIES.map { it.name }.distinct().size == PRAYER_CITIES.size)
    }

    @Test
    fun `free text coordinates read as a compass point`() {
        assertEquals("10.32°N 9.84°E", bauchi.coordinates)
        assertEquals("6.21°S 106.85°E", PrayerPlace("x", -6.2088, 106.8456).coordinates)
    }
}
