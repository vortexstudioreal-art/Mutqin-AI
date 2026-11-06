package com.itqan.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.itqan.core.hifz.HifzBlockId
import com.itqan.core.hifz.HifzPlanState
import com.itqan.core.hifz.HifzPracticeSession
import com.itqan.core.hifz.createDefaultHifzPlan
import com.itqan.core.hifz.localDateKey
import com.itqan.core.hifz.parseHifzPlan
import com.itqan.core.hifz.recordHifzSession
import com.itqan.core.hifz.toJson
import com.itqan.core.learn.DEFAULT_DAILY_MINUTES
import com.itqan.core.learn.DEFAULT_MINUTES_PER_AYAH
import com.itqan.core.learn.LearningGoal
import com.itqan.core.learn.LearningProfile
import com.itqan.core.learn.LearningStyle
import com.itqan.core.learn.SessionPace
import com.itqan.core.learn.dailyAyahEstimate
import com.itqan.core.learn.learnedMinutesPerAyah
import com.itqan.core.quran.MushafViewMode
import com.itqan.core.quran.Surah
import com.itqan.core.quran.bundledSurahs
import com.itqan.core.salah.PrayerPlace
import com.itqan.core.salah.PrayerWeek
import com.itqan.core.settings.ThemeMode
import com.itqan.speech.ItqanModel
import java.time.Instant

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
class ItqanStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("itqan.settings", Context.MODE_PRIVATE)

    // --- mushaf layout ---

    var viewMode: MushafViewMode
        get() = runCatching { MushafViewMode.valueOf(prefs.getString(KEY_VIEW_MODE, null) ?: "") }
            .getOrDefault(MushafViewMode.LIST)
        set(value) = prefs.edit().putString(KEY_VIEW_MODE, value.name).apply()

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

    /** Device-local day key, kept here so callers never format dates themselves. */
    fun today(): String = localDateKey()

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
        )
        set(value) = prefs.edit()
            .putString(KEY_GOAL, value.goal.name)
            .putInt(KEY_DAILY_MINUTES, value.dailyMinutes)
            .putFloat(KEY_MINUTES_PER_AYAH, value.minutesPerAyah.toFloat())
            .putString(KEY_STYLE, value.style.name)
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
        const val KEY_VIEW_MODE = "mushaf.viewMode"
        const val KEY_BOOKMARKS = "quran.bookmarks"
        const val KEY_PLAN = "hifz.plan"
        const val KEY_TAJWEED = "reading.tajweed"
        const val KEY_GOAL = "learn.goal"
        const val KEY_PACE = "learn.pace"
        const val KEY_DAILY_MINUTES = "learn.dailyMinutes"
        const val KEY_MINUTES_PER_AYAH = "learn.minutesPerAyah"
        const val KEY_STYLE = "learn.style"
        const val KEY_ONBOARDED = "learn.onboarded"
        const val KEY_PRAYER_WEEK = "salah.week"
        const val KEY_PRAYER_PLACE = "salah.place"
        const val KEY_LOCATION_ASKED = "salah.locationAsked"
    }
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
    private var instance: ItqanStore? = null

    @Volatile
    private var state: StoreState? = null

    fun get(context: Context): ItqanStore =
        instance ?: synchronized(this) {
            instance ?: ItqanStore(context.applicationContext).also { instance = it }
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
    private val store: ItqanStore,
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
     * True when the Itqan AI model is on disk.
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
            ItqanModel.purgeLegacyModel(context)
        }.apply {
            isDaemon = true
            name = "itqan-legacy-cleanup"
            start()
        }
    }

    fun refreshEngineInstalled() {
        try {
            engineInstalled = ItqanModel.isInstalled(context)
        } catch (e: Throwable) {
            // Never crash the UI over a model check.
            engineInstalled = false
        }
    }

    fun changeViewMode(mode: MushafViewMode) {
        store.viewMode = mode
        viewMode = mode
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
    ) {
        if (toVerse < fromVerse) return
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

    // --- salah ---

    /** The cached seven-day timetable, observable so a refresh redraws the screen. */
    var prayerWeek by mutableStateOf(store.prayerWeek)
        private set

    /** A hand-picked city, or `null` when the device's fix is in use. */
    var prayerPlace by mutableStateOf(store.prayerPlace)
        private set

    var locationAsked by mutableStateOf(store.locationAsked)
        private set

    fun savePrayerWeek(week: PrayerWeek) {
        store.prayerWeek = week
        prayerWeek = week
    }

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
}