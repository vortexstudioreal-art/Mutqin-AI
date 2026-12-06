package com.mutqin.core.hifz

import com.mutqin.core.quran.bundledSurahs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Editing which ayat a Sabaq/Sabqi/Manzil block covers.
 *
 * The seeded plan was a starting point that could never be changed, so a learner
 * memorising Al-Mulk was told their Sabaq was Al-Ikhlas 2–3 for the life of the
 * install. These cases pin the replacement rule, including the two ranges it must
 * refuse: anything pointing at a Bismillah heading, and anything past the last
 * ayah.
 */
class HifzPlanEditTest {

    private val surahs = listOf(
        SurahRangeInfo(112, listOf(1, 2, 3, 4, 5).map { VerseNumber(it) }, firstAyahIndex = 1),
        SurahRangeInfo(113, listOf(1, 2, 3, 4).map { VerseNumber(it) }, firstAyahIndex = 1),
        SurahRangeInfo(114, listOf(1, 2, 3, 4).map { VerseNumber(it) }, firstAyahIndex = 1),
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
    fun `replaces one block and leaves the other blocks and the log alone`() {
        val original = recordHifzSession(
            createDefaultHifzPlan(surahs),
            session(HifzBlockId.SABAQ, "2026-10-07"),
        )

        val edited = setHifzBlockRange(
            state = original,
            blockId = HifzBlockId.SABAQ,
            surahId = 114,
            fromVerse = 2,
            toVerse = 3,
            surahs = surahs,
        )

        assertNotNull(edited)
        assertEquals(HifzRange(114, 2, 3), edited!!.ranges[HifzBlockId.SABAQ])
        assertEquals(original.ranges[HifzBlockId.SABQI], edited.ranges[HifzBlockId.SABQI])
        assertEquals(original.ranges[HifzBlockId.MANZIL], edited.ranges[HifzBlockId.MANZIL])
        assertEquals(original.sessions, edited.sessions)
    }

    @Test
    fun `refuses a range that starts on the Bismillah heading`() {
        val plan = createDefaultHifzPlan(surahs)
        assertNull(
            setHifzBlockRange(plan, HifzBlockId.SABAQ, 112, 0, 3, surahs),
        )
    }

    @Test
    fun `refuses a range past the last ayah, a reversed range, and an unknown surah`() {
        val plan = createDefaultHifzPlan(surahs)
        // The fixture's Al-Ikhlas holds indices 0..4, so 5 does not exist.
        assertNull(setHifzBlockRange(plan, HifzBlockId.SABAQ, 112, 2, 5, surahs))
        assertNull(setHifzBlockRange(plan, HifzBlockId.SABAQ, 112, 3, 2, surahs))
        assertNull(setHifzBlockRange(plan, HifzBlockId.SABAQ, 999, 2, 3, surahs))
    }

    @Test
    fun `an edited plan survives the round trip through storage`() {
        val edited = setHifzBlockRange(
            createDefaultHifzPlan(surahs),
            HifzBlockId.MANZIL,
            113,
            2,
            3,
            surahs,
        )
        assertNotNull(edited)

        val restored = parseHifzPlan(edited!!.toJson(), surahs)

        assertEquals(HifzRange(113, 2, 3), restored.ranges[HifzBlockId.MANZIL])
    }

    @Test
    fun `edits against the bundled surahs address real ayat, not the Bismillah slot`() {
        val plan = createDefaultHifzPlan(bundledSurahs.map { it.rangeInfo() })
        val mulk = bundledSurahs.first { it.id == 67 }

        // Real ayah 1 of Al-Mulk lives at index 1: index 0 is the heading.
        val first = mulk.indexOfRealAyah(1)
        val fifth = mulk.indexOfRealAyah(5)
        assertEquals(1, first)

        val edited = setHifzBlockRange(
            plan,
            HifzBlockId.SABAQ,
            mulk.id,
            first,
            fifth,
            bundledSurahs.map { it.rangeInfo() },
        )

        assertNotNull(edited)
        val range = edited!!.ranges.getValue(HifzBlockId.SABAQ)
        assertEquals(1, mulk.realAyahOf(range.fromVerse))
        assertEquals(5, mulk.realAyahOf(range.toVerse))
    }
}
