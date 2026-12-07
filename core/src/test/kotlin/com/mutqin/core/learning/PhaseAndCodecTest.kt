package com.mutqin.core.learning

import com.mutqin.core.hifz.FocusStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The adaptive ladder's named phases, and the passage codec that keeps its memory
 * across a restart. These pin the two things a screen can get wrong on its own:
 * which phase to label, and whether the saved state came back intact.
 */
class PhaseAndCodecTest {

    private val config = AdaptiveConfig()
    private val now = 1_700_000_000_000L

    private fun passage(
        cursor: Int = 0,
        stage: FocusStage = FocusStage.LISTEN,
        weakness: Map<Int, Double> = emptyMap(),
        completed: Boolean = false,
        reviews: Int = 0,
        dueDay: Long? = null,
        wordWeakness: Map<Int, Map<Int, Double>> = emptyMap(),
        failedAttempts: Int = 0,
    ) = PassageState(
        passageId = "2:1-4",
        surahId = 2,
        verses = listOf(1, 2, 3, 4),
        cursor = cursor,
        stage = stage,
        weakness = weakness,
        completed = completed,
        reviews = reviews,
        reviewDueDay = dueDay,
        wordWeakness = wordWeakness,
        failedAttempts = failedAttempts,
    )

    @Test
    fun `an untouched passage is on the first rung`() {
        assertEquals(LearningPhase.LISTEN, phaseOf(passage(), config, now))
    }

    @Test
    fun `the ladder stages map to their named phases`() {
        assertEquals(
            LearningPhase.ECHO,
            phaseOf(passage(stage = FocusStage.ECHO), config, now),
        )
        assertEquals(
            LearningPhase.GUIDED_RECALL,
            phaseOf(passage(stage = FocusStage.FILL), config, now),
        )
        assertEquals(
            LearningPhase.INDEPENDENT_RECALL,
            phaseOf(passage(stage = FocusStage.RECALL), config, now),
        )
    }

    @Test
    fun `a weak credited ayah asks for repair between ayat`() {
        val state = passage(cursor = 2, weakness = mapOf(1 to config.repairThreshold))
        assertEquals(LearningPhase.REPAIR, phaseOf(state, config, now))
    }

    @Test
    fun `the ayah being learned now is not repaired mid-rung`() {
        // Weakness on the current ayah with the ladder already past Listen is
        // handled by Repeat, not by a detour, so the phase must not say Repair.
        val state = passage(
            cursor = 1,
            stage = FocusStage.FILL,
            weakness = mapOf(2 to config.repairThreshold + 1.0),
        )
        assertEquals(LearningPhase.GUIDED_RECALL, phaseOf(state, config, now))
    }

    @Test
    fun `a completed passage that is not due is held in mastery`() {
        val state = passage(completed = true, reviews = 1, dueDay = dayOf(now) + 3)
        assertEquals(LearningPhase.MASTERY, phaseOf(state, config, now))
    }

    @Test
    fun `a completed passage that is due asks for spaced review`() {
        val due = passage(completed = true, reviews = 1, dueDay = dayOf(now))
        assertEquals(LearningPhase.SPACED_REVIEW, phaseOf(due, config, now))

        val neverScheduled = passage(completed = true, reviews = 0, dueDay = null)
        assertEquals(LearningPhase.SPACED_REVIEW, phaseOf(neverScheduled, config, now))
    }

    @Test
    fun `a passage round-trips through the codec`() {
        val original = passage(
            cursor = 2,
            stage = FocusStage.FILL,
            weakness = mapOf(1 to 1.4, 2 to 0.2),
            wordWeakness = mapOf(1 to mapOf(0 to 1.2, 3 to 0.6)),
        ).copy(
            fillStep = 1,
            accuracy = 0.75,
            failedAttempts = 1,
            reviews = 2,
            reviewDueDay = 20_123,
            sessionStartedAt = 1_700_000_001_000L,
            ayahsInSession = 2,
            lastEventAt = 1_700_000_002_000L,
        )

        val decoded = decodePassage(original.encode())
        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun `an empty passage state also round-trips`() {
        val empty = passage()
        assertEquals(empty, decodePassage(empty.encode()))
    }

    @Test
    fun `the codec refuses what it cannot trust`() {
        assertNull(decodePassage(null))
        assertNull(decodePassage(""))
        assertNull(decodePassage("v=2\nid=2:1-4\nsurah=2\nverses=1,2\n"))
        // No verses: the state's own invariant rejects it, and the codec must
        // not repair it by guessing.
        assertNull(decodePassage("v=1\nid=2:1-4\nsurah=2\nverses=\n"))
        // A cursor past the end of the passage is corruption, not a position.
        assertNull(
            decodePassage(
                "v=1\nid=2:1-4\nsurah=2\nverses=1,2\ncursor=9\nstage=LISTEN\n",
            ),
        )
    }

    @Test
    fun `an unreadable field drops only itself`() {
        val raw = "v=1\nid=2:1-4\nsurah=2\nverses=1,2\ncursor=x\nstage=NOPE\n" +
            "weak=1:1.5,broken,2:oops\nwords=1:0:1.0,bad\n"
        val decoded = decodePassage(raw)
        assertNotNull(decoded)
        assertEquals(0, decoded!!.cursor)
        assertEquals(FocusStage.LISTEN, decoded.stage)
        assertEquals(mapOf(1 to 1.5), decoded.weakness)
        assertEquals(mapOf(1 to mapOf(0 to 1.0)), decoded.wordWeakness)
    }

    @Test
    fun `a clean pass decays the ayah instead of erasing the memory`() {
        val before = passage(
            cursor = 1,
            weakness = mapOf(0 to 1.0),
            wordWeakness = mapOf(0 to mapOf(2 to 0.8)),
            failedAttempts = 2,
        )
        val after = before.afterPass(0, config)
        assertEquals(0, after.failedAttempts)
        assertEquals(1.0 - config.weaknessDecayPerPass, after.weaknessOf(0), 1e-9)
        assertEquals(0.8, after.wordWeaknessOf(0, 2), 1e-9)
    }

    @Test
    fun `a clean pass on an unmarked ayah changes nothing but the miss count`() {
        val after = passage(cursor = 1, failedAttempts = 1).afterPass(0, config)
        assertEquals(0, after.failedAttempts)
        assertEquals(emptyMap<Int, Double>(), after.weakness)
    }
}
