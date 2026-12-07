package com.mutqin.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mutqin.core.ajr.AjrLedger
import com.mutqin.core.azkar.AzkarBook
import com.mutqin.core.azkar.AzkarEntry
import com.mutqin.core.azkar.AzkarKind
import com.mutqin.core.azkar.DEFAULT_AZKAR_GROUP
import com.mutqin.core.azkar.add
import com.mutqin.core.azkar.remove
import com.mutqin.core.ajr.AyahCredit
import com.mutqin.core.ajr.ExtraCredit
import com.mutqin.core.ajr.ExtraKind
import com.mutqin.core.ajr.LessonAward
import com.mutqin.core.ajr.lessonAward
import com.mutqin.core.ajr.weekEnd
import com.mutqin.core.ajr.weekStart
import com.mutqin.core.goal.QuranGoal
import com.mutqin.core.goal.decodeGoals
import com.mutqin.core.goal.encodeGoals
import com.mutqin.core.goal.recordGoalProgress
import com.mutqin.core.guardian.ParentalControls
import com.mutqin.core.guardian.decodeParentalControls
import com.mutqin.core.guardian.encodeParentalControls
import com.mutqin.core.hifz.HifzBlockId
import com.mutqin.core.hifz.HifzPlanState
import com.mutqin.core.hifz.HifzPracticeSession
import com.mutqin.core.hifz.createDefaultHifzPlan
import com.mutqin.core.hifz.localDateKey
import com.mutqin.core.hifz.parseHifzPlan
import com.mutqin.core.hifz.recordHifzSession
import com.mutqin.core.hifz.setHifzBlockRange
import com.mutqin.core.hifz.toJson
import com.mutqin.core.learn.DEFAULT_DAILY_MINUTES
import com.mutqin.core.learn.DEFAULT_MINUTES_PER_AYAH
import com.mutqin.core.learn.LearningGoal
import com.mutqin.core.learn.LearningProfile
import com.mutqin.core.learn.LearningStyle
import com.mutqin.core.learn.SessionPace
import com.mutqin.core.learn.StudyGuide
import com.mutqin.core.learning.PassageState
import com.mutqin.core.learning.decodePassage
import com.mutqin.core.learning.encode
import com.mutqin.core.learn.dailyAyahEstimate
import com.mutqin.core.learn.learnedMinutesPerAyah
import com.mutqin.core.quran.MushafLayout
import com.mutqin.core.quran.MushafViewMode
import com.mutqin.core.quran.QuranTextSize
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.salah.PrayerMethod
import com.mutqin.core.salah.PrayerPlace
import com.mutqin.core.salah.PrayerWeek
import com.mutqin.core.settings.ThemeMode
import com.mutqin.goal.QuranGoalReminders
import com.mutqin.salah.SalahReminders
import com.mutqin.speech.MutqinModel
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * A prayer the learner added themselves — Nafil, Tahajjud, Duha, Witr.
 *
 * The five obligatory prayers come from the timetable; these are the extras a
 * learner keeps for themselves, so they carry their own clock time and two
 * independent switches: remind me, and show the Salah overlay while the app is
 * open. Both default on, because adding a prayer is already the intent to be
 * reminded of it.
 */
data class CustomPrayer(
    val id: String,
    val name: String,
    val hour: Int,
    val minute: Int,
    val remind: Boolean = true,
    val overlay: Boolean = true,
) {
    /** `04:30`, in the same 24-hour clock the timetable uses. */
    val clock: String get() = "%02d:%02d".format(hour, minute)

    val hourOfDay: Double get() = hour + minute / 60.0

    fun storage(): String =
        listOf(id, name, hour.toString(), minute.toString(), if (remind) "1" else "0", if (overlay) "1" else "0")
            .joinToString("|")

    companion object {
        fun parse(raw: String): CustomPrayer? {
            val parts = raw.split('|')
            if (parts.size < 4) return null
            return runCatching {
                CustomPrayer(
                    id = parts[0],
                    name = parts[1],
                    hour = parts[2].toInt().coerceIn(0, 23),
                    minute = parts[3].toInt().coerceIn(0, 59),
                    remind = parts.getOrNull(4) != "0",
                    overlay = parts.getOrNull(5) != "0",
                )
            }.getOrNull()
        }
    }
}

/**
 * Device-backed storage for user preferences and the hifz plan.
 *
 * Deliberately an **adapter**: `core` owns the rules and the persisted shapes
 * (`HifzPlanState`, `MushafViewMode`), this owns the Android mechanism. Swapping
 * SharedPreferences for DataStore or Room touches nothing in `core`.
 *
 * SharedPreferences rather than DataStore because it needs no new dependency and
 * this data is a handful of scalars plus one JSON blob — a Flow is not buying
 * anything here.
 */
class MutqinStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("mutqin.settings", Context.MODE_PRIVATE)

    /** A short name for the greeting. Empty strings fall back, never show blank. */
    var username: String
        get() = prefs.getString(KEY_USERNAME, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Seeker"
        set(value) = prefs.edit().putString(KEY_USERNAME, value.trim()).apply()

    // --- mushaf layout ---

    var viewMode: MushafViewMode
        get() = runCatching { MushafViewMode.valueOf(prefs.getString(KEY_VIEW_MODE, null) ?: "") }
            .getOrDefault(MushafViewMode.MUSHAF)
        set(value) = prefs.edit().putString(KEY_VIEW_MODE, value.name).apply()

    /**
     * Which printed page layout the pager follows.
     *
     * Separate from [viewMode]: one is "do I want cards or a page", this is
     * "whose page". A learner can want the Indo-Pak paging while reading the
     * stacked list.
     */
    var mushafLayout: MushafLayout
        get() = runCatching { MushafLayout.valueOf(prefs.getString(KEY_MUSHAF_LAYOUT, null) ?: "") }
            .getOrDefault(MushafLayout.MADANI)
        set(value) = prefs.edit().putString(KEY_MUSHAF_LAYOUT, value.name).apply()

    // --- tajweed colouring ---

    /**
     * Whether the reading area colours script-visible tajweed rules.
     *
     * Off by default: a coloured mushaf is a study mode, and a learner should
     * opt into it rather than meet a page that looks different from the one on
     * their shelf.
     */
    var tajweed: Boolean
        get() = prefs.getBoolean(KEY_TAJWEED, false)
        set(value) = prefs.edit().putBoolean(KEY_TAJWEED, value).apply()

    // --- Quran text size ---

    /**
     * One text size for the reader and the Halaqa recite page.
     *
     * Deliberately not per screen: a learner who needs larger type needs it on
     * both, and two settings would drift the moment one screen was changed.
     */
    var quranTextSize: QuranTextSize
        get() = runCatching {
            QuranTextSize.valueOf(prefs.getString(KEY_QURAN_TEXT_SIZE, null) ?: "")
        }.getOrDefault(QuranTextSize.NORMAL)
        set(value) = prefs.edit().putString(KEY_QURAN_TEXT_SIZE, value.name).apply()

    // --- bookmarks: ayat the learner marked for revision ---

    /**
     * Bookmarked ayat, as `surahId:ayahNumber` keys.
     *
     * Stored as a set of strings rather than a map because a bookmark carries no
     * other data, and it keeps the whole thing one atomic write.
     */
    val bookmarks: Set<String>
        get() = prefs.getStringSet(KEY_BOOKMARKS, emptySet()).orEmpty()

    fun isBookmarked(surahId: Int, ayah: Int): Boolean = "$surahId:$ayah" in bookmarks

    fun toggleBookmark(surahId: Int, ayah: Int): Boolean {
        val key = "$surahId:$ayah"
        val next = bookmarks.toMutableSet()
        val added = if (!next.add(key)) {
            next.remove(key); false
        } else {
            true
        }
        prefs.edit().putStringSet(KEY_BOOKMARKS, next).apply()
        return added
    }

    // --- azkar: passages the learner saved themselves ---

    /**
     * The learner's own saved passages, grouped by the moment they reach for
     * them.
     *
     * One JSON blob rather than a key per group: a group is just a name, so the
     * whole collection moves and is written atomically, and an install that
     * deletes its last entry in a group cannot leave a stray heading behind.
     */
    var azkar: AzkarBook
        get() = decodeAzkar(prefs.getString(KEY_AZKAR, null))
        set(value) = prefs.edit().putString(KEY_AZKAR, encodeAzkar(value)).apply()

    // --- hifz plan ---

    /**
     * The persisted plan, or a fresh default plan on first run.
     *
     * @param surahs used to build the default and to validate ranges, so a plan
     *   written by an older build (more surahs) does not crash a newer one.
     */
    fun plan(surahs: List<Surah> = bundledSurahs): HifzPlanState =
        parseHifzPlan(prefs.getString(KEY_PLAN, null), surahs.map { it.rangeInfo() })
            .takeIf { it.ranges.isNotEmpty() }
            ?: createDefaultHifzPlan(surahs.map { it.rangeInfo() })

    fun savePlan(state: HifzPlanState) {
        prefs.edit().putString(KEY_PLAN, state.toJson()).apply()
    }

    /**
     * The adaptive engine's memory of the passage worked on last.
     *
     * One slot, not a table: the learner opens one lesson at a time, and the
     * stored passage carries its own id so a lesson for a different group starts
     * clean rather than inheriting another passage's weaknesses. The shape is
     * `core.learning`'s — see `encode`/`decodePassage` — so this class only
     * moves the text.
     */
    var passageState: PassageState?
        get() = decodePassage(prefs.getString(KEY_PASSAGE, null))
        set(value) = prefs.edit().putString(KEY_PASSAGE, value?.encode()).apply()

    /** Device-local day key, kept here so callers never format dates themselves. */
    fun today(): String = localDateKey()

    // --- ajr: points, streak, weekly total ---

    /**
     * Every ayah the learner has been credited for, as `date|surah|ayah` lines.
     *
     * A line per credit rather than a running total, because a total cannot be
     * re-derived: "12,340 Ajr" is unauditable, while twelve hundred credits can
     * be asked whether the streak is real or the week's figure is right. The
     * list is trimmed on write to [AjrLedger.KEEP_DAYS], so it stays bounded.
     */
    var ajrLedger: AjrLedger
        get() = AjrLedger(
            credits = parseCredits(prefs.getString(KEY_AJR, null)),
            extras = parseExtras(prefs.getString(KEY_AJR_EXTRAS, null)),
        )
        set(value) = prefs.edit()
            .putString(
                KEY_AJR,
                value.credits.joinToString("\n") { credit ->
                    // `date|surah|ayah`, with `|r` marking a recall pass. Old
                    // lines have three fields and read back as memorisation,
                    // which is what they were.
                    buildString {
                        append(credit.date)
                        append('|')
                        append(credit.surahId)
                        append('|')
                        append(credit.ayah)
                        if (credit.recalled) append("|r")
                    }
                },
            )
            .putString(
                KEY_AJR_EXTRAS,
                value.extras.joinToString("\n") { extra ->
                    // `date|kind|ref|points`. The ref can contain any character
                    // except `|`; goal ids are UUIDs and lesson keys are built
                    // from numbers and a colon, so that holds.
                    "${extra.date}|${extra.kind.name}|${extra.ref}|${extra.points}"
                },
            )
            .apply()

    // --- Quran goals ---

    /**
     * The learner's own Quran goals, as one serialized list.
     *
     * A goal is a small record with a set of covered ayat, and the rules that
     * interpret it live in `core.goal`. Storing the domain shape means a new
     * field is a serializer default rather than a new preferences key.
     */
    var goals: List<QuranGoal>
        get() = decodeGoals(prefs.getString(KEY_GOALS, null))
        set(value) = prefs.edit().putString(KEY_GOALS, encodeGoals(value)).apply()

    // --- onboarding: goal, daily pace, learning style ---

    /**
     * The answers collected at onboarding.
     *
     * Stored as separate keys rather than one JSON blob: each is a single value,
     * and reading them independently means an unknown value in one (written by a
     * newer build) falls back on its own instead of discarding all three. The
     * legacy `learn.pace` bucket is read only to migrate installs that predate
     * the free-form daily time.
     */
    var profile: LearningProfile
        get() = LearningProfile(
            goal = LearningGoal.entries.firstOrNull { it.name == prefs.getString(KEY_GOAL, null) }
                ?: LearningGoal.SHORT_SURAHS,
            dailyMinutes = prefs.getInt(
                KEY_DAILY_MINUTES,
                SessionPace.minutesForName(prefs.getString(KEY_PACE, null)) ?: DEFAULT_DAILY_MINUTES,
            ),
            minutesPerAyah = prefs.getFloat(KEY_MINUTES_PER_AYAH, DEFAULT_MINUTES_PER_AYAH.toFloat())
                .toDouble(),
            style = LearningStyle.entries.firstOrNull { it.name == prefs.getString(KEY_STYLE, null) }
                ?: LearningStyle.DEEP_FOCUS,
            guide = StudyGuide.entries.firstOrNull { it.name == prefs.getString(KEY_GUIDE, null) }
                ?: StudyGuide.USTADH,
        )
        set(value) = prefs.edit()
            .putString(KEY_GOAL, value.goal.name)
            .putInt(KEY_DAILY_MINUTES, value.dailyMinutes)
            .putFloat(KEY_MINUTES_PER_AYAH, value.minutesPerAyah.toFloat())
            .putString(KEY_STYLE, value.style.name)
            .putString(KEY_GUIDE, value.guide.name)
            .apply()

    /**
     * False until onboarding is completed.
     *
     * Separate from [profile] on purpose: the profile always has a usable
     * default, so "never asked" and "answered with the defaults" would otherwise
     * look identical and onboarding would never show.
     */
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDED, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDED, value).apply()

    // --- salah ---

    /**
     * The cached timetable: seven days for one place.
     *
     * Stored as the domain value's own compact text rather than SharedPreferences
     * fields, so `core` stays the only place that knows the shape and a later
     * version can migrate the blob without touching this class.
     */
    var prayerWeek: PrayerWeek?
        get() = PrayerWeek.fromStorage(prefs.getString(KEY_PRAYER_WEEK, null))
        set(value) = prefs.edit().putString(KEY_PRAYER_WEEK, value?.toStorage()).apply()

    /**
     * Which calculation convention the timetable uses.
     *
     * Fajr and Isha are angles, and different conventions chose different ones,
     * which is why a raw calculation can read "early" to someone comparing it
     * with the masjid. Storing the choice (not the angles) means a later build
     * can correct a convention's numbers without rewriting anyone's setting.
     */
    var prayerMethod: String
        get() = prefs.getString(KEY_PRAYER_METHOD, PrayerMethod.DEFAULT_ID)
            ?: PrayerMethod.DEFAULT_ID
        set(value) = prefs.edit().putString(KEY_PRAYER_METHOD, value).apply()

    /**
     * Whole minutes added to every time.
     *
     * The local adhan is the authority a learner actually hears; this is how the
     * screen is aligned with it without touching the astronomy.
     */
    var prayerOffsetMinutes: Int
        get() = prefs.getInt(KEY_PRAYER_OFFSET, 0)
        set(value) = prefs.edit().putInt(KEY_PRAYER_OFFSET, value.coerceIn(-15, 30)).apply()

    /**
     * A city chosen by hand, used when the device cannot be located.
     *
     * Cleared whenever a real fix arrives: the device's answer is always more
     * specific than a city the learner picked while indoors.
     */
    var prayerPlace: PrayerPlace?
        get() {
            val raw = prefs.getString(KEY_PRAYER_PLACE, null) ?: return null
            val parts = raw.split('|')
            if (parts.size != 3) return null
            return runCatching {
                PrayerPlace(parts[0], parts[1].toDouble(), parts[2].toDouble())
            }.getOrNull()
        }
        set(value) = prefs.edit()
            .putString(
                KEY_PRAYER_PLACE,
                value?.let { "${it.name}|${it.latitude}|${it.longitude}" },
            )
            .apply()

    /**
     * Whether the location prompt has been shown once.
     *
     * Android will not show the system dialog a second time after a permanent
     * denial, so asking on every open would be a silent no-op. After the first
     * ask the screen offers the city picker instead, and a "Use my location"
     * button remains for a learner who later changes their mind.
     */
    var locationAsked: Boolean
        get() = prefs.getBoolean(KEY_LOCATION_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_LOCATION_ASKED, value).apply()

    /**
     * Whether Salah reminders are switched on.
     *
     * On by default: a prayer reminder is the one notification this app exists
     * to give, and defaulting it off would mean most learners never discover it.
     * The permission prompt is still theirs to refuse, and a refusal is respected
     * everywhere — see [com.mutqin.salah.SalahReminders.sync].
     */
    var salahReminders: Boolean
        get() = prefs.getBoolean(KEY_SALAH_REMINDERS, true)
        set(value) = prefs.edit().putBoolean(KEY_SALAH_REMINDERS, value).apply()

    /** Whether the notification permission has been asked for once. */
    var notificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, value).apply()

    /** The learner's own prayers, in the order they were added. */
    var customPrayers: List<CustomPrayer>
        get() = prefs.getString(KEY_CUSTOM_PRAYERS, null)
            ?.split(';')
            ?.mapNotNull { CustomPrayer.parse(it) }
            .orEmpty()
        set(value) = prefs.edit()
            .putString(KEY_CUSTOM_PRAYERS, value.joinToString(";") { it.storage() })
            .apply()

    /**
     * Which prayers the learner has marked as prayed.
     *
     * Keys are `date|PRAYER`, so the same store answers "did I pray Asr today"
     * without needing a database and without losing yesterday's answer when the
     * clock crosses midnight. The set is small and pruned by
     * [togglePrayerDone] once it grows past a couple of weeks.
     */
    val prayerLog: Set<String>
        get() = prefs.getStringSet(KEY_PRAYER_LOG, emptySet()).orEmpty()

    fun isPrayerDone(dateKey: String, prayer: String): Boolean =
        "$dateKey|$prayer" in prayerLog

    fun togglePrayerDone(dateKey: String, prayer: String): Boolean {
        val key = "$dateKey|$prayer"
        val next = prayerLog.toMutableSet()
        val added = if (!next.add(key)) {
            next.remove(key)
            false
        } else {
            true
        }
        // Keep the log bounded. Two weeks is enough to draw a week strip and
        // means an install that is used for years does not grow a set without
        // limit in SharedPreferences.
        if (next.size > 200) {
            val cutoff = localDateKey(java.time.LocalDate.now().minusDays(14))
            next.removeAll { it.substringBefore('|') < cutoff }
        }
        prefs.edit().putStringSet(KEY_PRAYER_LOG, next).apply()
        return added
    }

    // --- guardian controls ---

    /**
     * The guardian policy: PIN, locked areas, and the daily Quran sitting.
     *
     * Stored as one serialized domain value, like the goals. The rules — which
     * areas a PIN can lock, how the hash is built — live in
     * [com.mutqin.core.guardian] and are never re-derived here.
     */
    var parentalControls: ParentalControls
        get() = decodeParentalControls(prefs.getString(KEY_PARENTAL_CONTROLS, null))
        set(value) = prefs.edit()
            .putString(KEY_PARENTAL_CONTROLS, encodeParentalControls(value))
            .apply()

    // --- appearance ---

    /**
     * Which colour scheme to draw with.
     *
     * Read by `MainActivity` before the theme is created, so the very first frame
     * is already in the right scheme rather than flashing parchment and then
     * turning black.
     */
    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }
            .getOrDefault(ThemeMode.SYSTEM)
        set(value) = prefs.edit().putString(KEY_THEME, value.name).apply()

    private companion object {
        const val KEY_THEME = "ui.theme"
        const val KEY_AJR = "ajr.credits"
        const val KEY_AJR_EXTRAS = "ajr.extras"
        const val KEY_GOALS = "quran.goals"
        const val KEY_VIEW_MODE = "mushaf.viewMode"
        const val KEY_MUSHAF_LAYOUT = "mushaf.layout"
        const val KEY_BOOKMARKS = "quran.bookmarks"
        const val KEY_AZKAR = "azkar.saved"
        const val KEY_PLAN = "hifz.plan"
        const val KEY_PASSAGE = "hifz.passage"
        const val KEY_TAJWEED = "reading.tajweed"
        const val KEY_QURAN_TEXT_SIZE = "quran.textSize"
        const val KEY_GOAL = "learn.goal"
        const val KEY_PACE = "learn.pace"
        const val KEY_DAILY_MINUTES = "learn.dailyMinutes"
        const val KEY_MINUTES_PER_AYAH = "learn.minutesPerAyah"
        const val KEY_STYLE = "learn.style"
        const val KEY_GUIDE = "learn.guide"
        const val KEY_ONBOARDED = "learn.onboarded"
        const val KEY_USERNAME = "profile.username"
        const val KEY_PRAYER_LOG = "salah.log"
        const val KEY_PRAYER_WEEK = "salah.week"
        const val KEY_PRAYER_METHOD = "salah.method"
        const val KEY_PRAYER_OFFSET = "salah.offset"
        const val KEY_PRAYER_PLACE = "salah.place"
        const val KEY_LOCATION_ASKED = "salah.locationAsked"
        const val KEY_SALAH_REMINDERS = "salah.reminders"
        const val KEY_NOTIFICATIONS_ASKED = "salah.notificationsAsked"
        const val KEY_CUSTOM_PRAYERS = "salah.customPrayers"
        const val KEY_PARENTAL_CONTROLS = "guardian.controls"
    }
}

/** Write the saved azkar as one array of small records. */
private fun encodeAzkar(book: AzkarBook): String {
    val array = JSONArray()
    book.entries.forEach { entry ->
        array.put(
            JSONObject()
                .put("id", entry.id)
                .put("group", entry.group)
                .put("kind", entry.kind.name)
                .put("title", entry.title)
                .put("arabic", entry.arabic)
                .put("meaning", entry.meaning)
                .put("source", entry.source)
                .put("key", entry.contentKey),
        )
    }
    return array.toString()
}

/**
 * Read the saved azkar back.
 *
 * A row that cannot be read is dropped, and an unknown kind is dropped rather
 * than guessed: a passage shown under the wrong label is worse than one missing
 * after an upgrade.
 */
private fun decodeAzkar(raw: String?): AzkarBook {
    if (raw.isNullOrBlank()) return AzkarBook()
    return runCatching {
        val array = JSONArray(raw)
        val entries = (0 until array.length()).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val id = row.optString("id")
            if (id.isBlank()) return@mapNotNull null
            val kind = AzkarKind.entries.firstOrNull { it.name == row.optString("kind") }
                ?: return@mapNotNull null
            AzkarEntry(
                id = id,
                group = row.optString("group").ifBlank { DEFAULT_AZKAR_GROUP },
                kind = kind,
                title = row.optString("title"),
                arabic = row.optString("arabic"),
                meaning = row.optString("meaning"),
                source = row.optString("source"),
                contentKey = row.optString("key"),
            )
        }
        AzkarBook(entries)
    }.getOrDefault(AzkarBook())
}

/**
 * Read the `date|surah|ayah` credit lines.
 *
 * Unreadable lines are dropped rather than throwing: this is a preferences file
 * that an older or newer build may have written, and losing one credit is a far
 * better outcome than a Home screen that cannot open.
 */
private fun parseCredits(raw: String?): List<AyahCredit> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
        val parts = line.split('|')
        if (parts.size !in 3..4) return@mapNotNull null
        val surah = parts[1].toIntOrNull() ?: return@mapNotNull null
        val ayah = parts[2].toIntOrNull() ?: return@mapNotNull null
        AyahCredit(parts[0], surah, ayah, recalled = parts.getOrNull(3) == "r")
    }.toList()
}

/**
 * Read the `date|kind|ref|points` extra-credit lines.
 *
 * An unknown kind is dropped, not guessed: paying a Salah reward for a row a
 * newer build wrote would silently inflate the learner's Ajr.
 */
private fun parseExtras(raw: String?): List<ExtraCredit> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
        val parts = line.split('|')
        if (parts.size != 4) return@mapNotNull null
        val kind = ExtraKind.entries.firstOrNull { it.name == parts[1] } ?: return@mapNotNull null
        val points = parts[3].toIntOrNull() ?: return@mapNotNull null
        ExtraCredit(parts[0], kind, parts[2], points)
    }.toList()
}

/**
 * One store (and one observable wrapper) per process.
 *
 * A single shared [StoreState] matters more than it looks: it holds the
 * `mutableStateOf` copies the UI observes. Two instances meant the Material theme
 * in `MainActivity` and the appearance toggle in More were watching different
 * objects, so changing the theme persisted the preference and changed nothing on
 * screen until the app was restarted.
 */
object StoreHolder {
    @Volatile
    private var instance: MutqinStore? = null

    @Volatile
    private var state: StoreState? = null

    fun get(context: Context): MutqinStore =
        instance ?: synchronized(this) {
            instance ?: MutqinStore(context.applicationContext).also { instance = it }
        }

    /** The shared observable slice. */
    fun state(context: Context): StoreState =
        state ?: synchronized(this) {
            state ?: StoreState(get(context), context.applicationContext).also { state = it }
        }
}

/**
 * Observable slice of the store, so Compose recomposes when a preference changes.
 *
 * The plain fields above are not observable, which means a screen holding a
 * `MushafViewMode` would never redraw after the user changed it. These wrappers
 * keep the change local to the few settings the UI actually edits.
 */
class StoreState(
    private val store: MutqinStore,
    // `private val`, not a bare parameter: a bare constructor parameter is only
    // usable in property initialisers, not inside member functions.
    private val context: Context,
) {
    // Named `changeViewMode` rather than `setViewMode`: the `var` already
    // generates a `setViewMode` with the same JVM signature, which is a hard
    // compile error on Android.
    var viewMode by mutableStateOf(store.viewMode)
        private set

    var bookmarks by mutableStateOf(store.bookmarks)
        private set

    /**
     * True when the Mutqin model is on disk.
     *
     * Recitation screens key their view model on this so that installing the
     * model turns a refusing session into a listening one without a restart.
     */
    var engineInstalled by mutableStateOf(false)
        private set

    init {
        refreshEngineInstalled()
        // An older build may still be holding the 318 MB Vosk model. Removing
        // it is pure I/O, so it does not belong on the thread that builds the
        // first frame.
        Thread {
            MutqinModel.purgeLegacyModel(context)
        }.apply {
            isDaemon = true
            name = "mutqin-legacy-cleanup"
            start()
        }
    }

    /**
     * Guardian policy, observable.
     *
     * A lock has to take effect the moment it is switched on: a child who
     * wanders into the locked tab while the guardian is still on the page must
     * meet the PIN, not the previous value held in composition.
     */
    var parentalControls by mutableStateOf(store.parentalControls)
        private set

    fun saveParentalControls(controls: ParentalControls) {
        store.parentalControls = controls
        parentalControls = controls
    }

    fun refreshEngineInstalled() {
        try {
            engineInstalled = MutqinModel.isInstalled(context)
        } catch (e: Throwable) {
            // Never crash the UI over a model check.
            engineInstalled = false
        }
    }

    fun changeViewMode(mode: MushafViewMode) {
        store.viewMode = mode
        viewMode = mode
    }

    /**
     * The one Quran text size the reader and the Halaqa page share.
     *
     * Observable, and provided to the whole composition in `MainActivity`, so
     * moving the control in the reader re-sets the Halaqa page too.
     */
    var quranTextSize by mutableStateOf(store.quranTextSize)
        private set

    fun changeQuranTextSize(size: QuranTextSize) {
        store.quranTextSize = size
        quranTextSize = size
    }

    /** Which printed page layout the pager follows. */
    var mushafLayout by mutableStateOf(store.mushafLayout)
        private set

    fun changeMushafLayout(layout: MushafLayout) {
        store.mushafLayout = layout
        mushafLayout = layout
    }

    /** Tajweed colouring, persisted so the choice survives a restart. */
    var tajweed by mutableStateOf(store.tajweed)
        private set

    fun changeTajweed(enabled: Boolean) {
        store.tajweed = enabled
        tajweed = enabled
    }

    fun toggleBookmark(surahId: Int, ayah: Int): Boolean {
        val added = store.toggleBookmark(surahId, ayah)
        bookmarks = store.bookmarks
        return added
    }

    fun isBookmarked(surahId: Int, ayah: Int): Boolean = "$surahId:$ayah" in bookmarks

    // --- azkar ---

    /** Saved passages, observable so a save on Duas shows up in Azkar at once. */
    var azkar by mutableStateOf(store.azkar)
        private set

    /**
     * Save a passage. Returns false when it is already in that group, so the
     * caller can say so instead of silently adding a duplicate.
     */
    fun addAzkar(entry: AzkarEntry): Boolean {
        val next = store.azkar.add(entry)
        if (next == store.azkar) return false
        store.azkar = next
        azkar = next
        return true
    }

    fun removeAzkar(id: String) {
        val next = store.azkar.remove(id)
        store.azkar = next
        azkar = next
    }

    /**
     * The persisted plan, or a fresh default on first run.
     *
     * Exposed on the observable wrapper so screens do not have to reach for the
     * raw store and re-derive it.
     */
    fun planFor(surahs: List<Surah>): HifzPlanState = store.plan(surahs)

    /**
     * Bumped whenever the plan is written.
     *
     * `planFor` reads SharedPreferences, which Compose cannot observe. Screens
     * include this in their `remember` key so finishing an ayah in the Deep Focus
     * flow immediately updates the Home dashboard, the Memorize percentages and
     * the streak instead of waiting for a process restart.
     */
    var planRevision by mutableIntStateOf(0)
        private set

    /**
     * Point one Hifz block at a different range.
     *
     * The rule lives in `core`; this only writes the result and bumps
     * [planRevision] so Home, the dashboard and the hub recompose.
     *
     * @param fromVerse/toVerse verse **indices**, not ayah numbers.
     * @return false when the range does not exist in the bundled surahs; nothing
     *   is written in that case.
     */
    fun setPlanRange(
        blockId: HifzBlockId,
        surahId: Int,
        fromVerse: Int,
        toVerse: Int,
    ): Boolean {
        val info = bundledSurahs.map { it.rangeInfo() }
        val current = store.plan(bundledSurahs)
        val next = setHifzBlockRange(current, blockId, surahId, fromVerse, toVerse, info)
            ?: return false
        store.savePlan(next)
        planRevision++
        return true
    }

    /**
     * Record one completed ayah towards today's plan.
     *
     * @param verseIdx verse **index**, not ayah number.
     * @param accuracy 0..100, as measured by the recogniser.
     * @param durationSeconds how long the lesson took, if known.
     */
    fun recordPractice(
        surahId: Int,
        verseIdx: Int,
        accuracy: Double,
        totalWords: Int,
        today: String = store.today(),
        durationSeconds: Int = 0,
    ) = recordPracticeRange(
        surahId = surahId,
        fromVerse = verseIdx,
        toVerse = verseIdx,
        accuracy = accuracy,
        totalWords = totalWords,
        today = today,
        durationSeconds = durationSeconds,
    )

    /**
     * Record a completed group (Full Flow) or a single ayah (Deep Focus).
     *
     * One write for the whole range, because the learner passed the group as a
     * unit; splitting it into per-ayah sessions would make the progress log read
     * as if they had done five separate sittings.
     */
    fun recordPracticeRange(
        surahId: Int,
        fromVerse: Int,
        toVerse: Int,
        accuracy: Double,
        totalWords: Int,
        today: String = store.today(),
        durationSeconds: Int = 0,
    ): LessonAward? {
        if (toVerse < fromVerse) return null
        val plan = store.plan(bundledSurahs)
        val session = HifzPracticeSession(
            blockId = HifzBlockId.SABAQ,
            surahId = surahId,
            fromVerse = fromVerse,
            toVerse = toVerse,
            date = today,
            completedAt = Instant.now().toString(),
            accuracy = accuracy.coerceIn(0.0, 100.0),
            totalWords = totalWords.coerceAtLeast(0),
            durationSeconds = durationSeconds.coerceAtLeast(0),
        )
        val nextPlan = recordHifzSession(plan, session)
        store.savePlan(nextPlan)

        // Ajr is earned by the ayah, not by the sitting. Five ayat that passed
        // Recall in one group are five ayat of progress, even though the plan
        // records them as one session — crediting the session would make a
        // Deep Focus learner's score depend on how they grouped their work.
        val surah = bundledSurahs.firstOrNull { it.id == surahId }
        val ayahCount = (fromVerse..toVerse)
            .count { surah == null || surah.realAyahOf(it) >= 1 }
        val streakBefore = store.ajrLedger.streak(today)
        val award = lessonAward(
            ayahs = ayahCount,
            accuracyPercent = accuracy,
            streak = streakBefore,
        )
        creditAyat(
            surahId = surahId,
            fromVerse = fromVerse,
            toVerse = toVerse,
            today = today,
            lessonKey = "${surahId}:$fromVerse-$toVerse:${session.completedAt}",
            award = award,
        )

        // A finished lesson is the only honest measurement of this learner's
        // pace. Once there is enough of it, the daily estimate recalibrates
        // itself instead of staying on the onboarding guess.
        learnedMinutesPerAyah(nextPlan.sessions)?.let { measured ->
            val current = store.profile
            if (kotlin.math.abs(measured - current.minutesPerAyah) > 0.05) {
                val next = current.copy(minutesPerAyah = measured)
                store.profile = next
                profile = next
            }
        }
        planRevision++
        return award
    }

    /**
     * Today's ayah target, calibrated against the sessions logged so far.
     *
     * Read [planRevision] alongside this so the estimate refreshes whenever a
     * lesson finishes.
     */
    fun dailyAyahEstimate(): Int =
        store.profile.dailyAyahEstimate(store.plan(bundledSurahs).sessions)

    /** Device-local day key. Callers never format dates themselves. */
    fun today(): String = store.today()

    // --- ajr ---

    /**
     * The learner's Ajr credits.
     *
     * Observable so Home's figures, the mascot's mood and the weekly strip all
     * move together the moment a lesson is credited, rather than on the next
     * process start.
     */
    var ajr by mutableStateOf(store.ajrLedger)
        private set

    val ajrPoints: Int get() = ajr.ajrPoints

    fun streak(today: String = store.today()): Int = ajr.streak(today)

    fun ayahStreak(today: String = store.today()): Int = ajr.streak(today)

    /** Ayat credited this week, Monday to Sunday. */
    fun ayatThisWeek(today: String = store.today()): Int =
        ajr.ayatBetween(weekStart(today), weekEnd(today))

    fun ayatToday(today: String = store.today()): Int = ajr.ayatOn(today)

    /**
     * Record every ayah in a passed range for [today].
     *
     * Stored with the *real ayah number* rather than the verse index, because
     * the credit list is data a later screen may show and an index would be
     * wrong by one for every surah whose slot 0 is the Bismillah.
     */
    private fun creditAyat(
        surahId: Int,
        fromVerse: Int,
        toVerse: Int,
        today: String,
        lessonKey: String? = null,
        award: LessonAward? = null,
    ) {
        val surah = bundledSurahs.firstOrNull { it.id == surahId }
        var ledger = store.ajrLedger
        for (index in fromVerse..toVerse) {
            val ayah = surah?.realAyahOf(index) ?: (index + 1)
            ledger = ledger.credit(surahId, ayah, today)
        }
        if (lessonKey != null && award != null) {
            ledger = ledger.creditLesson(today, lessonKey, award)
        }
        ledger = ledger.trimmed(today)
        store.ajrLedger = ledger
        ajr = ledger
    }

    /**
     * Credit one recalled ayah, by its real number.
     *
     * The revision surfaces use this instead of a range: the learner recalled
     * particular ayat, and crediting the neighbour they skipped would inflate a
     * number this app already guards carefully.
     *
     * @return true when this is new credit, so the caller can count what it
     *   earned rather than what it asked for.
     */
    fun creditAyah(surahId: Int, ayah: Int): Boolean {
        val today = store.today()
        val before = store.ajrLedger
        val after = before.credit(surahId, ayah, today).trimmed(today)
        store.ajrLedger = after
        ajr = after
        return after.totalAyahs > before.totalAyahs
    }

    /**
     * Credit a warm-up pass over ayat already held.
     *
     * Half rate and no chain, per the rule in `core.ajr`: the pass is real work
     * but it is not the day's new ground. Returns how many ayat were newly
     * counted, which is at most one credit per ayah per day.
     */
    fun creditRecall(surahId: Int, ayat: List<Int>): Int {
        val today = store.today()
        var ledger = store.ajrLedger
        val before = ledger.recallCount
        ayat.forEach { ayah -> ledger = ledger.credit(surahId, ayah, today, recalled = true) }
        ledger = ledger.trimmed(today)
        store.ajrLedger = ledger
        ajr = ledger
        return ledger.recallCount - before
    }

    // --- salah ---

    /** The cached seven-day timetable, observable so a refresh redraws the screen. */
    var prayerWeek by mutableStateOf(store.prayerWeek)
        private set

    /** A hand-picked city, or `null` when the device's fix is in use. */
    var prayerPlace by mutableStateOf(store.prayerPlace)
        private set

    /** Calculation convention, observable so the settings card and the times agree. */
    var prayerMethod by mutableStateOf(store.prayerMethod)
        private set

    /** Minutes added to every time, observable. */
    var prayerOffsetMinutes by mutableStateOf(store.prayerOffsetMinutes)
        private set

    /** The selected convention as the domain value the calculator takes. */
    val prayerCalculation: PrayerMethod get() = PrayerMethod.byId(prayerMethod)

    fun changePrayerMethod(id: String) {
        store.prayerMethod = id
        prayerMethod = PrayerMethod.byId(id).id
    }

    fun changePrayerOffset(minutes: Int) {
        store.prayerOffsetMinutes = minutes
        prayerOffsetMinutes = store.prayerOffsetMinutes
    }

    var locationAsked by mutableStateOf(store.locationAsked)
        private set

    fun savePrayerWeek(week: PrayerWeek) {
        store.prayerWeek = week
        prayerWeek = week
        // The timetable and the alarms are one thing. Refreshing the week
        // without re-arming would leave reminders pointing at last week's
        // times, which drift by a minute or two a day and are wrong by the time
        // the learner notices.
        SalahReminders.sync(context, week)
    }

    /** Salah reminders, observable so the switch reflects itself immediately. */
    var salahReminders by mutableStateOf(store.salahReminders)
        private set

    fun setRemindersEnabled(enabled: Boolean) {
        store.salahReminders = enabled
        salahReminders = enabled
        if (enabled) {
            store.prayerWeek?.let { SalahReminders.sync(context, it) }
        } else {
            SalahReminders.cancelAll(context)
        }
    }

    fun markNotificationsAsked() {
        store.notificationsAsked = true
    }

    /** The learner's own prayers, observable so a toggle redraws at once. */
    var customPrayers by mutableStateOf(store.customPrayers)
        private set

    fun addCustomPrayer(name: String, hour: Int, minute: Int) {
        val clean = name.trim().replace('|', ' ').replace(';', ' ').take(28)
        if (clean.isEmpty()) return
        val prayer = CustomPrayer(
            id = "c${System.currentTimeMillis()}",
            name = clean,
            hour = hour.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59),
        )
        store.customPrayers = store.customPrayers + prayer
        customPrayers = store.customPrayers
    }

    fun removeCustomPrayer(id: String) {
        store.customPrayers.firstOrNull { it.id == id }?.let { SalahReminders.cancelCustom(context, it) }
        store.customPrayers = store.customPrayers.filterNot { it.id == id }
        customPrayers = store.customPrayers
    }

    fun setCustomPrayerRemind(id: String, enabled: Boolean) {
        store.customPrayers = store.customPrayers.map {
            if (it.id == id) it.copy(remind = enabled) else it
        }
        customPrayers = store.customPrayers
    }

    fun setCustomPrayerOverlay(id: String, enabled: Boolean) {
        store.customPrayers = store.customPrayers.map {
            if (it.id == id) it.copy(overlay = enabled) else it
        }
        customPrayers = store.customPrayers
    }

    /** True once the notification permission has been asked for. */
    val notificationsAsked: Boolean get() = store.notificationsAsked

    fun choosePrayerPlace(place: PrayerPlace?) {
        store.prayerPlace = place
        prayerPlace = place
    }

    fun markLocationAsked() {
        store.locationAsked = true
        locationAsked = true
    }

    // --- appearance ---

    var themeMode by mutableStateOf(store.themeMode)
        private set

    fun changeThemeMode(mode: ThemeMode) {
        store.themeMode = mode
        themeMode = mode
    }

    // --- onboarding & learning style ---

    /** Observable copy of the onboarding answers, so a style change redraws. */
    var profile by mutableStateOf(store.profile)
        private set

    var onboarded by mutableStateOf(store.onboardingDone)
        private set

    fun saveProfile(next: LearningProfile) {
        store.profile = next
        profile = next
    }

    /** Called by onboarding's last step: save the answers and stop asking. */
    fun finishOnboarding(next: LearningProfile) {
        saveProfile(next)
        store.onboardingDone = true
        onboarded = true
    }

    fun changeStyle(style: LearningStyle) {
        saveProfile(store.profile.copy(style = style))
    }

    fun changeGuide(guide: StudyGuide) {
        saveProfile(store.profile.copy(guide = guide))
    }

    // --- identity ---

    /** The name the Home screen greets. Kept short and editable in Profile. */
    var username by mutableStateOf(store.username)
        private set

    fun changeUsername(name: String) {
        store.username = name
        username = store.username
    }

    // --- salah checklist ---

    /** Today's ticks, observable so the Home checklist redraws in place. */
    var prayerLog by mutableStateOf(store.prayerLog)
        private set

    fun isPrayerDone(dateKey: String, prayer: String): Boolean =
        "$dateKey|$prayer" in prayerLog

    fun togglePrayerDone(dateKey: String, prayer: String): Boolean {
        val added = store.togglePrayerDone(dateKey, prayer)
        prayerLog = store.prayerLog
        if (added) creditSalah(dateKey, prayer)
        return added
    }

    /**
     * Mark a prayer as prayed from Home's Daily Goals.
     *
     * One-way on purpose: the Home row disappears when ticked, so the learner
     * cannot un-tick and re-tick it to farm Ajr. The Salah screen keeps the
     * reversible checklist.
     */
    fun completePrayer(dateKey: String, prayer: String): Boolean {
        if (isPrayerDone(dateKey, prayer)) return false
        return togglePrayerDone(dateKey, prayer)
    }

    private fun creditSalah(dateKey: String, prayer: String) {
        val today = store.today()
        var ledger = store.ajrLedger
        ledger = ledger.creditSalah(dateKey, prayer).trimmed(today)
        store.ajrLedger = ledger
        ajr = ledger
    }

    // --- Quran goals ---

    /** The learner's goals, observable so Home and the Quran tab agree at once. */
    var goals by mutableStateOf(store.goals)
        private set

    /**
     * Bumped whenever a goal is added, changed, or credited.
     *
     * Screens hold values derived from [goals]; the revision is for the few
     * places that read the persisted list directly and would otherwise keep a
     * stale progress bar.
     */
    var goalRevision by mutableIntStateOf(0)
        private set

    fun goalById(id: String): QuranGoal? = goals.firstOrNull { it.id == id }

    fun addGoal(goal: QuranGoal) {
        val next = store.goals + goal
        store.goals = next
        goals = next
        goalRevision++
        QuranGoalReminders.sync(context, next)
    }

    fun updateGoal(goal: QuranGoal) {
        val next = store.goals.map { if (it.id == goal.id) goal else it }
        store.goals = next
        goals = next
        goalRevision++
        QuranGoalReminders.sync(context, next)
    }

    fun deleteGoal(goalId: String) {
        val next = store.goals.filterNot { it.id == goalId }
        store.goals = next
        goals = next
        goalRevision++
        QuranGoalReminders.sync(context, next)
    }

    /**
     * Record a recitation against every active goal it touches.
     *
     * Returns the goals that were completed by this call, so the reader can
     * celebrate and pay the one-time reward exactly once. Progress is recorded
     * even on an off-schedule day: the work happened, and throwing it away
     * because the calendar says Wednesday would be dishonest.
     */
    fun recordGoalRecitation(surahId: Int, fromAyah: Int, toAyah: Int): List<QuranGoal> {
        val today = store.today()
        val (updated, completed) = recordGoalProgress(
            goals = store.goals,
            surahId = surahId,
            fromAyah = fromAyah,
            toAyah = toAyah,
            today = today,
        )
        if (updated != store.goals) {
            store.goals = updated
            goals = updated
            goalRevision++
        }
        if (completed.isNotEmpty()) {
            var ledger = store.ajrLedger
            completed.forEach { goal -> ledger = ledger.creditGoal(today, goal.id) }
            ledger = ledger.trimmed(today)
            store.ajrLedger = ledger
            ajr = ledger
        }
        return completed
    }
}