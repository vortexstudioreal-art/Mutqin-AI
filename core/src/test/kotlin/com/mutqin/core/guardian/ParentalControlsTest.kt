package com.mutqin.core.guardian

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParentalControlsTest {

    @Test
    fun `a saved pin verifies and a wrong one does not`() {
        val controls = ParentalControls().withPin("4821")
        assertTrue(controls.hasPin)
        assertTrue(controls.verify("4821"))
        assertFalse(controls.verify("4822"))
    }

    @Test
    fun `only four digits is a pin`() {
        assertTrue(GuardianPin.isValid("0000"))
        assertFalse(GuardianPin.isValid("123"))
        assertFalse(GuardianPin.isValid("12345"))
        assertFalse(GuardianPin.isValid("12a4"))
    }

    @Test
    fun `the salt changes the hash of the same pin`() {
        val first = GuardianPin.hash("1234", "salt-a")
        val second = GuardianPin.hash("1234", "salt-b")
        assertFalse(first == second)
        assertEquals(first, GuardianPin.hash("1234", "salt-a"))
    }

    @Test
    fun `a lock does nothing until a pin exists`() {
        val unlocked = ParentalControls().withLock(GuardedArea.HADITH, true)
        assertFalse(unlocked.isLocked(GuardedArea.HADITH))

        val locked = unlocked.withPin("1234")
        assertTrue(locked.isLocked(GuardedArea.HADITH))
        assertFalse(locked.isLocked(GuardedArea.DUAS))
    }

    @Test
    fun `removing the pin removes the locks with it`() {
        val cleared = ParentalControls()
            .withPin("1234")
            .withLock(GuardedArea.TASBIH, true)
            .withoutPin()
        assertFalse(cleared.hasPin)
        assertTrue(cleared.locked.isEmpty())
        assertFalse(cleared.isLocked(GuardedArea.TASBIH))
    }

    @Test
    fun `the daily cap is clamped and labelled`() {
        assertNull(ParentalControls().dailyLimitLabel())
        assertEquals("45 minutes a day", ParentalControls().withDailyQuranMinutes(45).dailyLimitLabel())
        assertEquals("1 hour a day", ParentalControls().withDailyQuranMinutes(60).dailyLimitLabel())
        assertEquals("1 minute a day", ParentalControls().withDailyQuranMinutes(1).dailyLimitLabel())
        assertEquals("1 hour 30 m a day", ParentalControls().withDailyQuranMinutes(90).dailyLimitLabel())
        assertEquals(
            ParentalControls.MAX_DAILY_MINUTES,
            ParentalControls().withDailyQuranMinutes(9999).dailyQuranMinutes,
        )
        assertEquals(0, ParentalControls().withDailyQuranMinutes(-5).dailyQuranMinutes)
    }

    @Test
    fun `the policy survives a round trip and garbage reads as no policy`() {
        val stored = ParentalControls()
            .withPin("2468")
            .withLock(GuardedArea.HALAQAH, true)
            .withDailyQuranMinutes(30)

        val read = decodeParentalControls(encodeParentalControls(stored))
        assertTrue(read.verify("2468"))
        assertTrue(read.isLocked(GuardedArea.HALAQAH))
        assertEquals(30, read.dailyQuranMinutes)

        assertFalse(decodeParentalControls("not json").hasPin)
        assertFalse(decodeParentalControls(null).hasPin)
    }
}
