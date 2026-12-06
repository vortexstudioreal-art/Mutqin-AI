package com.mutqin

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.mutqin.core.settings.ThemeMode
import com.mutqin.data.QuranWarmup
import com.mutqin.data.StoreHolder
import com.mutqin.data.halaqa.HalaqaDeepLink
import com.mutqin.salah.SalahDeepLink
import com.mutqin.salah.SalahMoment
import com.mutqin.ui.MutqinApp
import com.mutqin.ui.theme.LocalQuranTextScale
import com.mutqin.ui.theme.MutqinTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    /**
     * Whether the app is on screen.
     *
     * The Salah screen has two ways of saying "it is time": a notification when
     * the phone is in a pocket, and a glass overlay when the learner is already
     * using the app. Only the platform can tell those two apart, so the
     * foreground state is published where the overlay and the notification
     * receiver can both read it.
     */
    override fun onStart() {
        super.onStart()
        SalahMoment.foreground = true
    }

    override fun onStop() {
        SalahMoment.foreground = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // `mutqin://halaqa/join?code=…` may be what launched the app. Keep the
        // code in memory until the Halaqa tab can act on it; onboarding or a
        // sign-in may still be in the way.
        HalaqaDeepLink.accept(intent?.data)
        SalahDeepLink.accept(intent?.data)
        // Off the main thread: the Quran tab's 6,236-verse table is built once,
        // and building it on first open was a visible stall on that screen.
        QuranWarmup.start()
        setContent {
            val context = LocalContext.current
            // The shared instance, not a per-screen copy: the appearance toggle in
            // More writes to this same object, which is what makes the theme change
            // the moment it is picked.
            val store = remember { StoreHolder.state(context) }
            val systemDark = isSystemInDarkTheme()
            val dark = when (store.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
            }

            // The splash is a real screen, not a theme drawable: the artwork is
            // supplied at 1600 px and has to stay centred and uncropped on every
            // aspect ratio, which is exactly what a `windowBackground` bitmap
            // cannot promise. The app composes underneath while it is up, so the
            // first frame after it is already the Home screen.
            var splash by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(1_400)
                splash = false
            }

            // The learner's Quran text size is provided once, here, rather
            // than read per screen: the reader and the Halaqa recite page are
            // the same page in two contexts and must not be able to disagree.
            CompositionLocalProvider(
                LocalQuranTextScale provides store.quranTextSize.scale,
            ) {
                MutqinTheme(darkTheme = dark) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            MutqinApp()

                            AnimatedVisibility(
                                visible = splash,
                                exit = fadeOut(tween(durationMillis = 380)),
                            ) {
                                MutqinSplash()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Declared `singleTop`: a link tapped while the app is already on top
        // arrives here rather than in onCreate, and does not stack a second
        // activity over the current lesson.
        HalaqaDeepLink.accept(intent.data)
        SalahDeepLink.accept(intent.data)
    }
}

/**
 * The logo on its own field, covering the screen.
 *
 * `ContentScale.Fit` is deliberate. The supplied artwork is square and the
 * phone is not, so cropping would cut the mascot's arms on a tall screen. The
 * field behind it is the artwork's own navy (`brand_navy`), so the letterbox is
 * not a letterbox: the screen reads as one continuous background with the logo
 * centred on it.
 */
@androidx.compose.runtime.Composable
private fun MutqinSplash() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF141B56)),
    ) {
        Image(
            painter = painterResource(R.drawable.splash_background),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
