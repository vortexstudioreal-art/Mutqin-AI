package com.mutqin.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.mutqin.R

/**
 * Typography.
 *
 * Arabic body text uses [FontFamily.Serif] deliberately. The web app loaded
 * Amiri from Google Fonts; bundling it as an Android font resource is the next
 * step (see `app/src/main/res/font/`). Serif is the correct fallback because it
 * is the only family that reliably renders the Quranic diacritic stack without
 * collisions.
 */
/**
 * Latin display face.
 *
 * The headings used `FontFamily.Serif`, which on Android resolves to the stock
 * system serif — serviceable, but it is the same face every other app shows, and
 * it was a large part of why the screens read as "plain". Amiri is already
 * bundled for the Quran text and carries a proper Latin alphabet with real
 * calligraphic bones, so headings now come from the same hand as the Arabic.
 */
private val DisplaySerif = FontFamily(
    Font(R.font.amiri_regular, FontWeight.Normal),
    Font(R.font.amiri_regular, FontWeight.Bold),
)

val MutqinTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = DisplaySerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.5.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = DisplaySerif,
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        lineHeight = 34.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = DisplaySerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 27.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        // Matches the web app's `tracking-[0.3em]` small-caps labels.
        letterSpacing = 3.sp,
    ),
)

/**
 * The bundled Quranic face.
 *
 * **Amiri Quran**, not the system font. Verified by parsing its `cmap` table
 * rather than assumed — it carries:
 *
 * - **U+06DD ARABIC END OF AYAH** — the real circled ayah marker, which is what
 *   puts the ayah number inside a circle inline with the text
 * - **U+FD3E / U+FD3F** — the ornate parentheses
 *
 * Android's system Arabic font has **none** of those, which is why earlier
 * builds rendered the marker as a plain number and why `﴿ ﴾` was rejected as
 * an option: those are Presentation Forms-B and are simply absent.
 *
 * The normal face is now the King Fahd Glorious Quran Printing Complex HAFS
 * face, the same Uthmanic script used by the Madinah print. Amiri remains the
 * bold fallback; its Quran face is kept for devices that cannot shape the
 * KFGQPC font. Both are bundled, so the page works fully offline.
 */
val QuranFont = FontFamily(
    Font(R.font.kfgqpc_hafs, FontWeight.Normal),
    Font(R.font.amiri_regular, FontWeight.Bold),
)

/**
 * Style for Quranic text.
 *
 * The web app used `leading-[2.45]` to `leading-[2.6]`. That is not padding —
 * Arabic tashkeel stack several marks deep above and below the base letters and
 * collide at normal line heights. Do not "tidy" this value; it is load-bearing.
 *
 * The tall measure still matters with Amiri, which is a *Quranic* face designed
 * around a stacked diacritic system rather than a general naskh.
 */
val QuranTextStyle = TextStyle(
    fontFamily = QuranFont,
    fontSize = 26.sp,
    lineHeight = 64.sp,
    fontWeight = FontWeight.Normal,
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
    ),
)