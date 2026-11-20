package com.mutqin

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mutqin.core.settings.ThemeMode
import com.mutqin.data.QuranWarmup
import com.mutqin.data.StoreHolder
import com.mutqin.data.halaqa.HalaqaDeepLink
import com.mutqin.salah.SalahDeepLink
import com.mutqin.ui.MutqinApp
import com.mutqin.ui.theme.MutqinTheme

class MainActivity : ComponentActivity() {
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

            MutqinTheme(darkTheme = dark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    MutqinApp()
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
