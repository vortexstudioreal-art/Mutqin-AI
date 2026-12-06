package com.mutqin.core.azkar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AzkarTest {

    private fun entry(id: String, group: String = "", key: String = id) = AzkarEntry(
        id = id,
        group = group,
        kind = AzkarKind.DUA,
        title = "Dua $id",
        arabic = "دعاء",
        meaning = "A supplication.",
        source = "Sahih al-Bukhari",
        contentKey = key,
    )

    @Test
    fun `saving without a group lands in the default group`() {
        val book = AzkarBook().add(entry("a", group = "  "))
        assertEquals(listOf(DEFAULT_AZKAR_GROUP), book.groups)
        assertEquals(1, book.inGroup(DEFAULT_AZKAR_GROUP).size)
    }

    @Test
    fun `the same passage cannot be saved twice into one group`() {
        val once = AzkarBook().add(entry("a", "Morning", key = "ayah:2:255"))
        val twice = once.add(entry("b", "Morning", key = "ayah:2:255"))
        assertEquals(once, twice)
    }

    @Test
    fun `the same passage can live in two groups and be removed one at a time`() {
        val book = AzkarBook()
            .add(entry("a", "Morning", key = "ayah:2:255"))
            .add(entry("b", "Before a lesson", key = "ayah:2:255"))
        assertEquals(2, book.groups.size)

        val after = book.remove("a")
        assertEquals(listOf("Before a lesson"), after.groups)
        assertFalse(after.entries.any { it.id == "a" })
        assertTrue(after.entries.any { it.id == "b" })
    }

    @Test
    fun `removing the last entry removes its heading`() {
        val book = AzkarBook().add(entry("a", "Evening")).remove("a")
        assertTrue(book.entries.isEmpty())
        assertTrue(book.groups.isEmpty())
    }
}
