package com.mutqin.core.quran

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page map is generated, so these tests are the thing that notices if the
 * generator ever picks the wrong table.
 *
 * The landmarks are the ones a learner can check against a printed mushaf in
 * seconds: Al-Fatiha is page 1, Al-Baqarah starts page 2, Al-Kahf 293, Yaseen
 * 440, An-Naba 582 (the start of Juz 30), and An-Nas ends on 604.
 */
class QuranPagesTest {

    @Test
    fun landmarksMatchTheMadaniPrint() {
        assertEquals(1, QuranPages.pageOf(1, 1))
        assertEquals(2, QuranPages.pageOf(2, 1))
        assertEquals(293, QuranPages.pageOf(18, 1))
        assertEquals(440, QuranPages.pageOf(36, 1))
        assertEquals(582, QuranPages.pageOf(78, 1))
    }

    @Test
    fun pagesAreMonotonicAcrossTheWholeQuran() {
        var previous = 1
        for (surah in bundledSurahs) {
            for (ayah in 1..surah.ayahCount) {
                val page = QuranPages.pageOf(surah.id, ayah)
                assertTrue("${surah.id}:$ayah went back to page $page", page >= previous)
                assertTrue("${surah.id}:$ayah is page $page", page in 1..QuranPages.pageCount)
                previous = page
            }
        }
    }

    @Test
    fun everyPageNumberIsUsed() {
        // A skipped page number would mean the table has a gap, which shows up
        // as an empty page in the reader.
        val seen = mutableSetOf<Int>()
        for (surah in bundledSurahs) {
            for (ayah in 1..surah.ayahCount) seen.add(QuranPages.pageOf(surah.id, ayah))
        }
        assertEquals(QuranPages.pageCount, seen.size)
    }

    @Test
    fun juzThirtyStartsAtAnNaba() {
        assertEquals(30, QuranPages.juzOf(78, 1))
        assertEquals(1, QuranPages.juzOf(1, 1))
        assertEquals(30, QuranPages.juzOf(114, 6))
        assertEquals(30, QuranPages.juzCount)
    }

    @Test
    fun alFatihaIsOnePage() {
        val pages = surahById(1)!!.let { surah ->
            surah.verses.indices
                .filterNot { surah.isBismillah(it) }
                .map { QuranPages.pageOf(surah.id, surah.realAyahOf(it)) }
                .distinct()
        }
        assertEquals(listOf(1), pages)
    }
}
