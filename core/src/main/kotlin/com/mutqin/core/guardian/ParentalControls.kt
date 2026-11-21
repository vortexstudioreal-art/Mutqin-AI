/**
 * Guardian controls: a PIN, a set of areas it locks, and a daily Quran cap.
 *
 * ## Why the model lives in `core`
 *
 * "Which screens may this child open" is a rule, not a screen. The answer has to
 * be the same on any platform and it has to be checkable without Android, so the
 * policy and the PIN arithmetic are here and the app only persists the blob and
 * draws the keypad.
 *
 * ## What the PIN actually protects
 *
 * A four-digit PIN is a speed bump, not a secret. It stops a child from turning
 * the restriction off in ten seconds of curiosity; it cannot stop an adult with
 * the phone and patience, and the code says so rather than implying otherwise.
 * The hash is salted and stretched so the stored value is not the PIN itself —
 * that is all the guarantee there is.
 *
 * Nothing here restricts *other* apps. Blocking another app needs Android's
 * usage-access / accessibility infrastructure and a foreground service, which is
 * a separate platform feature; this file is the part of parental control that is
 * the app's own business.
 */
package com.mutqin.core.guardian

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom

/** The parts of the app a guardian can put behind the PIN. */
@Serializable
enum class GuardedArea(val label: String, val detail: String) {
    HALAQAH(
        "Halaqa",
        "The circles tab: other people, shared sittings and recordings.",
    ),
    HADITH("Hadith", "The hadith browser."),
    DUAS("Duas", "The supplication collection."),
    TASBIH("Tasbih", "The dhikr counter."),
}

/**
 * The guardian's whole policy.
 *
 * [locked] only means anything once [hasPin] is true: a lock with no PIN would
 * be a screen nobody can open, including the guardian, so the check is explicit
 * rather than implied.
 */
@Serializable
data class ParentalControls(
    val pinSalt: String = "",
    val pinHash: String = "",
    val locked: Set<GuardedArea> = emptySet(),
    /** Daily Quran sitting allowed, in minutes. 0 means "no limit set". */
    val dailyQuranMinutes: Int = 0,
) {
    val hasPin: Boolean get() = pinSalt.isNotEmpty() && pinHash.isNotEmpty()

    /** True when [area] is behind the PIN right now. */
    fun isLocked(area: GuardedArea): Boolean = hasPin && area in locked

    /** True when [pin] is the guardian's PIN. */
    fun verify(pin: String): Boolean = hasPin && GuardianPin.verify(pin, pinSalt, pinHash)

    /** Set or replace the PIN, keeping the current locks. */
    fun withPin(pin: String, salt: String = GuardianPin.newSalt()): ParentalControls {
        require(GuardianPin.isValid(pin)) { "A guardian PIN is four digits." }
        return copy(pinSalt = salt, pinHash = GuardianPin.hash(pin, salt))
    }

    /** Forget the PIN and every lock that depended on it. */
    fun withoutPin(): ParentalControls =
        copy(pinSalt = "", pinHash = "", locked = emptySet())

    fun withLock(area: GuardedArea, locked: Boolean): ParentalControls =
        copy(locked = if (locked) this.locked + area else this.locked - area)

    fun withDailyQuranMinutes(minutes: Int): ParentalControls =
        copy(dailyQuranMinutes = minutes.coerceIn(0, MAX_DAILY_MINUTES))

    /** "45 minutes a day", or null when no cap is set. */
    fun dailyLimitLabel(): String? {
        if (dailyQuranMinutes <= 0) return null
        val hours = dailyQuranMinutes / 60
        val minutes = dailyQuranMinutes % 60
        val hourLabel = if (hours == 1) "1 hour" else "$hours hours"
        val minuteLabel = if (minutes == 1) "1 minute" else "$minutes minutes"
        return when {
            hours == 0 -> "$minuteLabel a day"
            minutes == 0 -> "$hourLabel a day"
            else -> "$hourLabel $minutes m a day"
        }
    }

    companion object {
        const val MAX_DAILY_MINUTES = 12 * 60
    }
}

/**
 * Salted, stretched SHA-256 for a four-digit PIN.
 *
 * Iterated SHA-256 rather than PBKDF2 because `PBKDF2WithHmacSHA256` only exists
 * from Android 8 on and this app supports 7, and because a device-local PIN must
 * hash identically on every phone without a provider lookup. The iteration count
 * is a speed bump on top of a four-digit secret; it is not claimed to be more.
 */
object GuardianPin {
    const val LENGTH = 4
    private const val ITERATIONS = 60_000

    fun isValid(pin: String): Boolean = pin.length == LENGTH && pin.all(Char::isDigit)

    /** A fresh random salt, as hex. */
    fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return hex(bytes)
    }

    fun hash(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var block = "$salt:$pin".toByteArray(Charsets.UTF_8)
        repeat(ITERATIONS) { block = digest.digest(block) }
        return hex(block)
    }

    /** Constant-time comparison, so a wrong PIN cannot be timed digit by digit. */
    fun verify(pin: String, salt: String, expected: String): Boolean {
        if (!isValid(pin) || expected.isEmpty()) return false
        val actual = hash(pin, salt).toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(actual, expected.toByteArray(Charsets.UTF_8))
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }
}

private val guardianJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun encodeParentalControls(controls: ParentalControls): String =
    guardianJson.encodeToString(controls)

/** Read the policy; an unreadable blob is "no PIN, nothing locked", never a crash. */
fun decodeParentalControls(raw: String?): ParentalControls {
    if (raw.isNullOrBlank()) return ParentalControls()
    return runCatching { guardianJson.decodeFromString<ParentalControls>(raw) }
        .getOrDefault(ParentalControls())
}
