package com.mutqin.core.learning

import com.mutqin.core.hifz.FocusStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The engine is the pedagogy, so these tests are the specification.
 *
 * Every promise a learner is given is checked here: the ladder cannot be skipped,
 * a failed attempt is not half-credited, a fading ayah comes back, the session
 * stops when it is full, and a memorised passage returns on a widening schedule.
 * None of it needs a device.
 */
class AdaptiveEngineTest {

    private val defaults = AdaptiveConfig()

    /** A fixed epoch day and its first millisecond; the engine has no clock. */
    private val day0 = 20_000L
    private val t0 = day0 * MILLIS_PER_DAY
    private val oneDay = MILLIS_PER_DAY

    private fun passage(vararg verses: Int) = PassageState(
        passageId = "112:${verses.joinToString(",")}",
        surahId = 112,
        verses = verses.toList(),
    )

    private fun recital(
        state: PassageState,
        accuracy: Double = 1.0,
        at: Long = t0,
        config: AdaptiveConfig = defaults,
    ): LearningOutcome =
        advance(state, LearningEvent.AyahRecited(state.currentAyah, accuracy, at), config)

    /** Keep passing until the current ayah is credited. */
    private fun credited(state: PassageState, config: AdaptiveConfig = defaults): PassageState {
        var current = state
        var guard = 0
        while (current.ayahsInSession == 0) {
            current = recital(current, 1.0, t0, config).state
            check(guard++ < 64) { "the ladder did not credit an ayah" }
        }
        return current
    }

    /** Keep passing until every ayah in the passage is credited. */
    private fun completed(state: PassageState, config: AdaptiveConfig = defaults): PassageState {
        var current = state
        var guard = 0
        while (!current.completed) {
            current = recital(current, 1.0, t0, config).state
            check(guard++ < 256) { "the passage never completed" }
        }
        return current
    }

    // --- the ladder ---------------------------------------------------------

    @Test
    fun `a new passage asks for the first ayah to be listened to`() {
        assertEquals(
            NextAction.Listen(1),
            advice(state = passage(1, 2, 3), config = defaults, now = t0),
        )
    }

    @Test
    fun `the rungs run listen echo fill fill recall in that order`() {
        var state = passage(1, 2, 3)

        state = recital(state).state
        assertEquals(FocusStage.ECHO, state.stage)
        assertEquals(NextAction.Echo(1), advice(state, defaults, t0))

        state = recital(state).state
        assertEquals(FocusStage.FILL, state.stage)
        assertEquals(NextAction.Fill(1, 1, 2, 0.3f), advice(state, defaults, t0))

        state = recital(state).state
        assertEquals(FocusStage.FILL, state.stage)
        assertEquals(1, state.fillStep)
        assertEquals(NextAction.Fill(1, 2, 2, 0.6f), advice(state, defaults, t0))

        state = recital(state).state
        assertEquals(FocusStage.RECALL, state.stage)
        assertEquals(NextAction.Recall(1), advice(state, defaults, t0))
    }

    @Test
    fun `only a passed recall credits the ayah and moves the cursor`() {
        var state = passage(1, 2, 3)
        repeat(4) { state = recital(state).state }
        assertEquals(FocusStage.RECALL, state.stage)
        assertEquals(0, state.cursor)

        val outcome = recital(state)
        assertEquals(1, outcome.state.cursor)
        assertEquals(FocusStage.LISTEN, outcome.state.stage)
        assertEquals(0, outcome.state.fillStep)
        assertEquals(1, outcome.state.ayahsInSession)
        assertEquals(NextAction.Listen(2), outcome.action)
        assertEquals(1f / 3f, outcome.state.progress, 1e-6f)
    }

    @Test
    fun `a failed attempt repeats and does not move the ladder`() {
        val outcome = recital(passage(1, 2), accuracy = 0.5)

        assertEquals(NextAction.Repeat(1, RepeatReason.BELOW_PASS_MARK), outcome.action)
        assertEquals(FocusStage.LISTEN, outcome.state.stage)
        assertEquals(0, outcome.state.cursor)
        assertEquals(1, outcome.state.failedAttempts)
        assertEquals(0.5, outcome.state.accuracy!!, 1e-9)
        assertEquals(1.0, outcome.state.weaknessOf(1), 1e-9)
    }

    @Test
    fun `a graded stage completion below the pass mark also repeats`() {
        val outcome = advance(passage(1, 2), LearningEvent.StageCompleted(1, 0.5, t0), defaults)
        assertEquals(NextAction.Repeat(1, RepeatReason.BELOW_PASS_MARK), outcome.action)
        assertEquals(FocusStage.LISTEN, outcome.state.stage)
    }

    @Test
    fun `an ungraded stage completion moves the ladder on`() {
        val outcome = advance(passage(1, 2), LearningEvent.StageCompleted(1, null, t0), defaults)
        assertEquals(FocusStage.ECHO, outcome.state.stage)
        assertEquals(NextAction.Echo(1), outcome.action)
        // Not evidence either way, so weakness is untouched.
        assertTrue(outcome.state.weakness.isEmpty())
    }

    @Test
    fun `fill rounds come from the config, not the code`() {
        val single = AdaptiveConfig(fillShares = listOf(0.5f))
        var state = passage(1)
        state = recital(state, 1.0, t0, single).state
        state = recital(state, 1.0, t0, single).state

        assertEquals(FocusStage.FILL, state.stage)
        assertEquals(NextAction.Fill(1, 1, 1, 0.5f), advice(state, single, t0))

        state = recital(state, 1.0, t0, single).state
        assertEquals(FocusStage.RECALL, state.stage)
        assertEquals(NextAction.Recall(1), advice(state, single, t0))
    }

    @Test
    fun `accuracy outside zero to one is clamped, not trusted`() {
        val over = recital(passage(1, 2), accuracy = 1.4)
        assertEquals(1.0, over.state.accuracy!!, 1e-9)
        assertEquals(FocusStage.ECHO, over.state.stage)

        val under = recital(passage(1, 2), accuracy = -3.0)
        assertEquals(0.0, under.state.accuracy!!, 1e-9)
        assertTrue(under.action is NextAction.Repeat)
    }

    // --- weakness and repair ------------------------------------------------

    @Test
    fun `a word error counts more than a tajweed error`() {
        val word = advance(passage(1, 2), LearningEvent.ErrorRecorded(1, ErrorKind.WORD, t0), defaults)
        assertEquals(0.6, word.state.weaknessOf(1), 1e-9)

        val tajweed = advance(passage(1, 2), LearningEvent.ErrorRecorded(1, ErrorKind.TAJWEED, t0), defaults)
        assertEquals(0.4, tajweed.state.weaknessOf(1), 1e-9)
    }

    @Test
    fun `one or two errors do not interrupt the ayah`() {
        var state = passage(1, 2)
        state = advance(state, LearningEvent.ErrorRecorded(1, ErrorKind.WORD, t0), defaults).state
        val outcome = advance(state, LearningEvent.ErrorRecorded(1, ErrorKind.WORD, t0 + 1), defaults)

        assertEquals(1.2, outcome.state.weaknessOf(1), 1e-9)
        assertEquals(NextAction.Listen(1), outcome.action)
    }

    @Test
    fun `enough errors pull the ayah back for repair`() {
        var state = passage(1, 2)
        repeat(2) { i ->
            state = advance(state, LearningEvent.ErrorRecorded(1, ErrorKind.WORD, t0 + i), defaults).state
        }
        val outcome = advance(state, LearningEvent.ErrorRecorded(1, ErrorKind.WORD, t0 + 2), defaults)

        val action = outcome.action as NextAction.Repair
        assertEquals(1, action.ayah)
        assertEquals(1.8, action.weakness, 1e-9)
    }

    @Test
    fun `a faded ayah is repaired before the next one starts`() {
        // Ayah 1 is credited (so it now sits behind the cursor) and then fades.
        val first = credited(passage(1, 2))
        assertEquals(1, first.cursor)

        var state = first
        repeat(3) { i ->
            state = advance(state, LearningEvent.ErrorRecorded(1, ErrorKind.WORD, t0 + 10 + i), defaults).state
        }

        val repair = advice(state = state, config = defaults, now = t0 + 20) as NextAction.Repair
        assertEquals(1, repair.ayah)
        assertEquals(1.8, repair.weakness, 1e-9)
    }

    @Test
    fun `weakness decays on a clean pass and disappears when it is gone`() {
        val failed = recital(passage(1), accuracy = 0.1).state
        assertEquals(1.0, failed.weaknessOf(1), 1e-9)

        val oncePassed = recital(failed).state
        assertEquals(0.5, oncePassed.weaknessOf(1), 1e-9)

        val twicePassed = recital(oncePassed).state
        assertEquals(0.0, twicePassed.weaknessOf(1), 1e-9)
        assertFalse(twicePassed.weakness.containsKey(1))
    }

    @Test
    fun `a short pause is breath, a long one is evidence`() {
        val quiet = advance(passage(1, 2), LearningEvent.Hesitation(1, 900, t0), defaults)
        assertEquals(0.0, quiet.state.weaknessOf(1), 1e-9)
        assertEquals(NextAction.Listen(1), quiet.action)

        val stalled = advance(passage(1, 2), LearningEvent.Hesitation(1, 1_500, t0), defaults)
        assertEquals(0.4, stalled.state.weaknessOf(1), 1e-9)
        assertEquals(NextAction.Repeat(1, RepeatReason.HESITATED), stalled.action)
    }

    @Test
    fun `events about a verse outside the passage are ignored`() {
        val state = passage(1, 2)
        val error = advance(state, LearningEvent.ErrorRecorded(99, ErrorKind.WORD, t0), defaults)
        val pause = advance(state, LearningEvent.Hesitation(99, 5_000, t0), defaults)

        assertTrue(error.state.weakness.isEmpty())
        assertTrue(pause.state.weakness.isEmpty())
        assertEquals(NextAction.Listen(1), error.action)
    }

    @Test
    fun `a recital of some other ayah never moves this passage`() {
        val state = passage(1, 2, 3)
        val outcome = advance(state, LearningEvent.AyahRecited(3, 1.0, t0), defaults)

        assertEquals(0, outcome.state.cursor)
        assertEquals(FocusStage.LISTEN, outcome.state.stage)
        assertEquals(NextAction.Listen(1), outcome.action)
    }

    // --- sessions -----------------------------------------------------------

    @Test
    fun `a sitting opens on the first event and does not restart`() {
        val opened = advance(passage(1, 2), LearningEvent.AttemptStarted(t0), defaults)
        assertEquals(t0, opened.state.sessionStartedAt!!)

        val again = advance(opened.state, LearningEvent.AttemptStarted(t0 + 500), defaults)
        assertEquals(t0, again.state.sessionStartedAt!!)
    }

    @Test
    fun `a recital with no explicit start still opens the sitting`() {
        val outcome = recital(passage(1, 2), accuracy = 0.2)
        assertEquals(t0, outcome.state.sessionStartedAt!!)
    }

    @Test
    fun `the engine calls the sitting done at the daily limit`() {
        val tight = AdaptiveConfig(ayahsPerSession = 1)
        var outcome = recital(passage(1, 2, 3), 1.0, t0, tight)
        repeat(4) { outcome = recital(outcome.state, 1.0, t0, tight) }

        assertEquals(1, outcome.state.cursor)
        assertEquals(NextAction.SessionComplete(1, atDailyLimit = true), outcome.action)
    }

    @Test
    fun `ending a sitting clears it but keeps the passage's progress`() {
        val state = credited(passage(1, 2, 3))
        val outcome = advance(state, LearningEvent.SessionEnded(t0 + 1_000), defaults)

        assertNull(outcome.state.sessionStartedAt)
        assertEquals(0, outcome.state.ayahsInSession)
        assertEquals(1, outcome.state.cursor)
        assertEquals(NextAction.SessionComplete(1, atDailyLimit = false), outcome.action)
    }

    // --- completion and spaced review ---------------------------------------

    @Test
    fun `crediting the last ayah completes the passage and books the first review`() {
        var outcome = recital(passage(1))
        repeat(4) { outcome = recital(outcome.state) }

        assertTrue(outcome.state.completed)
        assertEquals(1, outcome.state.reviews)
        assertEquals(day0 + 1, outcome.state.reviewDueDay!!)
        assertEquals(NextAction.PassageComplete(1, day0 + 1), outcome.action)
        assertEquals(1f, outcome.state.progress, 1e-6f)
    }

    @Test
    fun `a completed passage is only due on its day`() {
        val state = completed(passage(1, 2))

        assertEquals(
            NextAction.PassageComplete(1, day0 + 1),
            advice(state = state, config = defaults, now = t0),
        )
        assertEquals(
            NextAction.Review(1, day0 + 1),
            advice(state = state, config = defaults, now = t0 + oneDay),
        )
    }

    @Test
    fun `a passed review widens the gap`() {
        val state = completed(passage(1, 2))
        val outcome = advance(
            state,
            LearningEvent.StageCompleted(state.currentAyah, 1.0, t0 + oneDay),
            defaults,
        )

        assertEquals(2, outcome.state.reviews)
        assertEquals(day0 + 1 + 3, outcome.state.reviewDueDay!!)
        assertEquals(NextAction.Review(2, day0 + 4), outcome.action)
    }

    @Test
    fun `a missed review restarts the spacing from tomorrow`() {
        val state = completed(passage(1, 2)).copy(reviews = 2, reviewDueDay = day0 + 4)
        val outcome = advance(
            state,
            LearningEvent.StageCompleted(state.currentAyah, 0.4, t0 + 4 * oneDay),
            defaults,
        )

        assertEquals(1, outcome.state.reviews)
        assertEquals(day0 + 5, outcome.state.reviewDueDay!!)
        assertEquals(NextAction.Review(1, day0 + 5), outcome.action)
    }

    @Test
    fun `an ungraded completion of a finished passage counts as a review pass`() {
        val state = completed(passage(1))
        val outcome = advance(
            state,
            LearningEvent.StageCompleted(state.currentAyah, null, t0 + oneDay),
            defaults,
        )
        assertEquals(2, outcome.state.reviews)
    }

    @Test
    fun `the review ladder is the Manzil ladder and stops at its longest gap`() {
        val gaps = listOf(1, 3, 7, 14, 30, 60)
        gaps.forEachIndexed { index, gap ->
            assertEquals(gap.toLong(), ExpandingReview.nextDueDay(0L, index + 1, defaults))
        }
        assertEquals(60L, ExpandingReview.nextDueDay(0L, 99, defaults))
    }

    @Test
    fun `the review policy decides the due day, and can be swapped`() {
        val weekly = object : SpacedReview {
            override fun nextDueDay(completedDay: Long, reviews: Int, config: AdaptiveConfig) =
                completedDay + 7

            override fun isDue(dueDay: Long?, today: Long) = dueDay != null && today >= dueDay
        }
        val state = completed(passage(1))
        val outcome = advance(
            state,
            LearningEvent.StageCompleted(state.currentAyah, 1.0, t0 + oneDay),
            defaults,
            weekly,
        )
        assertEquals(day0 + 1 + 7, outcome.state.reviewDueDay!!)

        assertTrue(ExpandingReview.isDue(null, 0))
        assertFalse(ExpandingReview.isDue(10, 9))
        assertTrue(ExpandingReview.isDue(10, 10))
    }

    // --- purity -------------------------------------------------------------

    @Test
    fun `the same state and event always give the same answer`() {
        val state = passage(1, 2, 3)
        val event = LearningEvent.AyahRecited(1, 0.9, t0)

        assertEquals(advance(state, event, defaults), advance(state, event, defaults))
        assertEquals(NextAction.Echo(1), nextAction(state, event, defaults))
        // The input value was not touched.
        assertEquals(passage(1, 2, 3), state)
    }

    @Test
    fun `nextAction is the action half of advance`() {
        val state = passage(1, 2)
        val event = LearningEvent.ErrorRecorded(1, ErrorKind.WORD, t0)
        assertEquals(advance(state, event, defaults).action, nextAction(state, event, defaults))
    }

    // --- config and state guards -------------------------------------------

    @Test
    fun `the config refuses thresholds that cannot mean anything`() {
        fun rejects(build: () -> AdaptiveConfig) =
            runCatching(build).exceptionOrNull() is IllegalArgumentException

        assertTrue(rejects { AdaptiveConfig(passMark = 1.5) })
        assertTrue(rejects { AdaptiveConfig(reviewPassMark = -0.1) })
        assertTrue(rejects { AdaptiveConfig(fillShares = emptyList()) })
        assertTrue(rejects { AdaptiveConfig(fillShares = listOf(1.5f)) })
        assertTrue(rejects { AdaptiveConfig(ayahsPerSession = 0) })
        assertTrue(rejects { AdaptiveConfig(reviewGapsDays = emptyList()) })
        assertTrue(rejects { AdaptiveConfig(reviewGapsDays = listOf(0)) })
        assertTrue(rejects { AdaptiveConfig(repairThreshold = 0.0) })
    }

    @Test
    fun `a passage refuses ayat it cannot work with`() {
        fun rejects(build: () -> PassageState) =
            runCatching(build).exceptionOrNull() is IllegalArgumentException

        assertTrue(rejects { PassageState("x", 112, emptyList()) })
        assertTrue(rejects { PassageState("x", 112, listOf(3, 1)) })
        assertTrue(rejects { PassageState("x", 112, listOf(1, 1)) })
        assertTrue(rejects { PassageState("x", 112, listOf(5), cursor = 1) })
    }
}
