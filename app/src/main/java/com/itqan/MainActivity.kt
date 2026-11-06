package com.itqan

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
import com.itqan.core.settings.ThemeMode
import com.itqan.data.StoreHolder
import com.itqan.ui.ItqanApp
import com.itqan.ui.theme.ItqanTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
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

            ItqanTheme(darkTheme = dark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    ItqanApp()
                }
            }
        }
    }
}
