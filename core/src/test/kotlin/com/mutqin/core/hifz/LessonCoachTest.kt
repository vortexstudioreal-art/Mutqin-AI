package com.mutqin.core.hifz

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Ustadh's lesson voice.
 *
 * The point of these tests is not the wording: it is that the voice changes
 * with the stage, the score and the ayah, and that it never sounds like the
 * revision teacher ("carry on from ayah...") while the learner is on a ladder.
 */
class LessonCoachTest {

    private fun ladder(
        stage: FocusStage,
        score: Int,
        from: Int = 3,
        to: Int = from,
        next: FocusStage? = null,
    ) = LessonCoach.ladder(
        stage = stage,
        score = score,
        surahName = "Al-Ikhlas",
        fromAyah = from,
        toAyah = to,
        nextStage = next,
    )

    @Test
    fun `a failed recall names the ayah and asks for a listen`() {
        val remark = ladder(FocusStage.RECALL, score = 55)
        assertFalse(remark.passed)
        assertTrue(remark.speech.contains("Ayah 3"))
        assertTrue(remark.speech.contains("Al-Ikhlas"))
        assertTrue(remark.speech.contains("Listen"))
    }

    @Test
    fun `a near miss is coached differently from a blank recall`() {
        val near = ladder(FocusStage.RECALL, score = 72)
        val blank = ladder(FocusStage.RECALL, score = 20)
        assertNotEquals(near.speech, blank.speech)
        assertTrue(near.speech.contains("ending"))
        assertTrue(blank.speech.contains("word by word"))
    }

    @Test
    fun `a passed fill points at the next rung`() {
        val first = ladder(FocusStage.FILL, score = 90, next = FocusStage.FILL)
        val last = ladder(FocusStage.FILL, score = 90, next = FocusStage.RECALL)

        assertTrue(first.passed)
        assertTrue(last.passed)
        assertNotEquals(first.speech, last.speech)
        assertTrue(last.speech.contains("recall it whole"))
    }

    @Test
    fun `a passed recall credits the ayah in words a learner can act on`() {
        val remark = ladder(FocusStage.RECALL, score = 100)
        assertTrue(remark.passed)
        assertTrue(remark.speech.contains("yours"))
        assertTrue(remark.speech.contains("tomorrow"))
    }

    @Test
    fun `a group is spoken as a range rather than one ayah`() {
        val remark = ladder(FocusStage.RECALL, score = 40, from = 2, to = 5)
        assertTrue(remark.speech.contains("Ayat 2 to 5"))
    }

    @Test
    fun `the revision gate speaks the ayah and the way forward`() {
        val green = LessonCoach.revision("An-Nas", ayahNumber = 4, score = 95)
        val red = LessonCoach.revision("An-Nas", ayahNumber = 4, score = 40)

        assertTrue(green.passed)
        assertTrue(green.speech.contains("Ayah 4 of An-Nas"))
        assertTrue(green.speech.contains("next ayah"))
        assertFalse(red.passed)
        assertTrue(red.speech.contains("40 percent"))
        assertNotEquals(green.speech, red.speech)
    }

    @Test
    fun `every lesson line is short enough to speak`() {
        val lines = FocusStage.entries.flatMap { stage ->
            listOf(0, 55, 72, 85, 100).map { score -> ladder(stage, score).speech }
        }
        for (line in lines) {
            // Two sentences, not a paragraph: a teacher interrupts.
            assertTrue("too long: $line", line.length <= 190)
        }
    }
}
