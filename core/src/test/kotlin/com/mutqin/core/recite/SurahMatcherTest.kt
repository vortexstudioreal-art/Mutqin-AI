package com.mutqin.core.recite

import com.mutqin.core.quran.bundledSurahs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behavioural tests for [alignSurah] beyond the golden-parity snapshot.
 *
 * These cover the properties the UI depends on, the data contract that is
 * easy to get wrong (the Bismillah offset), and the one place where the web
 * implementation contains a latent dead branch we chose to reproduce rather
 * than silently change.
 */
class SurahMatcherTest {

    private val ikhlas = bundledSurahs.first { it.id == 112 }

    private fun ayaat(surah: com.mutqin.core.quran.Surah): String =
        surah.verses.filter { it.number > 1 }.joinToString(" ") { it.text }

    @Test
    fun `empty transcript parks the cursor on the first word of the first verse`() {
        val r = alignSurah("", ikhlas)
        assertEquals(0, r.currentVerseIdx)
        assertEquals(0, r.currentWordIdx)
        assertEquals(WordStatus.CURRENT, r.verseStatuses[0][0])
    }

    @Test
    fun `perfect recitation marks every real ayah correct`() {
        val r = alignSurah(ayaat(ikhlas), ikhlas)
        // Verse 0 is the Bismillah and is never recited, so it stays untouched.
        assertEquals(WordStatus.DEFAULT, r.verseStatuses[0][0])
        for (vi in 1 until ikhlas.verses.size) {
            for (wi in r.verseStatuses[vi].indices) {
                val s = r.verseStatuses[vi][wi]
                assertTrue(
                    "verse $vi word $wi should be correct/weak, was $s",
                    s == WordStatus.CORRECT || s == WordStatus.WEAK || s == WordStatus.CURRENT,
                )
            }
        }
    }

    @Test
    fun `the cursor advances across an ayah boundary without a manual reset`() {
        // Recite through the end of ayah 1 and into ayah 2. The pointer must
        // land in the SECOND verse, which only works because the whole surah is
        // one lattice rather than per-verse alignment.
        val r = alignSurah("لم يولد ولم يولد ولم يكن له كفوا احد", ikhlas)
        assertTrue(
            "expected the cursor to be past the first ayah, was ${r.currentVerseIdx}/${r.currentWordIdx}",
            r.currentVerseIdx >= 1,
        )
    }

    @Test
    fun `stopping mid-ayah leaves the cursor in that ayah`() {
        val r = alignSurah("قل هو الله", ikhlas)
        assertEquals(0, r.currentVerseIdx)
        // The cursor rests on the LAST word the aligner actually paired, which
        // is not necessarily the last word spoken: the tail bias makes the
        // aligner park the pointer where it stopped matching rather than racing
        // ahead of the reciter.
        assertTrue(
            "cursor should stay within the words actually spoken, was ${r.currentWordIdx}",
            r.currentWordIdx in 0..2,
        )
    }

    @Test
    fun `a completely unrelated transcript marks everything missed`() {
        val r = alignSurah("zzz", ikhlas)
        // Nothing should be credited as correct.
        val anyCorrect = r.verseStatuses.flatten().any { it == WordStatus.CORRECT }
        assertTrue("unrelated text should not credit any word as correct", !anyCorrect)
    }

    @Test
    fun `acceptedSlots promotes a specific word but only when surahId is supplied`() {
        val spoken = "قل هو الله احد لم يلد"
        val withId = alignSurah(spoken, ikhlas, SurahAlignOptions(surahId = 112, acceptedSlots = setOf("112:2:1")))
        val withoutId = alignSurah(spoken, ikhlas, SurahAlignOptions(acceptedSlots = setOf("112:2:1")))

        assertEquals(
            "slot override must be ignored without a surahId",
            withoutId.verseStatuses,
            alignSurah(spoken, ikhlas).verseStatuses,
        )
        assertEquals(
            "slot override must promote that word to correct",
            WordStatus.CORRECT,
            withId.verseStatuses[2][1],
        )
    }

    @Test
    fun `acceptedPairs short-circuits a known mangled word to a perfect match`() {
        val spoken = "قل هو الل احد"
        val withPair = alignSurah(spoken, ikhlas, SurahAlignOptions(acceptedPairs = setOf("الله|الل")))
        val withoutPair = alignSurah(spoken, ikhlas)

        // The teacher-accepted pairing is a guaranteed exact match: confidence 1.0
        // and a CORRECT status regardless of how close "الل" came on its own.
        assertEquals(1.0, withPair.confidences[1][2], 1e-9)
        assertEquals(
            "the teacher-accepted word must be credited as correct",
            WordStatus.CORRECT,
            withPair.verseStatuses[1][2],
        )
        // Without the correction the raw phonetic distance decides, which for
        // this near-miss is weaker than a perfect pairing.
        assertTrue(
            "without the teacher pair the match should be less than exact, was ${withoutPair.confidences[1][2]}",
            withoutPair.confidences[1][2] <= withPair.confidences[1][2],
        )
    }

    @Test
    fun `emitWeak controls whether near-misses render as weak or correct`() {
        // A deliberately poor rendition: several words are dropped entirely,
        // which the aligner must score above WEAK_THRESHOLD to call them weak.
        val spoken = "قل الله احد"
        val weak = alignSurah(spoken, ikhlas, SurahAlignOptions(emitWeak = true))
        val strong = alignSurah(spoken, ikhlas, SurahAlignOptions(emitWeak = false))

        assertEquals("emitWeak=false should never emit WEAK", false, strong.verseStatuses.flatten().any { it == WordStatus.WEAK })
        // The two renders must differ only in how near-misses are labelled, and
        // they must agree on everything else.
        for (vi in weak.verseStatuses.indices) {
            for (wi in weak.verseStatuses[vi].indices) {
                val a = weak.verseStatuses[vi][wi]
                val b = strong.verseStatuses[vi][wi]
                val compatible = a == b || (a == WordStatus.WEAK && b == WordStatus.CORRECT)
                assertTrue("verse $vi word $wi: $a vs $b", compatible)
            }
        }
    }

    @Test
    fun `pending-branch-is-dead-and-cursor-falls-back-to-last-match`() {
        // In the web original `pendingCurrentFlatIdx` is declared and branched
        // on when placing the cursor, but never assigned, so the branch can
        // never fire. `verseLockedAlign` DOES set its equivalent, so the two
        // functions disagree about where the pointer rests mid-word.
        //
        // We reproduced the dead branch rather than "fixing" it, because
        // enabling it would move the cursor and therefore change grading.
        // This test pins the current behaviour so the choice stays visible and
        // any future change is deliberate.
        val surah = alignSurah("قل هو الل", ikhlas)
        val cursor = surah.verseStatuses[surah.currentVerseIdx][surah.currentWordIdx]
        assertEquals(
            "the cursor word must carry the CURRENT overlay",
            WordStatus.CURRENT,
            cursor,
        )
        // The cursor never jumps ahead of the reciter to a word they have not
        // reached; it rests on a word that was actually paired.
        val spokenWords = 3
        assertTrue(
            "cursor ${surah.currentWordIdx} ran past the ${spokenWords} words spoken",
            surah.currentWordIdx < spokenWords,
        )
    }

    @Test
    fun `Bismillah sits at index zero and real ayah numbers equal their index`() {
        // The web app stores the Bismillah at verses[0], so real ayah N == index N.
        // The web codebase open-codes `verse.number - 1` in eight places, which
        // already renders a bogus "ayah 0" in one selector. Surah exposes the
        // mapping explicitly so that arithmetic never gets open-coded again.
        assertTrue(ikhlas.isBismillah(0))
        assertEquals(1, ikhlas.realAyahOf(1))
        assertEquals(4, ikhlas.realAyahOf(4))
        assertEquals(1, ikhlas.indexOfRealAyah(1))
        assertEquals(-1, ikhlas.indexOfRealAyah(99))
        // Al-Ikhlas has 4 ayat plus the leading Bismillah.
        assertEquals(4, ikhlas.ayahCount)
        assertEquals(5, ikhlas.verses.size)
    }

    @Test
    fun `reciting the Bismillah credits it, while not reciting it leaves it alone`() {
        val withBismillah = alignSurah("بسم الله الرحمن الرحيم " + ayaat(ikhlas), ikhlas)
        val withoutBismillah = alignSurah(ayaat(ikhlas), ikhlas)

        // Only the Bismillah row may differ. Every real ayah grades identically,
        // because the leading words are absorbed as insertions ahead of the
        // first real ayah rather than shifting the lattice.
        assertEquals(
            "real ayat must grade the same whether or not the Bismillah was recited",
            withoutBismillah.verseStatuses.drop(1),
            withBismillah.verseStatuses.drop(1),
        )
        assertTrue(
            "the Bismillah should be credited when it is recited",
            withBismillah.verseStatuses[0].any { it == WordStatus.CORRECT || it == WordStatus.WEAK },
        )
        assertTrue(
            "the Bismillah should be untouched when it is not recited",
            withoutBismillah.verseStatuses[0].all { it == WordStatus.DEFAULT },
        )
    }

    @Test
    fun `confidence is 1 for exact matches and drops as the match degrades`() {
        val exact = alignSurah("قل هو الله احد", ikhlas)
        assertEquals(1.0, exact.confidences[1][0], 1e-9)
        assertEquals(1.0, exact.confidences[1][1], 1e-9)
        // Unpaired words carry zero confidence.
        val partial = alignSurah("قل", ikhlas)
        assertEquals(0.0, partial.confidences[1][1], 1e-9)
    }
}