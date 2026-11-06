package com.itqan.ui

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.itqan.data.StoreHolder
import com.itqan.ui.components.GlassNavItem
import com.itqan.ui.components.LiquidGlassNavBar
import com.itqan.ui.screens.AboutScreen
import com.itqan.ui.screens.DuasScreen
import com.itqan.ui.screens.HadithScreen
import com.itqan.ui.screens.HifzScreen
import com.itqan.ui.screens.HomeScreen
import com.itqan.ui.screens.MemorizeScreen
import com.itqan.ui.screens.MoreScreen
import com.itqan.ui.screens.OnboardingScreen
import com.itqan.ui.screens.ProfileScreen
import com.itqan.ui.screens.QuranHubScreen
import com.itqan.ui.screens.QuranReadScreen
import com.itqan.ui.screens.QuranSettingsScreen
import com.itqan.ui.screens.ReciteScreen
import com.itqan.ui.screens.RevisionScreen
import com.itqan.ui.screens.SalahScreen
import com.itqan.ui.screens.SpeechEngineScreen

/**
 * Bottom navigation: Home · Quran · Salah · More.
 *
 * Four items, and each one is a verb the learner performs every day except the
 * last. [MORE] is a drawer — appearance, the speech model, Hadith, duas — rather
 * than a fifth daily activity; giving Settings its own permanent tab was a quarter
 * of the bar spent on something opened once a month.
 */
enum class Destination(
    val route: String,
    val label: String,
    val arabicLabel: String,
    val icon: ImageVector,
) {
    HOME("/", "Home", "الرئيسية", Icons.Filled.Home),
    QURAN("/quran", "Quran", "القرآن", Icons.AutoMirrored.Filled.MenuBook),
    SALAH("/salah", "Salah", "الصلاة", Icons.Filled.WbTwilight),
    MORE("/more", "More", "المزيد", Icons.Filled.MoreHoriz),
}

@Composable
fun ItqanApp() {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }

    // Onboarding is a gate, not a route. It sits outside the navigation graph on
    // the first run because none of the graph's screens mean anything before the
    // three answers exist — the plan's starting surah, the daily target and the
    // memorisation flow all come from them.
    if (!store.onboarded) {
        OnboardingScreen(onFinish = store::finishOnboarding)
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val items = Destination.entries.map { GlassNavItem(it.label, it.icon) }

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
        if (route == "/hifz" || route.startsWith("/hifz/")) return Destination.QURAN
        return Destination.entries.firstOrNull { destination ->
            route == destination.route || route.startsWith("${destination.route}/")
        }
    }

    val selectedIndex = (tabFor(currentRoute) ?: Destination.HOME).ordinal

    Scaffold(
        bottomBar = {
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
                                Log.w("ItqanNav", "no destination registered for $route", e)
                            }
                        },
                    )
                }

                composable(Destination.QURAN.route) {
                    QuranHubScreen(
                        onOpenRecite = { navController.navigate("/quran/recite") },
                        onOpenMemorize = { navController.navigate("/quran/memorize") },
                        onOpenRevision = { navController.navigate("/quran/revision") },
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
                        onStartSurah = { surahId -> navController.navigate("/revision/surah/$surahId") },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable("/quran/revision") {
                    RevisionScreen(onBack = { navController.popBackStack() })
                }

                composable("/quran/read/{surahId}") { entry ->
                    QuranReadScreen(
                        surahId = entry.arguments?.getString("surahId")?.toIntOrNull() ?: 1,
                        onBack = { navController.popBackStack() },
                    )
                }

                // Home's "Continue" opens the flow for one surah; the bare route
                // opens wherever the learner's goal says to start.
                composable("/hifz") {
                    HifzScreen(initialSurahId = null, onBack = { navController.popBackStack() })
                }
                composable("/revision") {
                    RevisionScreen(onBack = { navController.popBackStack() })
                }
                composable("/revision/surah/{surahId}") { entry ->
                    HifzScreen(
                        initialSurahId = entry.arguments?.getString("surahId")?.toIntOrNull(),
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Destination.SALAH.route) { SalahScreen() }

                composable(Destination.MORE.route) {
                    MoreScreen(
                        onQuranSettings = { navController.navigate("/more/quran-settings") },
                        onHadith = { navController.navigate("/hadith") },
                        onSpeechEngine = { navController.navigate("/more/speech") },
                        onDuas = { navController.navigate("/more/duas") },
                        onAbout = { navController.navigate("/more/about") },
                        onProfile = { navController.navigate("/more/profile") },
                    )
                }
                composable("/more/quran-settings") {
                    QuranSettingsScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/speech") {
                    SpeechEngineScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/duas") {
                    DuasScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/about") {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
                composable("/more/profile") {
                    ProfileScreen(onBack = { navController.popBackStack() })
                }
                composable("/hadith") { HadithScreen() }
            }
        }
    }
}
