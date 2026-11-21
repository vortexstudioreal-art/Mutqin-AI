/**
 * The shared-session rules for live recitation, before there is a transport.
 *
 * ## Why this exists now
 *
 * Live recitation is a two-phone feature: one learner recites, the teacher (and
 * the rest of the circle) follows the same ayah in step. The socket, the audio and
 * the UI are platform work that comes later, but the part that decides *who may
 * move the page* and *what a session looks like* is a domain rule — and it is the
 * part most likely to be written twice and disagree.
 *
 * A session is deliberately small: a place in the mushaf, one reciter, and a
 * list of participants with a role. Hand-raising, audio and presence will hang
 * off these fields rather than replace them.
 */
package com.mutqin.core.live

import kotlinx.serialization.Serializable

/** What a participant may do in a live session. */
@Serializable
enum class LiveRole(val label: String) {
    /** The one whose voice is being followed. */
    RECITER("Reciter"),

    /** Following along, may not move anyone else's page. */
    LISTENER("Listener"),

    /** The circle's teacher: may move the page for the reciter. */
    TEACHER("Teacher"),
}

@Serializable
data class LiveParticipant(
    val userId: String,
    val displayName: String,
    val role: LiveRole,
)

/**
 * One live sitting.
 *
 * [surahId] and [ayah] are real mushaf coordinates, the same pair a goal or a
 * result uses, so the reader can be pointed at them directly. [startedAt] empty
 * means the session has not begun; [endedAt] set means it is over and nothing
 * may move it again.
 */
@Serializable
data class LiveRecitation(
    val id: String = "",
    val halaqahId: String = "",
    val surahId: Int = 1,
    val ayah: Int = 1,
    val reciterId: String = "",
    val participants: List<LiveParticipant> = emptyList(),
    /** ISO instant; empty until the teacher starts it. */
    val startedAt: String = "",
    val endedAt: String? = null,
) {
    val isLive: Boolean get() = startedAt.isNotEmpty() && endedAt == null

    fun roleOf(userId: String): LiveRole? =
        participants.firstOrNull { it.userId == userId }?.role

    /**
     * Who can move the page.
     *
     * The reciter moves their own place; a teacher may move it for them. Nobody
     * else can, which is what stops a listener scrolling the reciter off the ayah
     * being graded.
     */
    fun canDrive(userId: String): Boolean = when (roleOf(userId)) {
        LiveRole.RECITER, LiveRole.TEACHER -> true
        LiveRole.LISTENER, null -> false
    }

    /** Add or update a participant. A rejoin keeps the newer role. */
    fun join(participant: LiveParticipant): LiveRecitation {
        val next = participants.filterNot { it.userId == participant.userId } + participant
        return copy(participants = next)
    }

    fun leave(userId: String): LiveRecitation =
        copy(participants = participants.filterNot { it.userId == userId })

    /**
     * Move to an ayah, or null when this person may not.
     *
     * Null rather than an exception: a stale tap from a phone that has not yet
     * received the newest state is a normal race, not a bug to crash on.
     */
    fun moveTo(surahId: Int, ayah: Int, by: String): LiveRecitation? {
        if (!isLive || !canDrive(by)) return null
        if (surahId < 1 || ayah < 1) return null
        return copy(surahId = surahId, ayah = ayah)
    }

    fun end(at: String): LiveRecitation =
        if (endedAt != null) this else copy(endedAt = at)
}
