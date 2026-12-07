package com.mutqin.core.learning

import com.mutqin.core.hifz.FocusStage
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Mastery tiers, the repair reset, and the word-level heatmap.
 *
 * These are the adaptive engine's later phases: the ladder already decides what
 * happens in one attempt, and these say how secure the passage is afterwards,
 * where inside an ayah the trouble sits, and when a repair has actually been
 * bought by the misses that caused it.
 */
class MasteryTest {

    private val config = AdaptiveConfig()

    private fun passage(
        completed: Boolean = true,
        reviews: Int = 1,
        accuracy: Double? = 1.0,
    ) = PassageState(
        passageId = "1:1-2",
        surahId = 1,
        verses = listOf(1, 2),
        accuracy = accuracy,
        reviews = reviews,
        reviewDueDay = 100L,
        completed = completed,
    )

    @Test
    fun `a passage still on the ladder is learning`() {
        assertEquals(MasteryTier.LEARNING, masteryTier(passage(completed = false), config))
    }

    @Test
    fun `a fresh completion is consolidating, not mastered`() {
        assertEquals(MasteryTier.CONSOLIDATING, masteryTier(passage(reviews = 1), config))
        assertEquals(MasteryTier.CONSOLIDATING, masteryTier(passage(reviews = 2), config))
    }

    @Test
    fun `reviews raise the tier to its configurable ceilings`() {
        assertEquals(MasteryTier.MASTERED, masteryTier(passage(reviews = 3), config))
        assertEquals(MasteryTier.LONG_TERM, masteryTier(passage(reviews = 5), config))

        val strict = config.copy(masteredReviews = 6, longTermReviews = 9)
        assertEquals(MasteryTier.CONSOLIDATING, masteryTier(passage(reviews = 5), strict))
        assertEquals(MasteryTier.MASTERED, masteryTier(passage(reviews = 6), strict))
    }

    @Test
    fun `a failed review drops a long-held passage back to learning`() {
        assertEquals(
            MasteryTier.LEARNING,
            masteryTier(passage(reviews = 6, accuracy = 0.4), config),
        )
    }

    @Test
    fun `repair clears the misses that caused it and the ayah's penalty`() {
        val state = PassageState(
            passageId = "1:1-2",
            surahId = 1,
            verses = listOf(1, 2),
            cursor = 1,
            stage = FocusStage.FILL,
            failedAttempts = 2,
            weakness = mapOf(1 to 1.2, 2 to 2.0),
        )

        val repaired = state.afterRepair()

        assertEquals(0, repaired.failedAttempts)
        // The ayah being repaired is forgiven; the older one keeps its weakness.
        assertEquals(0.0, repaired.weaknessOf(2), 1e-9)
        assertEquals(1.2, repaired.weaknessOf(1), 1e-9)
    }

    @Test
    fun `one miss after a repair does not send the learner straight back`() {
        var state = PassageState(
            passageId = "1:1-2",
            surahId = 1,
            verses = listOf(1, 2),
        )

        // Two misses earn a repair.
        repeat(2) { i ->
            state = advance(
                state,
                LearningEvent.AyahRecited(1, 0.4, 1_000L + i),
                config,
            ).state
        }
        assertEquals(2, state.failedAttempts)

        state = state.afterRepair()
        val after = advance(
            state,
            LearningEvent.AyahRecited(1, 0.5, 1_100L),
            config,
        )

        assertEquals(1, after.state.failedAttempts)
        assertEquals(NextAction.Repeat(1, RepeatReason.BELOW_PASS_MARK), after.action)
    }

    @Test
    fun `a word error marks the word cold to hot and the ayah by a share`() {
        val state = PassageState("1:1-2", 1, listOf(1, 2))
        val outcome = advance(
            state,
            LearningEvent.WordError(ayah = 2, word = 3, at = 1_000L),
            config,
        )

        assertEquals(0.6, outcome.state.wordWeaknessOf(2, 3), 1e-9)
        assertEquals(0.3, outcome.state.weaknessOf(2), 1e-9)
        assertEquals(0.0, outcome.state.wordWeaknessOf(2, 0), 1e-9)
    }

    @Test
    fun `the heatmap normalises word weakness against the config`() {
        val state = PassageState(
            passageId = "1:1-2",
            surahId = 1,
            verses = listOf(1, 2),
            wordWeakness = mapOf(2 to mapOf(1 to 0.5, 3 to 2.0)),
        )

        val heat = state.wordHeat(ayah = 2, words = 5, config = config)

        assertEquals(5, heat.size)
        assertEquals(0.0, heat[0], 1e-9)
        assertEquals(0.5, heat[1], 1e-9)
        assertEquals(1.0, heat[3], 1e-9)
        assertEquals(0.0, heat[4], 1e-9)
    }

    @Test
    fun `a word error outside the passage is ignored`() {
        val state = PassageState("1:1-2", 1, listOf(1, 2))
        val outcome = advance(state, LearningEvent.WordError(ayah = 7, word = 0, at = 1L), config)

        assertEquals(emptyMap<Int, Map<Int, Double>>(), outcome.state.wordWeakness)
    }

    @Test
    fun `fatigue is read from recent attempts, not from the clock`() {
        val now = 10_000_000L
        fun miss(at: Long) = LearningEvent.AyahRecited(1, 0.4, at)
        fun pass(at: Long) = LearningEvent.AyahRecited(1, 1.0, at)

        assertEquals(FatigueLevel.FRESH, fatigueOf(emptyList(), now, config))
        assertEquals(FatigueLevel.FRESH, fatigueOf(listOf(pass(now - 1), miss(now - 2)), now, config))

        assertEquals(
            FatigueLevel.TIRING,
            fatigueOf(listOf(miss(now - 1), miss(now - 2), miss(now - 3)), now, config),
        )

        val worn = (1..8).map { i -> if (i % 2 == 0) miss(now - i * 1_000L) else pass(now - i * 1_000L) }
        assertEquals(FatigueLevel.FATIGUED, fatigueOf(worn, now, config))
    }

    @Test
    fun `attempts from an earlier sitting do not count towards fatigue`() {
        val now = 10_000_000L
        val old = (1..8).map { i -> LearningEvent.AyahRecited(1, 0.3, now - config.fatigueWindowMillis - i) }
        assertEquals(FatigueLevel.FRESH, fatigueOf(old, now, config))
    }

    @Test
    fun `ungraded completions are not evidence of fatigue`() {
        val now = 10_000_000L
        val listens = (1..10).map { i -> LearningEvent.StageCompleted(1, null, now - i) }
        assertEquals(FatigueLevel.FRESH, fatigueOf(listens, now, config))
    }
}
