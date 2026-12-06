package com.mutqin.core.hadith

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HadithGradeTest {

    @Test
    fun `the two sahihs are graded authentic`() {
        assertEquals(HadithGrade.SAHIH, gradeForSource("Sahih al-Bukhari"))
        assertEquals(HadithGrade.SAHIH, gradeForSource("Sahih al-Bukhari & Sahih Muslim"))
        assertEquals(HadithGrade.SAHIH, gradeForSource("Sahih Muslim"))
    }

    @Test
    fun `the sunan and musnad are graded hasan by default`() {
        assertEquals(HadithGrade.HASAN, gradeForSource("Sunan at-Tirmidhi"))
        assertEquals(HadithGrade.HASAN, gradeForSource("Sunan an-Nasa'i"))
        assertEquals(HadithGrade.HASAN, gradeForSource("Musnad Ahmad"))
    }

    @Test
    fun `a source that names itself weak is graded weak`() {
        assertEquals(HadithGrade.DAIF, gradeForSource("Da'if report in Sunan Ibn Majah"))
    }

    @Test
    fun `every bundled narration carries a grade and a plain-language name`() {
        for (hadith in bundledHadith) {
            assertEquals(gradeForSource(hadith.source), hadith.grade)
            assertTrue(hadith.grade.plain.isNotBlank())
            assertTrue(hadith.grade.detail.isNotBlank())
        }
        assertTrue(bundledHadith.size == bundledHadith.distinctBy { it.text }.size)
    }

    @Test
    fun `browsing by grade partitions the collection`() {
        val total = HadithGrade.entries.sumOf { hadithOfGrade(it).size }
        assertEquals(bundledHadith.size, total)
        assertTrue(hadithOfGrade(HadithGrade.SAHIH).isNotEmpty())
    }
}
