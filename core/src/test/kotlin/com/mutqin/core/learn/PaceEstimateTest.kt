package com.mutqin.core.learn

import com.mutqin.core.hifz.HifzBlockId
import com.mutqin.core.hifz.HifzPracticeSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The estimate is the number the learner actually acts on ("today: five ayat"),
 * so both halves are pinned: the arithmetic for a given pace, and the rule that
 * only real lesson timings are allowed to move it.
 */
class PaceEstimateTest {

    private fun session(
        verse: Int = 1,
        durationSeconds: Int,
        accuracy: Double = 90.0,
    ) = HifzPracticeSession(
        blockId = HifzBlockId.SABAQ,
        surahId = 1,
        fromVerse = verse,
        toVerse = verse,
        date = "2026-11-05",
        completedAt = "2026-11-05T09:00:00Z",
        accuracy = accuracy,
        totalWords = 5,
        durationSeconds = durationSeconds,
    )

    @Test
    fun `time divided by pace is the estimate`() {
        assertEquals(5, estimateAyahs(15, 3.0))
        assertEquals(3, estimateAyahs(10, 3.0))
        assertEquals(10, estimateAyahs(30, 3.0))
        assertEquals(2, estimateAyahs(15, 7.5))
    }

    @Test
    fun `the estimate is never zero and never absurd`() {
        // Five minutes at the slowest credible pace still buys one ayah...
        assertEquals(1, estimateAyahs(5, MAX_MINUTES_PER_AYAH))
        // ...and a typo cannot produce a hundred-ayah day.
        assertEquals(50, estimateAyahs(10_000, 1.0))
        assertEquals(1, estimateAyahs(0, 3.0))
    }

    @Test
    fun `durations read as clock phrases`() {
        assertEquals("5 min", formatDailyMinutes(5))
        assertEquals("45 min", formatDailyMinutes(45))
        assertEquals("1 h", formatDailyMinutes(60))
        assertEquals("1 h 30 min", formatDailyMinutes(90))
        assertEquals("3 h", formatDailyMinutes(180))
        // A negative can only come from corrupt input; it must not say "-5 min".
        assertEquals("0 min", formatDailyMinutes(-5))
    }

    @Test
    fun `a profile without measurements uses its stored pace`() {
        val profile = LearningProfile(dailyMinutes = 30, minutesPerAyah = 3.0)
        assertEquals(10, profile.dailyAyahTarget)
        assertEquals(10, profile.dailyAyahEstimate(emptyList()))
    }

    @Test
    fun `sessions without durations are not evidence`() {
        // Older builds wrote 0 here; treating that as "instant" would claim the
        // learner memorises infinitely fast.
        assertNull(learnedMinutesPerAyah(listOf(session(1, 0), session(2, 0), session(3, 0))))
        assertNull(learnedMinutesPerAyah(emptyList()))
    }

    @Test
    fun `a few finished ayat replace the default pace`() {
        // Three ayat, five minutes each: 25 minutes / 3 = 5 minutes per ayah.
        val sessions = listOf(
            session(1, 300),
            session(2, 300),
            session(3, 300),
        )
        val measured = learnedMinutesPerAyah(sessions)!!
        assertEquals(5.0, measured, 0.001)
        val profile = LearningProfile(dailyMinutes = 30, minutesPerAyah = DEFAULT_MINUTES_PER_AYAH)
        assertEquals(6, profile.dailyAyahEstimate(sessions))
    }

    @Test
    fun `one ayah is not enough evidence`() {
        assertNull(learnedMinutesPerAyah(listOf(session(1, 600))))
        // Two is still shy of the threshold.
        assertNull(learnedMinutesPerAyah(listOf(session(1, 600), session(2, 600))))
    }

    @Test
    fun `measured pace is clamped to sane minutes`() {
        // Four ayat in four seconds would otherwise say "one ayah per second".
        val instant = listOf(session(1, 1), session(2, 1), session(3, 1), session(4, 1))
        assertEquals(MIN_MINUTES_PER_AYAH, learnedMinutesPerAyah(instant)!!, 0.001)

        // A three-hour sitting on three ayat is slow, but the cap keeps the
        // estimate from collapsing to zero.
        val slow = listOf(session(1, 10_800), session(2, 10_800), session(3, 10_800))
        assertEquals(MAX_MINUTES_PER_AYAH, learnedMinutesPerAyah(slow)!!, 0.001)
    }
}
