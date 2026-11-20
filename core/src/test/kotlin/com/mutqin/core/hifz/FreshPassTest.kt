package com.mutqin.core.hifz

import com.mutqin.core.ajr.AyahCredit
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.SurahVerse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The revision passes, pinned.
 *
 * These decide what a learner is asked to recall before new material and what
 * "Keep it fresh" puts in front of them, so the cases worth testing are the ones
 * that would quietly turn a revision into a quiz: scattered credits, a run that
 * straddles a gap, and the surah that is about to be taught.
 */
class FreshPassTest {

    /** A surah whose ayat run 1..[ayat]; slot 0 is the Bismillah heading. */
    private fun surah(id: Int, name: String, ayat: Int) = Surah(
        id = id,
        name = name,
        nameArabic = name,
        verses = (0..ayat).map { SurahVerse(it, "ayah $it") },
    )

    private fun memorised(surah: Int, ayah: Int, date: String = "2026-11-01") =
        AyahCredit(date, surah, ayah)

    private val ikhlas = surah(112, "Al-Ikhlas", 4)
    private val fatiha = surah(1, "Al-Faatiha", 7)

    @Test
    fun `a pass takes the opening of the longest run`() {
        val credits = listOf(1, 2, 3, 9).map { memorised(112, it) }
        assertEquals(listOf(1, 2, 3), freshPass(credits, surah(112, "Long", 20)))
    }

    @Test
    fun `a pass is capped at five`() {
        val credits = (1..12).map { memorised(112, it) }
        assertEquals(listOf(1, 2, 3, 4, 5), freshPass(credits, surah(112, "Long", 20)))
    }

    @Test
    fun `ties go to the earlier run`() {
        val credits = listOf(1, 2, 6, 7).map { memorised(112, it) }
        assertEquals(listOf(1, 2), freshPass(credits, surah(112, "Long", 20)))
    }

    @Test
    fun `a gapped run is not stitched together`() {
        // 1, 2 then a hole, then 4, 5, 6: the pass must not read 1, 2, 4.
        val credits = listOf(1, 2, 4, 5, 6).map { memorised(112, it) }
        assertEquals(listOf(4, 5, 6), freshPass(credits, surah(112, "Long", 20)))
    }

    @Test
    fun `nothing credited falls back to the surah opening`() {
        assertEquals(listOf(1, 2, 3, 4), freshPass(emptyList(), ikhlas))
        assertEquals(listOf(1, 2, 3, 4, 5), freshPass(emptyList(), fatiha))
    }

    @Test
    fun `a pass never names an ayah outside the surah`() {
        val credits = listOf(memorised(112, 99), memorised(112, 100))
        assertEquals(listOf(1, 2, 3, 4), freshPass(credits, ikhlas))
    }

    @Test
    fun `credits from another surah are ignored`() {
        val credits = listOf(memorised(1, 1), memorised(1, 2))
        assertEquals(listOf(1, 2, 3, 4), freshPass(credits, ikhlas))
    }

    // --- the recall gate -------------------------------------------------------

    @Test
    fun `the gate skips the surah about to be taught`() {
        val credits = listOf(memorised(1, 1), memorised(1, 2), memorised(112, 1))
        val pass = recallGate(credits, listOf(fatiha, ikhlas), excludeSurah = 1)
        assertEquals(112, pass?.surahId)
        assertEquals(listOf(1), pass?.ayat)
    }

    @Test
    fun `the gate prefers the surah held longest`() {
        val credits = listOf(
            memorised(112, 1, "2026-11-05"),
            memorised(1, 1, "2026-10-01"),
            memorised(1, 2, "2026-10-01"),
        )
        val pass = recallGate(credits, listOf(fatiha, ikhlas), excludeSurah = null)
        assertEquals(1, pass?.surahId)
        assertEquals(listOf(1, 2), pass?.ayat)
    }

    @Test
    fun `the gate has nothing to say before anything is memorised`() {
        assertNull(recallGate(emptyList(), listOf(ikhlas), excludeSurah = null))
    }

    @Test
    fun `a recall row is not memorisation to revise`() {
        val credits = listOf(AyahCredit("2026-11-07", 112, 1, recalled = true))
        assertNull(recallGate(credits, listOf(ikhlas), excludeSurah = null))
    }

    @Test
    fun `only the surah being taught means no gate`() {
        val credits = listOf(memorised(1, 1), memorised(1, 2))
        assertNull(recallGate(credits, listOf(fatiha), excludeSurah = 1))
    }

    @Test
    fun `the label reads as a range, and as one ayah when it is one`() {
        assertEquals("Al-Ikhlas 1", RecallPass(112, "Al-Ikhlas", listOf(1)).rangeLabel)
        assertEquals("Al-Ikhlas 1–4", RecallPass(112, "Al-Ikhlas", listOf(1, 2, 3, 4)).rangeLabel)
    }
}
