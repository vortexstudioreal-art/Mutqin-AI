package com.mutqin.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Material's colour scheme, derived from [MutqinPalette].
 *
 * Only the slots Material components actually use are mapped. Everything the app
 * draws itself reads the palette directly, so this exists for the stock widgets
 * (radio buttons, progress bars, text fields) to match rather than to be a
 * second source of truth.
 */
private fun materialScheme(p: MutqinPalette, dark: Boolean) = if (dark) {
    darkColorScheme(
        primary = p.primary,
        onPrimary = p.onPrimary,
        primaryContainer = p.primarySoft,
        onPrimaryContainer = p.primaryDeep,
        secondary = p.gold,
        onSecondary = p.cream,
        secondaryContainer = p.goldWash,
        onSecondaryContainer = p.goldDeep,
        tertiary = p.correctGreen,
        onTertiary = p.cream,
        background = p.cream,
        onBackground = p.ink,
        surface = p.card,
        onSurface = p.ink,
        surfaceVariant = p.cardAlt,
        onSurfaceVariant = p.inkSoft,
        surfaceContainer = p.creamDeep,
        outline = p.outline,
        outlineVariant = p.outline,
        error = p.wrongRed,
        onError = p.cream,
        errorContainer = p.wrongRedBg,
        onErrorContainer = p.wrongRed,
        scrim = Color.Black,
    )
} else {
    lightColorScheme(
        primary = p.primary,
        onPrimary = p.onPrimary,
        primaryContainer = p.primarySoft,
        onPrimaryContainer = p.primaryDeep,
        secondary = p.gold,
        onSecondary = Color.White,
        secondaryContainer = p.goldWash,
        onSecondaryContainer = p.goldDeep,
        tertiary = p.correctGreen,
        onTertiary = Color.White,
        background = p.cream,
        onBackground = p.ink,
        surface = p.card,
        onSurface = p.ink,
        surfaceVariant = p.cardAlt,
        onSurfaceVariant = p.inkSoft,
        surfaceContainer = p.creamDeep,
        outline = p.outline,
        outlineVariant = p.outline,
        error = p.wrongRed,
        onError = Color.White,
        errorContainer = p.wrongRedBg,
        onErrorContainer = p.wrongRed,
        scrim = Color.Black,
    )
}

@Composable
fun MutqinTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // The icons in the status and navigation bars have to be inverted
            // against the page, or the clock disappears on a parchment page and
            // glows white-on-black in dark mode.
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalMutqinPalette provides palette) {
        MaterialTheme(
            colorScheme = materialScheme(palette, darkTheme),
            typography = MutqinTypography,
            content = content,
        )
    }
}
