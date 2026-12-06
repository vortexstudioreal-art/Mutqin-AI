/**
 * The learner's own azkar: a small, offline collection they build themselves.
 *
 * The app ships duas and the whole mushaf, but a learner keeps returning to a
 * handful of passages — a dua before a lesson, an ayah that steadies them. This
 * is the place to pin those, grouped by the moment they are reached for rather
 * than by where they came from.
 *
 * The rules are deliberately tiny, and they live here rather than in the screen:
 * an entry is identified by [AzkarEntry.id], a group is nothing but a name on an
 * entry, and removing the last entry of a group removes the group. No empty
 * groups are stored, so the collection can never show a heading with nothing
 * under it.
 */
package com.mutqin.core.azkar

/** What kind of passage was saved, so the card can label it honestly. */
enum class AzkarKind(val label: String) {
    DUA("Dua"),
    AYAH("Ayah"),
    HADITH("Hadith"),
    DHIKR("Dhikr"),
}

/**
 * One saved passage.
 *
 * [arabic] is the original wording; [meaning] is the English that sits under it.
 * [source] is the checkable reference — a surah and ayah, or the collection and
 * narrator. [contentKey] is stable for the thing saved (for example `dua:EASE`
 * or `ayah:2:255`) so adding the same passage twice is a no-op instead of a
 * duplicate, while [id] keeps two saves of the same passage in different groups
 * independent.
 */
data class AzkarEntry(
    val id: String,
    val group: String,
    val kind: AzkarKind,
    val title: String,
    val arabic: String,
    val meaning: String,
    val source: String,
    val contentKey: String = "",
)

/** The whole saved collection. Immutable, so a screen can observe one value. */
data class AzkarBook(val entries: List<AzkarEntry> = emptyList()) {

    /** Group names in the order their first entry was saved. */
    val groups: List<String>
        get() = entries.map { it.group }.distinct()

    fun inGroup(group: String): List<AzkarEntry> = entries.filter { it.group == group }

    fun contains(contentKey: String, group: String): Boolean =
        entries.any { it.contentKey == contentKey && it.group == group }
}

/** The group used when a learner saves without naming one. */
const val DEFAULT_AZKAR_GROUP = "My Bookmarks"

/**
 * The reserved group whose entries are counted on the Tasbih.
 *
 * Saving a dua "to the tasbih" is not a second collection: it is the same
 * passage, filed under a group the counter reads. That keeps one source of
 * truth, lets the learner remove it from Bookmarks like anything else, and
 * means the tasbih can hold any dua the app ships — or any ayah they saved.
 */
const val TASBIH_GROUP = "Tasbih"

/**
 * Add [entry], replacing any entry with the same [AzkarEntry.id].
 *
 * Adding the same passage to the same group twice is refused: the caller gets
 * the same book back, which is what lets the UI say "already saved" without
 * keeping a second copy of the rules.
 */
fun AzkarBook.add(entry: AzkarEntry): AzkarBook {
    val group = entry.group.trim().ifEmpty { DEFAULT_AZKAR_GROUP }
    val next = entry.copy(group = group)
    if (next.contentKey.isNotBlank() && contains(next.contentKey, group)) return this
    if (entries.any { it.id == next.id }) {
        return AzkarBook(entries.map { if (it.id == next.id) next else it })
    }
    return AzkarBook(entries + next)
}

/** Remove one saved entry. Its group disappears with its last entry. */
fun AzkarBook.remove(id: String): AzkarBook =
    AzkarBook(entries.filterNot { it.id == id })

/** Every entry across every group, in save order. */
fun AzkarBook.all(): List<AzkarEntry> = entries
