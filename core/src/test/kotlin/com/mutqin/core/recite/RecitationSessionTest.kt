package com.mutqin.core.recite

import com.mutqin.core.quran.bundledSurahs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the recitation session rules that the web app buried inside
 * `useEffect` timers and `useRef`s in `src/pages/Index.tsx`.
 *
 * On the web these were untestable: there was no way to advance a fake clock
 * through a debounce window or trip the stall threshold without waiting eight
 * real seconds. Here the clock is just a `Long` parameter.
 */
class RecitationSessionTest {

    private val ikhlas = bundledSurahs.first { it.id == 112 }
    private val fullRecitation = ikhlas.verses.filter { it.number > 1 }.joinToString(" ") { it.text }

    private fun newSession(config: RecitationConfig = RecitationConfig()) =
        RecitationSession(ikhlas, config)

    /**
     * Canonical ordering of Arabic combining marks.
     *
     * A hand-typed literal and the Tanzil text can write shadda and its vowel in
     * either order; both render identically. Comparing canonically keeps the
     * assertion about the word rather than about byte order.
     */
    private fun nfc(s: String?): String? =
        s?.let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFC) }

    @Test
    fun `transcript is not committed to the aligner until the debounce window elapses`() {
        val s = newSession()
        s.start(nowMillis = 0)
        s.onTranscriptChanged("قل هو الله", nowMillis = 1_000)

        assertEquals("raw transcript updates immediately", "قل هو الله", s.transcript)
        assertEquals("but nothing is committed yet", "", s.settledTranscript)

        // 499ms after the change: still inside the 500ms window.
        s.settleIfDue(nowMillis = 1_499)
        assertEquals("", s.settledTranscript)

        // 500ms after: commits.
        assertTrue(s.settleIfDue(nowMillis = 1_500))
        assertEquals("قل هو الله", s.settledTranscript)
    }

    @Test
    fun `each new transcript restarts the debounce window`() {
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged("قل", 1_000)
        s.settleIfDue(1_500)
        assertEquals("قل", s.settledTranscript)

        s.onTranscriptChanged("قل هو", 1_600)
        // 400ms after the second change: the window restarted, so nothing commits.
        s.settleIfDue(2_000)
        assertEquals("قل", s.settledTranscript)
        // 500ms after: commits.
        s.settleIfDue(2_100)
        assertEquals("قل هو", s.settledTranscript)
    }

    @Test
    fun `a stall nudge fires after the silence threshold and then respects cooldown`() {
        val s = newSession()
        s.start(nowMillis = 0)
        s.onTranscriptChanged("قل", nowMillis = 0)

        // Under the threshold: silent.
        assertTrue(s.onTick(7_000, s.alignment()).isEmpty())

        // Past the 8s threshold: one nudge.
        val effects = s.onTick(8_001, s.alignment())
        assertEquals(1, effects.size)
        assertEquals(RecitationEffect.Speak("أعد"), effects[0])

        // Still silent 4s later — the cooldown is holding.
        assertTrue(s.onTick(12_000, s.alignment()).isEmpty())

        // Past the 8s cooldown: nudges again.
        val again = s.onTick(16_100, s.alignment())
        assertEquals(1, again.size)
        assertEquals(RecitationEffect.Speak("أعد"), again[0])
    }

    @Test
    fun `speaking again resets the stall clock`() {
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged("قل", 0)
        assertEquals(1, s.onTick(8_001, s.alignment()).size)

        // The reciter speaks again, so the next tick is not a stall.
        s.onTranscriptChanged("قل هو", 8_100)
        assertTrue(s.onTick(8_200, s.alignment()).isEmpty())
    }

    @Test
    fun `nothing fires before recitation starts`() {
        val s = newSession()
        s.onTranscriptChanged("قل", 0)
        assertTrue(s.onTick(100_000, s.alignment()).isEmpty())
    }

    @Test
    fun `completing the final ayah of the surah finishes the session`() {
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged(fullRecitation, 100)
        s.settleIfDue(600)

        val alignment = s.alignment()
        val effects = s.onTick(600, alignment)

        assertTrue(
            "expected a Finished effect, got $effects",
            effects.any { it == RecitationEffect.Finished },
        )
        assertFalse("session should no longer be reciting", s.isReciting)
    }

    @Test
    fun `a partial recitation does not finish the session`() {
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged("قل هو الله", 100)
        s.settleIfDue(600)
        assertTrue(s.onTick(600, s.alignment()).none { it == RecitationEffect.Finished })
        assertTrue(s.isReciting)
    }

    @Test
    fun `an empty recitation records no mistakes`() {
        val s = newSession()
        s.start(0)
        s.settleIfDue(600)
        // Cursor sits on verse 0, so nothing is "behind" the reciter yet.
        assertTrue(s.collectMistakes(s.alignment()).isEmpty())
        assertTrue(s.mistakes.isEmpty())
    }

    @Test
    fun `mistakes are only recorded for verses already passed`() {
        val s = newSession()
        s.start(0)
        // Recite everything except ayah 2, which is skipped clean over.
        s.onTranscriptChanged(
            "بسم الله الرحمن الرحيم قل هو الله احد لم يلد ولم يولد ولم يكن له كفوا احد",
            100,
        )
        s.settleIfDue(600)

        val alignment = s.alignment()
        assertTrue(
            "expected the cursor to reach the final ayah, was ${alignment.currentVerseIdx}",
            alignment.currentVerseIdx >= 1,
        )

        val newlyMissed = s.collectMistakes(alignment)
        assertTrue("the skipped ayah should be flagged, got $newlyMissed", newlyMissed.isNotEmpty())

        // The invariant that actually matters: a verse is never blamed for a
        // mistake before the reciter has moved past it.
        for (verseIdx in s.mistakes) {
            assertTrue(
                "verse $verseIdx is at or after the cursor ${alignment.currentVerseIdx} and is not final yet",
                verseIdx < alignment.currentVerseIdx,
            )
        }
        // The Bismillah is never recited, so it must never be blamed.
        assertFalse("the Bismillah must never be recorded as a mistake", s.mistakes.contains(0))
    }

    @Test
    fun `collectMistakes is idempotent and reports only newly added verses`() {
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged(
            "بسم الله الرحمن الرحيم قل هو الله احد لم يلد ولم يولد ولم يكن له كفوا احد",
            100,
        )
        s.settleIfDue(600)

        val alignment = s.alignment()
        val first = s.collectMistakes(alignment)
        val second = s.collectMistakes(alignment)

        assertTrue(first.isNotEmpty())
        assertTrue("a second pass must not re-report the same verses", second.isEmpty())
        assertEquals(first.size, s.mistakes.size)
    }

    @Test
    fun `collectMistakes does nothing while not reciting`() {
        val s = newSession()
        assertTrue(s.collectMistakes(s.alignment()).isEmpty())
    }

    @Test
    fun `the current marker is hidden when not reciting`() {
        val s = newSession()
        s.onTranscriptChanged(fullRecitation, 0)

        val alignment = s.alignment()
        assertTrue(
            "alignment itself should mark a current word",
            alignment.verseStatuses.flatten().any { it == WordStatus.CURRENT },
        )
        assertTrue(
            "display statuses must not show the pulse when idle",
            s.displayStatuses(alignment, liveCursor = false).flatten().none { it == WordStatus.CURRENT },
        )

        s.start(0)
        assertTrue(
            "display statuses should show the position marker while reciting",
            s.displayStatuses(s.alignment(), liveCursor = true).flatten().any { it == WordStatus.CURRENT },
        )
    }

    @Test
    fun `an ayah stays uncoloured until it is graded`() {
        // The whole point of ayah-level grading: a learner mid-ayah must not be
        // shown verdicts that are still being revised.
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged(
            "بسم الله الرحمن الرحيم قل هو الله احد لم يلد ولم يولد ولم يكن له كفوا احد",
            100,
        )
        s.settleIfDue(600)
        val alignment = s.alignment()

        val ungraded = s.displayStatuses(alignment)
        assertTrue(
            "nothing is graded before the cursor advances",
            s.gradedThroughVerseIdx < 0,
        )
        assertTrue(
            "ungraded ayat must not show CORRECT or MISSED verdicts",
            ungraded.flatten().none { it == WordStatus.CORRECT || it == WordStatus.MISSED },
        )

        // Grade the first real ayah.
        s.gradeVerse(1)
        assertEquals(1, s.gradedThroughVerseIdx)
        val graded = s.displayStatuses(alignment)
        assertTrue(
            "a graded ayah should now carry real statuses",
            graded[1].any { it == WordStatus.CORRECT || it == WordStatus.WEAK },
        )
    }

    @Test
    fun `grading is monotonic and rejects impossible indices`() {
        val s = newSession()
        assertEquals(1, s.gradeVerse(1))
        assertNull("grading the same ayah twice should be a no-op", s.gradeVerse(1))
        assertEquals(2, s.gradeVerse(2))
        assertNull("must not un-grade an earlier ayah", s.gradeVerse(1))
        assertNull("negative index rejected", s.gradeVerse(-1))
        assertNull("index past the end of the surah rejected", s.gradeVerse(9999))
    }

    @Test
    fun `an idle session shows no position marker anywhere`() {
        val s = newSession()
        s.onTranscriptChanged(fullRecitation, 0)
        assertTrue(
            s.displayStatuses(s.alignment(), liveCursor = false)
                .flatten()
                .none { it == WordStatus.CURRENT },
        )
    }

    @Test
    fun `pausing freezes the session and resuming reopens it`() {
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged("قل هو الله احد", 100)

        assertFalse(s.isPaused)
        s.pause()
        assertTrue(s.isPaused)
        assertTrue("pausing must not end the run", s.isReciting)

        // A pause before the session even starts is a no-op.
        val idle = newSession()
        idle.pause()
        assertFalse(idle.isPaused)

        s.resume()
        assertFalse(s.isPaused)
        assertTrue(s.isReciting)
    }

    @Test
    fun `resuming points at the first word of the next ayah`() {
        val s = newSession()
        s.start(0)
        s.gradeVerse(1) // finished ayah 1

        // Grade 1 is verse index 1, so the next ayah is verse index 2 = ayah 2.
        // Regression guard: the stored `verse.number` is one ahead because the
        // Bismillah takes slot 0, so using it here reported "ayah 3".
        assertEquals(2, s.resumeAyahNumber())
        // Compared in NFC: the mushaf writes shadda before the vowel on the
        // doubled lam, while the literal below is written vowel-first. Both are
        // the same word — only the combining-mark order differs — and a byte
        // comparison would fail on a text that is correct.
        assertEquals(
            "should point at the opening word of ayah 2",
            nfc("ٱللَّهُ"),
            nfc(s.resumeWord()),
        )
    }

    @Test
    fun `resuming at the end of the surah reports nothing left`() {
        val s = newSession()
        s.start(0)
        s.gradeVerse(ikhlas.verses.lastIndex)
        assertNull("no ayah left to resume into", s.resumeWord())
        assertNull(s.resumeAyahNumber())
    }

    @Test
    fun `a fresh session points at the Bismillah, which is not an ayah`() {
        val s = newSession()
        // A fresh run does have somewhere to start: the Bismillah, which every
        // session opens with. It has a word but no ayah number.
        assertEquals("بِسْمِ", s.resumeWord())
        assertNull("the Bismillah is not an ayah", s.resumeAyahNumber())
    }

    @Test
    fun `reset clears mistakes and transcript but not the surah`() {
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged(
            "بسم الله الرحمن الرحيم قل هو الله احد لم يلد ولم يولد ولم يكن له كفوا احد",
            100,
        )
        s.settleIfDue(600)
        s.collectMistakes(s.alignment())
        assertTrue(s.mistakes.isNotEmpty())

        s.reset()

        assertTrue(s.mistakes.isEmpty())
        assertEquals("", s.transcript)
        assertEquals("", s.settledTranscript)
    }

    @Test
    fun `start clears the transcript so a second run begins fresh`() {
        val s = newSession()
        s.start(0)
        s.onTranscriptChanged(fullRecitation, 100)
        s.settleIfDue(600)
        assertTrue(s.transcript.isNotEmpty())

        s.start(10_000)
        assertEquals("", s.transcript)
        assertEquals("", s.settledTranscript)
        assertTrue(s.isReciting)
    }

    @Test
    fun `custom config is honoured`() {
        val s = newSession(RecitationConfig(debounceMillis = 100, stallThresholdMillis = 200, stallPrompt = "كرر"))
        s.start(0)
        s.onTranscriptChanged("قل", 0)
        assertTrue(s.settleIfDue(100))
        val effects = s.onTick(201, s.alignment())
        assertEquals(listOf(RecitationEffect.Speak("كرر")), effects)
    }
}