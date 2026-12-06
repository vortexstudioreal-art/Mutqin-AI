package com.mutqin.core.hifz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Port of the web app's `src/test/hifz-plan.test.ts`.
 *
 * The five cases below are preserved case-for-case. They are the acceptance
 * criteria for the Hifz domain port.
 */
class HifzPlanTest {

    private val surahs = listOf(
        SurahRangeInfo(112, listOf(1, 2, 3, 4, 5).map { VerseNumber(it) }),
        SurahRangeInfo(113, listOf(1, 2, 3, 4).map { VerseNumber(it) }),
        SurahRangeInfo(114, listOf(1, 2, 3, 4).map { VerseNumber(it) }),
    )

    private fun session(blockId: HifzBlockId, date: String) = HifzPracticeSession(
        blockId = blockId,
        surahId = 112,
        fromVerse = 2,
        toVerse = 3,
        date = date,
        completedAt = "${date}T12:00:00.000Z",
        accuracy = 80.0,
        totalWords = 5,
    )

    @Test
    fun `creates three usable defaults without including the Bismillah as an ayah`() {
        val plan = createDefaultHifzPlan(surahs)
        assertEquals(HifzRange(112, 2, 3), plan.ranges[HifzBlockId.SABAQ])
        assertEquals(113, plan.ranges[HifzBlockId.SABQI]?.surahId)
        assertEquals(114, plan.ranges[HifzBlockId.MANZIL]?.surahId)
    }

    @Test
    fun `falls back safely for invalid or mismatched saved data`() {
        val defaults = createDefaultHifzPlan(surahs)
        assertEquals(defaults, parseHifzPlan("not json", surahs))

        val invalid = buildString {
            append("""{"version":1,"ranges":{""")
            append(""""sabaq":{"surahId":999,"fromVerse":1,"toVerse":1},""")
            append(""""sabqi":{"surahId":113,"fromVerse":2,"toVerse":3},""")
            append(""""manzil":{"surahId":114,"fromVerse":2,"toVerse":4}},""")
            append(""""sessions":[]}""")
        }
        assertEquals(defaults, parseHifzPlan(invalid, surahs))
    }

    @Test
    fun `schedules Manzil with a growing gap while Sabaq and Sabqi are due each day`() {
        val sessions = listOf(session(HifzBlockId.MANZIL, "2026-10-01"))
        assertTrue(isBlockDue(sessions, HifzBlockId.SABAQ, "2026-10-07"))
        assertTrue(isBlockDue(sessions, HifzBlockId.SABQI, "2026-10-07"))
        // The day it was practised does not count; the first long-term review
        // is the next day, not a week later.
        assertFalse(isBlockDue(sessions, HifzBlockId.MANZIL, "2026-10-01"))
        assertTrue(isBlockDue(sessions, HifzBlockId.MANZIL, "2026-10-02"))
    }

    @Test
    fun `expands the Manzil gap after passes and resets it after a weak attempt`() {
        val twoPasses = listOf(
            session(HifzBlockId.MANZIL, "2026-10-01").copy(accuracy = 90.0),
            session(HifzBlockId.MANZIL, "2026-10-02").copy(accuracy = 90.0),
        )
        assertEquals(3, reviewGapDays(2))
        assertFalse(isBlockDue(twoPasses, HifzBlockId.MANZIL, "2026-10-04"))
        assertTrue(isBlockDue(twoPasses, HifzBlockId.MANZIL, "2026-10-05"))

        val weak = twoPasses + session(HifzBlockId.MANZIL, "2026-10-05").copy(accuracy = 40.0)
        assertEquals(1, reviewGapDays(0))
        assertTrue(isBlockDue(weak, HifzBlockId.MANZIL, "2026-10-06"))
    }

    @Test
    fun `records completion and summarizes the local seven-day practice window`() {
        val state = recordHifzSession(createDefaultHifzPlan(surahs), session(HifzBlockId.SABAQ, "2026-10-07"))
        val summary = summarizeHifzRetention(state.sessions, "2026-10-07")
        assertEquals(HifzRetentionSummary(practicedDays = 1, recentSessions = 1, accuracy = 80, dueBlocks = 2), summary)
        assertFalse(isBlockDue(state.sessions, HifzBlockId.SABAQ, "2026-10-07"))
    }

    @Test
    fun `uses the device-local calendar date key and safely handles date differences`() {
        // 2026-10-08 00:30 local time. The web test uses `new Date(2026, 9, 8, 0, 30)`,
        // which is also local — so this must yield the 8th, never the 7th.
        val cal = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.OCTOBER, 8, 0, 30, 0)
        }
        assertEquals("2026-10-08", localDateKey(cal.time))

        assertEquals(7, daysSinceDate("2026-10-01", "2026-10-08"))
        assertNull(daysSinceDate(null, "2026-10-08"))
    }

    // ------------------------------------------------------------ extra coverage

    @Test
    fun `localDateKey does not roll back to the previous day just after midnight`() {
        // Regression guard for the web app's UTC-vs-local date bug, where
        // `toISOString().slice(0, 10)` produced "2026-10-07" at 00:30 local in
        // any timezone east of UTC. Day counters must stay on the local calendar.
        for (offsetHours in intArrayOf(-11, 0, 5, 13)) {
            val tz = TimeZone.getTimeZone("GMT${if (offsetHours >= 0) "+" else ""}$offsetHours")
            val saved = TimeZone.getDefault()
            try {
                TimeZone.setDefault(tz)
                val cal = Calendar.getInstance(tz).apply {
                    clear()
                    set(2026, Calendar.OCTOBER, 8, 0, 30, 0)
                }
                assertEquals("offset ${offsetHours}h", "2026-10-08", localDateKey(cal.time))
            } finally {
                TimeZone.setDefault(saved)
            }
        }
    }

    @Test
    fun `parseHifzPlan round-trips a valid plan`() {
        val original = recordHifzSession(
            createDefaultHifzPlan(surahs),
            session(HifzBlockId.SABAQ, "2026-10-07"),
        )
        val parsed = parseHifzPlan(original.toJson(), surahs)
        assertEquals(original.ranges, parsed.ranges)
        assertEquals(original.sessions, parsed.sessions)
    }

    @Test
    fun `block ids serialize as lowercase wire ids`() {
        // The persisted `Mutqin.hifz.daily-plan.v1` contract uses lowercase
        // `sabaq`/`sabqi`/`manzil`. kotlinx.serialization would default to the
        // Kotlin enum NAME (`SABAQ`), which the web app cannot read and which
        // silently fails to deserialize case-sensitively. This pins the wire
        // format so that regression cannot come back.
        val json = recordHifzSession(
            createDefaultHifzPlan(surahs),
            session(HifzBlockId.MANZIL, "2026-10-07"),
        ).toJson()

        assertTrue("expected lowercase \"manzil\" in $json", json.contains("\"manzil\""))
        assertTrue("expected lowercase \"sabaq\" in $json", json.contains("\"sabaq\""))
        assertTrue("expected no uppercase enum name in $json", !json.contains("\"SABAQ\""))
        assertTrue(!json.contains("\"MANZIL\""))

        // And it must round-trip back to the right enum.
        val parsed = parseHifzPlan(json, surahs)
        assertEquals(HifzBlockId.MANZIL, parsed.sessions.single().blockId)
    }

    @Test
    fun `an unknown block id invalidates the whole plan rather than one session`() {
        // Documented behaviour, deliberately asymmetric with the field-level
        // validation below: a *bad field* (accuracy, date, range) drops just that
        // session, but a bad enum *value* makes the payload structurally
        // undecodable, so the plan falls back to defaults.
        //
        // This is the safer failure mode — it never silently hands a learner a
        // partially-understood plan — and it matches the web app, where an
        // unrecognised blockId likewise failed the whole JSON.parse.
        val good = session(HifzBlockId.SABAQ, "2026-10-07")
        val json = buildString {
            append("""{"version":1,"ranges":{""")
            append(""""sabaq":{"surahId":112,"fromVerse":2,"toVerse":3},""")
            append(""""sabqi":{"surahId":113,"fromVerse":2,"toVerse":3},""")
            append(""""manzil":{"surahId":114,"fromVerse":2,"toVerse":4}},""")
            append(""""sessions":[""")
            append(serialize(good)).append(""","""")
            append("""{"blockId":"not_a_block","surahId":112,"fromVerse":2,"toVerse":3,""")
            append(""""date":"2026-10-07","completedAt":"2026-10-07T12:00:00.000Z","""")
            append(""""accuracy":80,"totalWords":5}]}""")
        }
        val parsed = parseHifzPlan(json, surahs)
        assertEquals("plan should fall back to defaults", createDefaultHifzPlan(surahs).ranges, parsed.ranges)
        assertEquals("no sessions should survive", emptyList<HifzPracticeSession>(), parsed.sessions)
    }

    @Test
    fun `parseHifzPlan drops individual malformed sessions but keeps the plan`() {
        val good = session(HifzBlockId.SABAQ, "2026-10-07")
        val badAccuracy = good.copy(accuracy = 140.0)
        val badDate = good.copy(date = "07-10-2026")
        val badCompletedAt = good.copy(completedAt = "not-a-date")
        val badRange = good.copy(surahId = 999)
        val badWords = good.copy(totalWords = -1)

        val json = buildString {
            append("""{"version":1,"ranges":{""")
            append(""""sabaq":{"surahId":112,"fromVerse":2,"toVerse":3},""")
            append(""""sabqi":{"surahId":113,"fromVerse":2,"toVerse":3},""")
            append(""""manzil":{"surahId":114,"fromVerse":2,"toVerse":4}},""")
            append(""""sessions":[""")
            append(serialize(good)).append(",")
            append(serialize(badAccuracy)).append(",")
            append(serialize(badDate)).append(",")
            append(serialize(badCompletedAt)).append(",")
            append(serialize(badRange)).append(",")
            append(serialize(badWords)).append("]}")
        }

        val parsed = parseHifzPlan(json, surahs)
        assertEquals("only the valid session should survive", listOf(good), parsed.sessions)
        // Ranges must be the PARSED ranges, not the defaults.
        assertEquals(HifzRange(113, 2, 3), parsed.ranges[HifzBlockId.SABQI])
    }

    @Test
    fun `createDefaultHifzPlan rejects fewer than three surahs`() {
        val error = runCatching { createDefaultHifzPlan(surahs.take(2)) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun `summarizeHifzRetention averages accuracy and ignores sessions older than a week`() {
        val sessions = listOf(
            session(HifzBlockId.SABAQ, "2026-10-07").copy(accuracy = 100.0),
            session(HifzBlockId.SABQI, "2026-10-06").copy(accuracy = 50.0),
            // 2026-10-01 is 6 days before 2026-10-07, so it is still INSIDE the
            // rolling 7-day window (ages 0..6 inclusive).
            session(HifzBlockId.SABAQ, "2026-10-01").copy(accuracy = 75.0),
            // 2026-09-30 is 7 days before: the first excluded day.
            session(HifzBlockId.SABAQ, "2026-09-30").copy(accuracy = 0.0),
        )
        val summary = summarizeHifzRetention(sessions, "2026-10-07")
        assertEquals(3, summary.practicedDays)
        assertEquals(3, summary.recentSessions)
        assertEquals(75, summary.accuracy)
    }

    @Test
    fun `summarizeHifzRetention reports null accuracy when nothing was practised recently`() {
        val summary = summarizeHifzRetention(emptyList(), "2026-10-07")
        assertEquals(HifzRetentionSummary(0, 0, null, dueBlocks = 3), summary)
    }

    @Test
    fun `daysSinceDate clamps negative differences to zero`() {
        assertEquals(0, daysSinceDate("2026-10-08", "2026-10-01"))
    }

    private fun serialize(s: HifzPracticeSession): String =
        """{"blockId":"${s.blockId.wireId}","surahId":${s.surahId},"fromVerse":${s.fromVerse},""" +
            """"toVerse":${s.toVerse},"date":"${s.date}","completedAt":"${s.completedAt}",""" +
            """"accuracy":${s.accuracy},"totalWords":${s.totalWords}}"""
}