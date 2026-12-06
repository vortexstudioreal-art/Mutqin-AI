package com.mutqin.ui

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mutqin.core.guardian.GuardedArea
import com.mutqin.core.salah.OBLIGATORY_PRAYERS
import com.mutqin.core.salah.Prayer
import com.mutqin.core.salah.windowFor
import com.mutqin.data.StoreHolder
import com.mutqin.data.halaqa.HalaqaDeepLink
import com.mutqin.data.halaqa.HalaqaSync
import com.mutqin.salah.SalahDeepLink
import com.mutqin.salah.SalahMoment
import com.mutqin.salah.SalahPrompt
import com.mutqin.speech.MutqinSpeechRecognizer
import com.mutqin.ui.components.FloatingMemmu
import com.mutqin.ui.components.GlassNavItem
import com.mutqin.ui.components.LiquidGlassNavBar
import com.mutqin.ui.components.SalahTimeOverlay
import com.mutqin.ui.components.memmuMoodForStreak
import com.mutqin.ui.screens.AboutScreen
import com.mutqin.ui.screens.AccountScreen
import com.mutqin.ui.screens.AppSettingsScreen
import com.mutqin.ui.screens.AzkarScreen
import com.mutqin.ui.screens.DuasScreen
import com.mutqin.ui.screens.FreshScreen
import com.mutqin.ui.screens.GuardedAreaGate
import com.mutqin.ui.screens.HadithScreen
import com.mutqin.ui.screens.MemmuChatScreen
import com.mutqin.ui.screens.HalaqaScreen
import com.mutqin.ui.screens.HifzScreen
import com.mutqin.ui.screens.HomeScreen
import com.mutqin.ui.screens.MemorizeScreen
import com.mutqin.ui.screens.MoreScreen
import com.mutqin.ui.screens.OnboardingScreen
import com.mutqin.ui.screens.ParentalControlsScreen
import com.mutqin.ui.screens.QuranHubScreen
import com.mutqin.ui.screens.QuranReadScreen
import com.mutqin.ui.screens.QuranSettingsScreen
import com.mutqin.ui.screens.ReciteScreen
import com.mutqin.ui.screens.RevisionScreen
import com.mutqin.ui.screens.RevisionSurahListScreen
import com.mutqin.ui.screens.SalahScreen
import com.mutqin.ui.screens.SpeechEngineScreen
import com.mutqin.ui.screens.TasbihScreen
import java.util.Calendar
import kotlinx.coroutines.delay

/**
 * Bottom navigation: Home · Quran · Halaqa · Salah · More.
 *
 * Five items. Halaqa sits next to Quran because it is the same activity done
 * with other people; Home, Quran and Salah are the daily verbs, Halaqa is the
 * weekly one, and More stays a drawer rather than a sixth daily destination.
 */
enum class Destination(
    val route: String,
    val label: String,
    val arabicLabel: String,
    val icon: ImageVector,
) {
    HOME("/", "Home", "الرئيسية", Icons.Filled.Home),
    QURAN("/quran", "Quran", "القرآن", Icons.AutoMirrored.Filled.MenuBook),
    HALAQAH("/halaqa", "Halaqa", "الحلقة", Icons.Filled.Groups),
    SALAH("/salah", "Salah", "الصلاة", Icons.Filled.WbTwilight),
    MORE("/more", "More", "المزيد", Icons.Filled.MoreHoriz),
}

/**
 * Routes that own the whole screen.
 *
 * A learner mid-recall or mid-revision should not be one stray tap from a tab
 * bar, and the Quran modes were asked for full-screen. Detail screens keep the
 * bar: they are browsing, not practising.
 */
private fun isImmersive(route: String?): Boolean {
    if (route == null) return false
    return route == "/quran/recite" ||
        route == "/quran/memorize" ||
        route == "/quran/revision" ||
        route.startsWith("/quran/read/") ||
        route.startsWith("/quran/goal/") ||
        route == "/revision" ||
        route.startsWith("/revision/read/") ||
        route.startsWith("/revision/surah/") ||
        route.startsWith("/fresh/") ||
        route == "/hifz" ||
        route.startsWith("/hifz/")
}

@Composable
fun MutqinApp() {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }

    // The model is ~99 MB of ONNX and used to load on the first mic tap. Start
    // it while the learner is on Home instead, so the tap only opens the mic.
    LaunchedEffect(Unit) {
        MutqinSpeechRecognizer.warmUp(context)
        // Lesson credits are queued on-device. Push anything that did not make
        // it last time as soon as the app has a session and a connection.
        HalaqaSync.flush(context)
    }

    // Onboarding is a gate, not a route. It sits outside the navigation graph on
    // the first run because none of the graph's screens mean anything before the
    // three answers exist — the plan's starting surah, the daily target and the
    // memorisation flow all come from them.
    if (!store.onboarded) {
        OnboardingScreen(
            onFinish = { name, profile ->
                store.changeUsername(name)
                store.finishOnboarding(profile)
            },
        )
        return
    }

    val navController = rememberNavController()

    // A join link is a destination, not a dialog hidden behind whichever tab
    // happened to be open. Navigate once; HalaqaScreen consumes the code and
    // keeps it across sign-in.
    val pendingJoin = HalaqaDeepLink.pendingCode
    LaunchedEffect(pendingJoin) {
        if (pendingJoin != null) {
            navController.navigate(Destination.HALAQAH.route) {
                popUpTo(Destination.HALAQAH.route) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    // A tapped Salah reminder is a destination too, and it has to win over
    // whichever tab the app was left on — the learner tapped because they want
    // the timetable, not yesterday's screen.
    val pendingSalah = SalahDeepLink.pending
    LaunchedEffect(pendingSalah) {
        if (pendingSalah) {
            navController.navigate(Destination.SALAH.route) {
                popUpTo(Destination.SALAH.route) { inclusive = false }
                launchSingleTop = true
            }
            SalahDeepLink.consume()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    // Every tab now draws its own icon. The Quran used to swap in a drawn rehal,
    // which made the tab look like a different app from the Recite row behind
    // it; it uses the same open-book mark as that row instead.

    // A prayer beginning while the app is open is an in-app moment, not a
    // notification. The cached week already holds today's times, so this only
    // has to watch the clock; the overlay itself is raised once per prayer per
    // day and can be answered with "Later" without losing the timetable.
    LaunchedEffect(store.prayerWeek) {
        val week = store.prayerWeek ?: return@LaunchedEffect
        while (true) {
            val now = Calendar.getInstance()
            val key = "%04d-%02d-%02d".format(
                now.get(Calendar.YEAR),
                now.get(Calendar.MONTH) + 1,
                now.get(Calendar.DAY_OF_MONTH),
            )
            val hour = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0
            val day = week.dayFor(key)
            if (day != null) {
                OBLIGATORY_PRAYERS.forEach { prayer ->
                    val start = day.times.hours(prayer) ?: return@forEach
                    val minutesLate = ((hour - start) * 60).toInt()
                    // A 30-minute latch: long enough that the 20-second tick
                    // cannot miss it, short enough that opening the app at
                    // lunchtime does not announce Fajr.
                    if (minutesLate in 0..30) {
                        val promptKey = "$key:${prayer.name}"
                        if (SalahMoment.shouldPrompt(promptKey) &&
                            SalahMoment.prompt?.key != promptKey
                        ) {
                            SalahMoment.show(
                                SalahPrompt(
                                    prayer = prayer,
                                    dateKey = key,
                                    startHour = start,
                                    endHour = day.times.windowFor(prayer)?.end ?: (start + 1.0),
                                    minutesLate = minutesLate,
                                ),
                            )
                        }
                    }
                }

                // The learner's own prayers (Nafil, Duha, Witr) raise the same
                // card when its overlay switch is on. They have no window in the
                // timetable, so half an hour is used as a sensible display until
                // the learner dismisses it.
                store.customPrayers.filter { it.overlay }.forEach { custom ->
                    val minutesLate = ((hour - custom.hourOfDay) * 60).toInt()
                    if (minutesLate in 0..30) {
                        val promptKey = "$key:${custom.id}"
                        if (SalahMoment.shouldPrompt(promptKey) &&
                            SalahMoment.prompt?.key != promptKey
                        ) {
                            SalahMoment.show(
                                SalahPrompt(
                                    prayer = Prayer.FAJR,
                                    dateKey = key,
                                    startHour = custom.hourOfDay,
                                    endHour = custom.hourOfDay + 0.5,
                                    minutesLate = minutesLate,
                                    customName = custom.name,
                                    customKey = promptKey,
                                ),
                            )
                        }
                    }
                }
            }
            delay(20_000)
        }
    }

    val items = Destination.entries.map {
        GlassNavItem(label = it.label, icon = it.icon)
    }

    // Selection matches by route PREFIX, not `hierarchy`.
    //
    // `/hifz/surah/{surahId}` is registered as a sibling of `/hifz`, not a child of
    // it, so `hierarchy` never contains `/hifz` while a surah is open and the bar
    // fell back to highlighting Home — reported as "the nav shows home" on the
    // recite screen.
    val currentRoute = currentDestination?.route

    fun tabFor(route: String?): Destination? {
        if (route == null) return null
        if (route == "/revision" || route.startsWith("/revision/")) return Destination.QURAN
        if (route.startsWith("/fresh/")) return Destination.QURAN
        if (route == "/hifz" || route.startsWith("/hifz/")) return Destination.QURAN
        return Destination.entries.firstOrNull { destination ->
            route == destination.route || route.startsWith("${destination.route}/")
        }
    }

    val selectedIndex = (tabFor(currentRoute) ?: Destination.HOME).ordinal
    val immersive = isImmersive(currentRoute)

    Scaffold(
        bottomBar = {
            if (!immersive) {
                LiquidGlassNavBar(
                    items = items,
                    selectedIndex = selectedIndex,
                    onSelect = { index ->
                        val destination = Destination.entries[index]
                        // Every tab tap lands on that tab's ROOT, never wherever it was
                        // last left. Restoring the stack meant tapping Home from Quran
                        // put you back inside a surah you had opened earlier, which reads
                        // as "Home is broken" rather than "state was preserved".
                        navController.navigate(destination.route) {
                            popUpTo(destination.route) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            NavHost(navController = navController, startDestination = Destination.HOME.route) {
                composable(Destination.HOME.route) {
                    HomeScreen(
                        onNavigate = { route ->
                            // Any route not registered makes Navigation throw on the
                            // click, which kills the process. The guard degrades a
                            // future typo to a no-op instead of a crash.
                            try {
                                navController.navigate(route)
                            } catch (e: IllegalArgumentException) {
                                Log.w("MutqinNav", "no destination registered for $route", e)
                            }
                        },
                    )
                }

                composable(Destination.QURAN.route) {
                    QuranHubScreen(
                        onOpenRecite = { navController.navigate("/quran/recite") },
                        onOpenMemorize = { navController.navigate("/quran/memorize") },
                        onOpenRevision = { navController.navigate("/quran/revision") },
                        onOpenGoal = { goalId -> navController.navigate("/quran/goal/$goalId") },
                    )
                }

                composable("/quran/goal/{goalId}") { entry ->
                    val goalId = entry.arguments?.getString("goalId")
                    val goal = goalId?.let { store.goalById(it) }
                    val first = goal?.ayat()?.firstOrNull()
                    QuranReadScreen(
                        surahId = first?.first ?: 1,
                        goalId = goalId,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable("/quran/recite") {
                    ReciteScreen(
                        onOpenSurah = { surahId -> navController.navigate("/quran/read/$surahId") },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable("/quran/memorize") {
                    MemorizeScreen(
                        onStartSurah = { surahId -> navController.navigate("/hifz/surah/$surahId") },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable("/quran/revision") {
                    RevisionSurahListScreen(
                        onOpenSurah = { surahId -> navController.navigate("/revision/read/$surahId") },
                        onBack = { navController.popBackStack() },
                    )
                }

                // The optional `ayah` is how "Read in the Qur'an" from Memmu
                // lands on the verse that was quoted rather than the top of the
                // surah. 0 means "no particular verse".
                composable(
                    route = "/quran/read/{surahId}?ayah={ayah}",
                    arguments = listOf(
                        navArgument("ayah") {
                            type = NavType.IntType
                            defaultValue = 0
                        },
                    ),
                ) { entry ->
                    QuranReadScreen(
                        surahId = entry.arguments?.getString("surahId")?.toIntOrNull() ?: 1,
                        initialAyah = entry.arguments?.getInt("ayah")?.takeIf { it > 0 },
                        onBack = { navController.popBackStack() },
                    )
                }

                // Home's "Continue" opens the flow for one surah; the bare route
                // opens wherever the learner's goal says to start.
                composable("/hifz/surah/{surahId}") { entry ->
                    HifzScreen(
                        initialSurahId = entry.arguments?.getString("surahId")?.toIntOrNull(),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("/hifz") {
                    HifzScreen(initialSurahId = null, onBack = { navController.popBackStack() })
                }
                composable("/revision") {
                    RevisionSurahListScreen(
                        onOpenSurah = { surahId -> navController.navigate("/revision/read/$surahId") },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("/revision/read/{surahId}") { entry ->
                    RevisionScreen(
                        surahId = entry.arguments?.getString("surahId")?.toIntOrNull() ?: 1,
                        onBack = { navController.popBackStack() },
                    )
                }

                // "Keep it fresh" on Home. A separate screen from the graded
                // revision reader on purpose: this one is the sixty-second
                // retrieval pass, not a sitting with the mic.
                composable("/fresh/{surahId}") { entry ->
                    FreshScreen(
                        surahId = entry.arguments?.getString("surahId")?.toIntOrNull() ?: 1,
                        onBack = { navController.popBackStack() },
                    )
                }
                // Back-compatible alias: the revision list and older links use
                // `/revision/surah/{id}` for what is really the memorise flow.
                composable("/revision/surah/{surahId}") { entry ->
                    HifzScreen(
                        initialSurahId = entry.arguments?.getString("surahId")?.toIntOrNull(),
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Destination.HALAQAH.route) {
                    GuardedAreaGate(
                        area = GuardedArea.HALAQAH,
                        onBack = {
                            navController.navigate(Destination.HOME.route) {
                                launchSingleTop = true
                            }
                        },
                    ) {
                        HalaqaScreen(onAccount = { navController.navigate("/account") })
                    }
                }

                composable(Destination.SALAH.route) { SalahScreen() }

                composable(Destination.MORE.route) {
                    MoreScreen(
                        onSettings = { navController.navigate("/more/settings") },
                        onQuranSettings = { navController.navigate("/more/quran-settings") },
                        onHadith = { navController.navigate("/hadith") },
                        onDuas = { navController.navigate("/more/duas") },
                        onAzkar = { navController.navigate("/more/azkar") },
                        onTasbih = { navController.navigate("/more/tasbih") },
                        onAccount = { navController.navigate("/account") },
                    )
                }
                composable("/account") {
                    AccountScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/settings") {
                    AppSettingsScreen(
                        onBack = { navController.popBackStack() },
                        onSpeechEngine = { navController.navigate("/more/speech") },
                        onParentalControls = { navController.navigate("/more/parental") },
                        onAbout = { navController.navigate("/more/about") },
                    )
                }
                composable("/more/parental") {
                    ParentalControlsScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/quran-settings") {
                    QuranSettingsScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/speech") {
                    SpeechEngineScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/duas") {
                    GuardedAreaGate(
                        area = GuardedArea.DUAS,
                        onBack = { navController.popBackStack() },
                    ) {
                        DuasScreen(onBack = { navController.popBackStack() })
                    }
                }
                composable("/more/azkar") {
                    AzkarScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/tasbih") {
                    GuardedAreaGate(
                        area = GuardedArea.TASBIH,
                        onBack = { navController.popBackStack() },
                    ) {
                        TasbihScreen(onBack = { navController.popBackStack() })
                    }
                }
                composable("/more/about") {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
                composable("/hadith") {
                    GuardedAreaGate(
                        area = GuardedArea.HADITH,
                        onBack = { navController.popBackStack() },
                    ) {
                        HadithScreen()
                    }
                }
                composable("/memmu") {
                    MemmuChatScreen(
                        onBack = { navController.popBackStack() },
                        onOpenSurah = { surahId, ayah ->
                            navController.navigate("/quran/read/$surahId?ayah=$ayah")
                        },
                    )
                }
            }

            // Memmu rides the edge of every browsing screen instead of taking a
            // row on Home. A single tap opens the chat; hidden inside the chat
            // itself and in the immersive readers, where a stray touch would be
            // worse than an unreachable companion.
            if (!immersive && currentRoute != "/memmu") {
                FloatingMemmu(
                    mood = memmuMoodForStreak(store.streak(store.today())),
                    onOpen = { navController.navigate("/memmu") },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 4.dp, bottom = 72.dp),
                )
            }
        }
    }

    // Above the whole app, including the nav bar: a prayer time interrupts what
    // the learner is doing, and a card clipped to the content area would read as
    // one more banner.
    SalahMoment.prompt?.let { prompt ->
        SalahTimeOverlay(
            prompt = prompt,
            onOpenSalah = {
                SalahMoment.dismiss()
                navController.navigate(Destination.SALAH.route) {
                    popUpTo(Destination.SALAH.route) { inclusive = false }
                    launchSingleTop = true
                }
            },
            onDismiss = { SalahMoment.dismiss() },
        )
    }
}
