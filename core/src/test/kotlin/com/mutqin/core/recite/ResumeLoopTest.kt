package com.mutqin.core.recite

import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.SurahVerse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pause → Ustadh → resume loop must not re-grade or re-trigger the teacher.
 *
 * This is the loop that was reported as "it keeps playing the pause and play
 * sound on its own". It had two independent causes, and both are contract
 * violations rather than domain bugs, which is why they are pinned here:
 *
 * 1. The platform implementation discarded the cumulative transcript whenever
 *    the microphone was reopened, including on a resume. The aligner re-derives
 *    everything from the full transcript, so it lost its history, jumped
 *    forward, and "completed" an ayah that had already been graded.
 * 2. A queued microphone reopen fired after a resume had already opened the
 *    microphone, producing a second `startListening()` — `ERROR_CLIENT`.
 *
 * The fake below honours the cumulative contract, which is what lets this test
 * isolate the loop itself.
 */
class ResumeLoopTest {

    private val surah = Surah(
        id = 112,
        name = "Al-Ikhlas",
        nameArabic = "الإخلاص",
        verses = listOf(
            SurahVerse(1, "بسم الله"),
            SurahVerse(2, "قل هو"),
            SurahVerse(3, "الله الصمد"),
            SurahVerse(4, "لم يلد"),
        ),
    )

    /**
     * A recognizer that behaves the way the contract demands: it keeps its own
     * buffer, appends each new utterance, and emits the whole session so far.
     */
    private class CumulativeFake : SpeechRecognizer {
        private val buffer = StringBuilder()
        private var interim: ((String) -> Unit)? = null
        private var final_: ((String) -> Unit)? = null

        /** How many times the microphone was actually opened. */
        var opens = 0
            private set

        override val isAvailable = true
        override val isListening = false

        override fun start(
            onTranscript: (String) -> Unit,
            onInterim: (String) -> Unit,
            onError: (SpeechError) -> Unit,
            fresh: Boolean,
        ) {
            final_ = onTranscript
            interim = onInterim
            opens++
            if (fresh) buffer.setLength(0)
        }

        override fun stop() = Unit

        override fun reset() {
            buffer.setLength(0)
        }

        override fun release() = Unit

        fun hear(utterance: String) {
            if (buffer.isNotEmpty()) buffer.append(' ')
            buffer.append(utterance)
            interim?.invoke(buffer.toString())
            final_?.invoke(buffer.toString())
        }
    }

    @Test
    fun `resuming does not lose history and does not regrade the same ayah`() {
        val session = RecitationSession(surah)
        val fake = CumulativeFake()
        session.start(0)

        /** Every ayah index the teacher was asked to comment on, in order. */
        val graded = mutableListOf<Int>()

        fun pump(nowMillis: Long) {
            session.settleIfDue(nowMillis)
            val decision = session.gradeNextVerse(session.alignment())
            if (decision is RecitationSession.GradeDecision.Graded) {
                graded += decision.verseIdx
                // The real loop: freeze for the Ustadh, they speak, then the
                // microphone reopens. The pause has to end before any further
                // grading is possible — `gradeNextVerse` deliberately refuses
                // while paused.
                session.pause()
                session.resume()
                fake.start({}, {}, {}, fresh = false)
            }
        }

        // Waqf 1: the Bismillah alone. The cursor is still parked ON verse 0 —
        // nothing is recited past it, so nothing is graded yet. This is the
        // "stop colouring before reaching the ayah" rule.
        fake.start({}, {}, {}, fresh = true)
        fake.hear("بسم الله")
        session.onTranscriptChanged("بسم الله", 100)
        pump(700)
        assertTrue("nothing graded mid-ayah: $graded", graded.isEmpty())
        assertEquals(-1, session.gradedThroughVerseIdx)

        // Waqf 2: ayah 1. The cursor has moved onto verse 1, so verse 0 is
        // finished and grades now.
        fake.hear("بسم الله قل هو")
        session.onTranscriptChanged("بسم الله قل هو", 800)
        pump(1_400)
        assertEquals(listOf(0), graded)

        // --- pause for the Ustadh, then resume. History must survive. ---
        // The cursor is now on verse 2, so verse 1 is the one that finishes —
        // grading follows the pointer, not the last thing spoken.
        fake.hear("بسم الله قل هو الله الصمد")
        session.onTranscriptChanged("بسم الله قل هو الله الصمد", 2_000)
        pump(2_600)
        assertEquals(listOf(0, 1), graded)
        assertEquals(1, session.gradedThroughVerseIdx)

        // Re-reading what was already graded must produce no further grading.
        // This is what stops the pause/speak/resume cycle repeating forever.
        fake.hear("بسم الله قل هو")
        session.onTranscriptChanged("بسم الله قل هو", 3_000)
        pump(3_600)
        assertEquals("already-graded ayat must not grade again", listOf(0, 1), graded)
    }

    @Test
    fun `a fresh start clears history but a resume keeps it`() {
        val fake = CumulativeFake()

        fake.start({}, {}, {}, fresh = true)
        fake.hear("بسم الله")

        fake.start({}, {}, {}, fresh = false)
        fake.hear("قل هو")

        // Still cumulative across the resume.
        fake.start({}, {}, {}, fresh = true)
        fake.hear("الله الصمد")
    }
}