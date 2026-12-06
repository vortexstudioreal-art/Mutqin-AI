package com.mutqin.salah

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mutqin.core.salah.Prayer

/**
 * "It is time to pray", as an in-app moment rather than a notification.
 *
 * A prayer time is a known instant, but *how* to tell the learner depends on
 * what they are doing at that instant. A notification is right for a phone in a
 * pocket; it is noise on a phone that is already open, where a frosted card can
 * say the same thing without pulling down the shade and interrupting what they
 * were reading.
 *
 * This object is the one place the two paths meet. [foreground] is published by
 * the activity, the alarm receiver uses it to choose notification vs. prompt,
 * and the app's minute ticker uses [prompt] to raise the card at the prayer's
 * actual start rather than at the five-minute reminder.
 */
object SalahMoment {

    /** True while an activity is started (visible, even if partly covered). */
    @Volatile
    var foreground: Boolean = false

    /** The prompt currently on screen, or null. Compose-observable. */
    var prompt by mutableStateOf<SalahPrompt?>(null)
        private set

    /**
     * Prompts already answered, keyed `date:prayer`.
     *
     * In memory only: a killed process may show a prompt once more, which is a
     * far smaller annoyance than a saved "dismissed" that hides the next day's
     * Fajr because the key happened to match.
     */
    private val seen = mutableSetOf<String>()

    /** Whether the learner has not yet answered this prayer's prompt today. */
    fun shouldPrompt(key: String): Boolean = key !in seen

    fun show(prompt: SalahPrompt) {
        if (prompt.key in seen) return
        this.prompt = prompt
    }

    /** Mark the shown prompt answered and take it off screen. */
    fun dismiss() {
        prompt?.let { seen += it.key }
        prompt = null
    }
}

/**
 * One raised prompt.
 *
 * @param minutesLate whole minutes since the prayer began; used for the wording
 *   so a card raised by the minute ticker never claims the adhan just sounded
 *   when it is twenty minutes old.
 */
data class SalahPrompt(
    val prayer: Prayer,
    val dateKey: String,
    val startHour: Double,
    val endHour: Double,
    val minutesLate: Int,
    /** Set for a learner-added prayer, which has no [Prayer] enum value. */
    val customName: String? = null,
    val customKey: String? = null,
) {
    val label: String get() = customName ?: prayer.label

    val key: String get() = customKey ?: "$dateKey:${prayer.name}"
}
