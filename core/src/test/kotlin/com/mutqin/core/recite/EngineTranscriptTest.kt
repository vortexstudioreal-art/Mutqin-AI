package com.mutqin.core.recite

import com.mutqin.core.quran.surahById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The engine's real output, graded the way the app grades it.
 *
 * These transcripts were measured by decoding Al-Fatiha from a known recitation
 * with the exact model the app ships (`tiny-ar-quran` int8) at the exact settings
 * `MutqinSpeechRecognizer` uses. They are not invented examples: they are what the
 * learner's mushaf is compared against, complete with the engine's own habits —
 * plain alif where the mushaf prints a wasla, a different tashkeel ordering, and
 * an inconsistent long ā after a carrier-less letter.
 *
 * That makes this the regression anchor for the whole grading path. If the model
 * is swapped, the normaliser is edited, or [AlignmentTuning] is re-tuned, this
 * test says whether a correct recitation still grades green. It cannot tell you
 * whether the microphone works — only hardware can — but it does fix the
 * contract between the engine and the aligner.
 */
class EngineTranscriptTest {

    /** Decoded from Mishary Alafasy's recitation, one ayah per decode. */
    private val measured = listOf(
        "بِسْمِ اللَّهِ الرَّحْمَنِ الرَّحِيمِ",
        "الْحَمْدُ لِلَّهِ رَبِّ الْعَالَمِينَ",
        "الرَّحْمَنِ الرَّحِيمِ",
        "مَالِكِ يَوْمِ الدِّينِ",
        "إِيَّاكَ نَعْبُدُ وَإِيَّاكَ نَسْتَعِينُ",
        "اهْدِنَا الصِّرَاطَ الْمُسْتَقِيمَ",
        "صِرَاطَ الَّذِينَ أَنْعَمْتَ عَلَيْهِمْ غَيْرِ الْمَغْضُوبِ عَلَيْهِمْ وَلَا الضَّالِّينَ",
    )

    private val fatiha get() = requireNotNull(surahById(1))

    @Test
    fun `every decoded word grades correct`() {
        val surah = fatiha
        assertEquals(measured.size, surah.verses.size)
        for ((index, verse) in surah.verses.withIndex()) {
            val alignment = verseLockedAlign(measured[index], verse.text, VerseLockedOptions(emitWeak = true))
            val wrong = alignment.statuses.filter { it != WordStatus.CORRECT }
            assertTrue(
                "ayah ${verse.number} mis-graded ${wrong.size} of ${alignment.statuses.size} words: $wrong",
                wrong.isEmpty(),
            )
            // 0.85 rather than 1.0 is the engine's floor, not a threshold: it
            // writes "الرحمن" where the mushaf prints a dagger alef, one letter
            // short of the full madd it wrote for "العالمين" in the next ayah.
            // Every such word still lands far inside STRONG_THRESHOLD.
            assertTrue(
                "ayah ${verse.number} had a word below the engine's floor: ${alignment.confidences}",
                alignment.confidences.all { it >= 0.85 },
            )
        }
    }

    /**
     * The mushaf writes `ٱلرَّحْمَٰنِ` with a wasla-carried alif and a
     * superscript alef; the engine writes `الرَّحْمَنِ` with neither. Those
     * differences are the normaliser's whole job.
     */
    @Test
    fun `orthographic differences between engine and mushaf are erased`() {
        val printed = fatiha.verses[0].text
        assertEquals(normalizeArabic(printed), normalizeArabic(measured[0]))
    }

    /**
     * The dagger alef is the difference the recogniser and the mushaf disagree
     * about constantly: the mushaf abbreviates a long ā, the engine spells it
     * out. Left alone it costs a letter on `ٱلْعَٰلَمِينَ`, `مَٰلِكِ` and
     * `ٱلصِّرَٰطَ` — words a learner is graded on, and short enough that a
     * single letter is a quarter of the word.
     */
    @Test
    fun `a superscript alef matches a written long alif`() {
        assertEquals(phonemicNormalize("الْعَالَمِينَ"), phonemicNormalize("ٱلْعَٰلَمِينَ"))
        assertEquals(phonemicNormalize("مَالِكِ"), phonemicNormalize("مَٰلِكِ"))
        assertEquals(phonemicNormalize("الصِّرَاطَ"), phonemicNormalize("ٱلصِّرَٰطَ"))
    }

    /**
     * The anchor above is only meaningful if a dropped word actually turns red.
     */
    @Test
    fun `dropping the middle word is still graded missed`() {
        val verse = fatiha.verses[6]
        val damaged = "صِرَاطَ الَّذِينَ عَلَيْهِمْ غَيْرِ الْمَغْضُوبِ عَلَيْهِمْ وَلَا الضَّالِّينَ"
        val alignment = verseLockedAlign(damaged, verse.text, VerseLockedOptions(emitWeak = true))
        assertTrue(
            "an omitted word should not grade correct: ${alignment.statuses}",
            alignment.statuses.any { it == WordStatus.MISSED },
        )
    }

    /** Word order matters: swapping two words must not read as perfect. */
    @Test
    fun `reordered words are not credited as perfect`() {
        val verse = fatiha.verses[3]
        assertTrue(compareTexts("يَوْمِ مَالِكِ الدِّينِ", verse.text) < 1.0)
    }
}
