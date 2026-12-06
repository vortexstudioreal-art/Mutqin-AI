package com.mutqin.core.memmu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemmuTest {

    @Test
    fun `a feeling reaches the verses about hardship`() {
        val reply = Memmu.answer("I am going through a hard time")
        assertTrue(reply.passages.isNotEmpty())
        assertTrue(reply.text.startsWith("On"))
        assertTrue(reply.text.contains("Reference:"))
        assertTrue(reply.passages.any { it.arabic != null })
        assertTrue(reply.passages.all { it.reference.isNotBlank() })
        // The answer explains how to read what it returned, not just cites it.
        assertTrue(reply.explanation.length > 40)
        assertTrue(reply.explanation.contains("Nothing here is my own wording"))
    }

    @Test
    fun `a dua question answers with a supplication and a hadith`() {
        val reply = Memmu.answer("A dua for anxiety")
        assertTrue(reply.passages.isNotEmpty())
        assertTrue(reply.passages.size <= 3)
        assertTrue(reply.passages.any { it.arabic != null })
        assertTrue(reply.explanation.isNotBlank())
        assertTrue(reply.related.size <= 3)
        assertTrue(reply.related.none { it in reply.passages.map { p -> p.topic } })
    }

    @Test
    fun `a bare reference returns that exact ayah`() {
        val reply = Memmu.answer("2:255")
        assertEquals(1, reply.passages.size)
        val passage = reply.passages.single()
        assertEquals(2, passage.surahId)
        assertEquals(255, passage.ayah)
        assertTrue(passage.reference.startsWith("Qur'an "))
        assertTrue(passage.reference.endsWith("2:255"))
        assertNotNull(passage.arabic)
    }

    @Test
    fun `surah and ayah written as words works too`() {
        val reply = Memmu.answer("what is surah 18 ayah 10")
        assertEquals(18, reply.passages.single().surahId)
        assertEquals(10, reply.passages.single().ayah)
    }

    @Test
    fun `naming a surah describes it and shows the first ayah`() {
        val reply = Memmu.answer("how many ayat in surah al-kahf")
        assertTrue(reply.text.contains("18"))
        assertTrue(reply.passages.single().reference.endsWith("18:1"))
    }

    @Test
    fun `something the app does not hold is refused rather than guessed`() {
        val reply = Memmu.answer("quantum chromodynamics Lagrangian density")
        assertTrue(reply.passages.isEmpty())
        assertTrue(reply.text.contains("could not find"))
    }

    @Test
    fun `greetings and capability questions do not search`() {
        assertTrue(Memmu.answer("salam").text.contains("Wa alaykum"))
        assertTrue(Memmu.answer("what can you do").passages.isEmpty())
        assertFalse(Memmu.answer("").text.isBlank())
    }
}
