package com.mutqin.core.recite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The engine policy, which used to be a three-way choice.
 *
 * Mutqin AI is the only engine now. Keeping the resolution explicit means a
 * missing model refuses rather than quietly substituting a recogniser that
 * cannot hear Arabic — the failure that produced confident wrong grades.
 */
class SpeechEngineTest {

    @Test
    fun `the engine resolves only when its model is installed`() {
        assertNull(resolveEngine(modelInstalled = false))
        assertEquals(RecognitionEngine.Mutqin_AI, resolveEngine(modelInstalled = true))
    }

    @Test
    fun `Mutqin ai is the only engine the app ships`() {
        assertEquals(1, RecognitionEngine.entries.size)
        assertEquals(RecognitionEngine.Mutqin_AI, RecognitionEngine.DEFAULT)
    }
}
