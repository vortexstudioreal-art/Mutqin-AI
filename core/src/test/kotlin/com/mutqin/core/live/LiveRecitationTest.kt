package com.mutqin.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveRecitationTest {

    private val reciter = LiveParticipant("u1", "Amina", LiveRole.RECITER)
    private val listener = LiveParticipant("u2", "Yusuf", LiveRole.LISTENER)
    private val teacher = LiveParticipant("u3", "Ustadh", LiveRole.TEACHER)

    private fun live() = LiveRecitation(
        id = "s1",
        halaqahId = "h1",
        startedAt = "2026-11-21T09:00:00Z",
    ).join(reciter).join(listener).join(teacher)

    @Test
    fun `a session is live only between start and end`() {
        assertFalse(LiveRecitation().isLive)
        val running = live()
        assertTrue(running.isLive)
        assertFalse(running.end("2026-11-21T09:30:00Z").isLive)
    }

    @Test
    fun `the reciter and the teacher move the page, the listener cannot`() {
        val running = live()
        assertEquals(10, running.moveTo(18, 10, by = "u1")?.ayah)
        assertEquals(11, running.moveTo(18, 11, by = "u3")?.ayah)
        assertNull(running.moveTo(18, 12, by = "u2"))
        assertNull(LiveRecitation(startedAt = "now").moveTo(1, 1, by = "u1"))
    }

    @Test
    fun `a rejoin replaces the older role`() {
        val updated = live().join(listener.copy(role = LiveRole.RECITER))
        assertEquals(LiveRole.RECITER, updated.roleOf("u2"))
        assertEquals(3, updated.participants.size)
    }

    @Test
    fun `leaving removes the participant and their permission`() {
        val left = live().leave("u2")
        assertNull(left.roleOf("u2"))
        assertFalse(left.canDrive("u2"))
        assertEquals(2, left.participants.size)
    }

    @Test
    fun `ending twice keeps the first end time`() {
        val ended = live().end("first").end("second")
        assertEquals("first", ended.endedAt)
    }
}
