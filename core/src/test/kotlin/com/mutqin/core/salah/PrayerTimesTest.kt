package com.mutqin.core.salah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The timetable and the qibla, checked against what is physically true.
 *
 * These are not screenshots: the ordering of the prayers, the shape of the
 * twilight, and the bearing to the Kaaba are all facts that can be asserted
 * without a device. They are also exactly the parts that were a network call in
 * the web app and are now trigonometry in `core`, so they need a test more than
 * any view does.
 */
class PrayerTimesTest {

    private val bauchiLat = 10.3158
    private val bauchiLng = 9.8442
    private val bauchiTz = 1.0

    private fun bauchi() = computePrayerTimes(
        year = 2026,
        month = 11,
        day = 4,
        latitude = bauchiLat,
        longitude = bauchiLng,
        timezone = bauchiTz,
    )

    @Test
    fun `every prayer has a time at a normal latitude`() {
        val t = bauchi()
        assertNotNull("fajr", t.fajr)
        assertNotNull("sunrise", t.sunrise)
        assertNotNull("dhuhr", t.dhuhr)
        assertNotNull("asr", t.asr)
        assertNotNull("maghrib", t.maghrib)
        assertNotNull("isha", t.isha)
    }

    @Test
    fun `the day runs in order`() {
        val t = bauchi()
        val ordered = listOf(
            "fajr" to t.fajr,
            "sunrise" to t.sunrise,
            "dhuhr" to t.dhuhr,
            "asr" to t.asr,
            "maghrib" to t.maghrib,
            "isha" to t.isha,
        )
        ordered.zipWithNext { (nameA, a), (nameB, b) ->
            assertTrue(
                "$nameA (${a}) must come before $nameB (${b})",
                a != null && b != null && a < b,
            )
        }
    }

    @Test
    fun `dhuhr sits near solar noon for the configured town`() {
        val dhuhr = bauchi().dhuhr!!
        // Bauchi is just under 10 degrees east, so solar noon is a little before
        // 12:00 UTC — around 12:05 to 12:20 in the local UTC+1 clock.
        assertTrue("dhuhr was $dhuhr", dhuhr in 11.5..13.0)
    }

    @Test
    fun `twilight is roughly symmetric around noon`() {
        val t = bauchi()
        val morning = t.dhuhr!! - t.fajr!!
        val evening = t.isha!! - t.dhuhr!!
        // Not exactly equal — the sun's declination moves during the day — but a
        // timetable where they differ by more than half an hour has a sign error
        // in one of the two angles.
        assertTrue(
            "fajr offset $morning vs isha offset $evening",
            kotlin.math.abs(morning - evening) < 0.5,
        )
    }

    @Test
    fun `isha follows maghrib by about an hour and a half`() {
        val gap = bauchi().isha!! - bauchi().maghrib!!
        assertTrue("isha - maghrib was $gap hours", gap in 1.0..2.0)
    }

    @Test
    fun `the polar night has no fajr or isha rather than a wrong one`() {
        val t = computePrayerTimes(
            year = 2026,
            month = 6,
            day = 21,
            latitude = 80.0,
            longitude = 15.0,
            timezone = 1.0,
        )
        // The sun never reaches 18 degrees below the horizon, so the honest
        // answer is "not today", which the UI renders as an em dash.
        assertNull(t.fajr)
        assertNull(t.isha)
    }

    @Test
    fun `next prayer skips to tomorrow's fajr after isha`() {
        val t = bauchi()
        assertEquals(Prayer.FAJR, t.next(t.isha!! + 0.5))
        assertEquals(t.fajr, t.nextTime(t.isha!! + 0.5))
    }

    @Test
    fun `next prayer is the first one still ahead`() {
        val t = bauchi()
        assertEquals(Prayer.FAJR, t.next(0.0))
        assertEquals(Prayer.SUNRISE, t.next(t.fajr!! + 0.01))
        assertEquals(Prayer.DHUHR, t.next(t.sunrise!! + 0.01))
        assertEquals(Prayer.ASR, t.next(t.dhuhr!! + 0.01))
        assertEquals(Prayer.MAGHRIB, t.next(t.asr!! + 0.01))
        assertEquals(Prayer.ISHA, t.next(t.maghrib!! + 0.01))
    }

    // --- qibla ---

    @Test
    fun `the qibla from Bauchi points north east`() {
        val bearing = qiblaBearing(bauchiLat, bauchiLng)
        // Independently computed great-circle initial bearing is ~65.3 degrees.
        assertTrue("bearing was $bearing", bearing in 63.0..68.0)
    }

    @Test
    fun `the qibla is everywhere on the compass and never negative`() {
        val samples = listOf(
            51.5 to -0.13,     // London, ~119 (south east)
            -6.2 to 106.8,     // Jakarta, ~295 (north west)
            40.7 to -74.0,     // New York, ~58 (north east)
            -33.9 to 151.2,    // Sydney, ~277 (west)
        )
        val expected = listOf(119.0, 295.0, 58.0, 277.0)
        samples.zip(expected).forEach { (point, want) ->
            val bearing = qiblaBearing(point.first, point.second)
            assertTrue(
                "bearing from $point was $bearing, expected about $want",
                bearing in 0.0..360.0 && kotlin.math.abs(bearing - want) < 5.0,
            )
        }
    }

    @Test
    fun `standing at the Kaaba is zero degrees`() {
        // Degenerate but must not produce NaN or a negative value.
        val bearing = qiblaBearing(KAABA_LAT, KAABA_LNG)
        assertTrue("bearing was $bearing", bearing in 0.0..1.0)
    }

    // --- formatting ---

    @Test
    fun `a prayer cannot be ticked before its time`() {
        val t = bauchi()
        // Just after midnight nothing has begun: yesterday's Isha was yesterday's.
        OBLIGATORY_PRAYERS.forEach { prayer ->
            assertTrue(
                "$prayer must not be tickable at 00:30",
                !t.hasBegun(prayer, 0.5),
            )
        }
        // One minute after Fajr begins, only Fajr has.
        val afterFajr = t.fajr!! + 1.0 / 60.0
        assertTrue("fajr just after its time", t.hasBegun(Prayer.FAJR, afterFajr))
        assertTrue("dhuhr is still ahead", !t.hasBegun(Prayer.DHUHR, afterFajr))
        // Late evening: every obligatory prayer has begun.
        val late = t.isha!! + 1.0 / 60.0
        OBLIGATORY_PRAYERS.forEach { prayer ->
            assertTrue("$prayer has begun by Isha", t.hasBegun(prayer, late))
        }
    }

    @Test
    fun `a prayer the sun never reaches is never tickable`() {
        val t = computePrayerTimes(
            year = 2026,
            month = 6,
            day = 21,
            latitude = 80.0,
            longitude = 15.0,
            timezone = 1.0,
        )
        assertTrue("no fajr in the polar day", !t.hasBegun(Prayer.FAJR, 23.0))
        assertTrue("no isha in the polar day", !t.hasBegun(Prayer.ISHA, 23.0))
    }

    @Test
    fun `clock formatting pads and wraps`() {
        assertEquals("13:30", formatClock(13.5))
        assertEquals("05:59", formatClock(5.999))
        assertEquals("00:00", formatClock(0.0))
        assertEquals("00:00", formatClock(24.0))
        assertEquals("23:59", formatClock(23.999))
        assertEquals("\u2014", formatClock(null))
    }

    // --- prayer windows ---

    @Test
    fun `each window runs until the next prayer begins`() {
        val t = bauchi()
        val fajr = t.prayerWindow(t.fajr!! + 0.01)!!
        assertEquals(Prayer.FAJR, fajr.prayer)
        assertEquals(t.fajr!!, fajr.start, 0.0001)
        assertEquals(t.sunrise!!, fajr.end, 0.0001)

        val dhuhr = t.prayerWindow(t.dhuhr!! + 0.01)!!
        assertEquals(t.dhuhr!!, dhuhr.start, 0.0001)
        assertEquals(t.asr!!, dhuhr.end, 0.0001)

        val asr = t.prayerWindow(t.asr!! + 0.01)!!
        assertEquals(t.asr!!, asr.start, 0.0001)
        assertEquals(t.maghrib!!, asr.end, 0.0001)

        val maghrib = t.prayerWindow(t.maghrib!! + 0.01)!!
        assertEquals(t.maghrib!!, maghrib.start, 0.0001)
        assertEquals(t.isha!!, maghrib.end, 0.0001)
    }

    @Test
    fun `the isha window survives midnight`() {
        val t = bauchi()
        // After Isha: the window ends at tomorrow's Fajr, so the end is > 24.
        val evening = t.prayerWindow(t.isha!! + 0.5)!!
        assertEquals(Prayer.ISHA, evening.prayer)
        assertTrue("isha ends tomorrow, was ${evening.end}", evening.end > 24.0)

        // Before Fajr the clock is still inside the same window, numerically
        // below its start. Time left must be measured from the wrapped clock.
        val smallHours = t.prayerWindow(2.0)!!
        assertEquals(Prayer.ISHA, smallHours.prayer)
        val left = smallHours.remainingHours(2.0)
        assertTrue("left was $left", left in 0.0..6.0)
    }

    @Test
    fun `remaining time counts down and never goes negative`() {
        val t = bauchi()
        val now = t.fajr!! + 0.25
        val fajr = t.prayerWindow(now)!!
        // The countdown is the window's own length minus the time already spent
        // in it, so it must not be hardcoded to a length this latitude does not
        // have in November.
        assertEquals(fajr.end - now, fajr.remainingHours(now), 0.0001)
        assertEquals(
            fajr.remainingHours(now) - 0.25,
            fajr.remainingHours(now + 0.25),
            0.0001,
        )
        assertEquals(0.0, fajr.remainingHours(t.sunrise!! + 1.0), 0.0001)
    }

    @Test
    fun `a polar day has no window rather than a fabricated one`() {
        val t = computePrayerTimes(
            year = 2026,
            month = 6,
            day = 21,
            latitude = 80.0,
            longitude = 15.0,
            timezone = 1.0,
        )
        // No Fajr and no Isha: the current "prayer" cannot be given a range.
        assertNull(t.prayerWindow(12.0))
    }
}
