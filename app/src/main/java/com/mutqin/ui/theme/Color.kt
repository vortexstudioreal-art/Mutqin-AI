package com.mutqin.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The app's palette, resolved for the theme that is currently active.
 *
 * ## Why every colour goes through here
 *
 * Screens used to import palette constants directly (`Ink`, `Cream`, `Primary`
 * …), which was fine while there was exactly one scheme. Adding a dark scheme
 * that way would mean editing fourteen files and never being sure one had been
 * missed. Instead the *names* stay the same and become theme lookups, so a
 * screen written against `Ink` is automatically correct in both themes.
 *
 * That is also why the properties below are `@Composable` getters: reading one
 * is a composition read of [LocalMutqinPalette], so switching the theme
 * recomposes exactly the parts of the UI that draw with colour.
 *
 * ## Light: "Ink & Parchment"
 *
 * Warm parchment page, white cards, deep indigo ink as the working colour, brass
 * demoted to ornament. Saturation is deliberately low — a reading app showing
 * long Arabic passages is easier on the eyes on a warm ground than on white, and
 * desaturated brass looks like metal rather than mustard.
 *
 * ## Dark: "Night Oil"
 *
 * The brief asked for a deep black-green ground, charcoal cards, turquoise
 * highlights and gold accents. Green-black rather than neutral black because it
 * keeps the parchment identity — the page is still warm-tinted, just after dark,
 * so the two themes read as the same app rather than two skins.
 *
 * Turquoise is brighter than the light theme's indigo because a *text* colour on
 * a near-black ground needs the luminance the indigo cannot give. Anything
 * sitting on top of it therefore uses [onPrimary], not white.
 */
@Immutable
data class MutqinPalette(
    // --- surfaces ---
    val cream: Color,
    val creamDeep: Color,
    val card: Color,
    val cardAlt: Color,
    // --- text ---
    val ink: Color,
    val inkSoft: Color,
    val inkFaint: Color,
    // --- primary: the working colour ---
    val primary: Color,
    val primaryDeep: Color,
    val primarySoft: Color,
    val primaryMid: Color,
    /** Content colour for anything filled with [primary]. */
    val onPrimary: Color,
    // --- brass: ornament only ---
    val gold: Color,
    val goldBright: Color,
    val goldDeep: Color,
    val goldWash: Color,
    // --- recitation state ---
    val correctGreen: Color,
    val correctGreenBg: Color,
    val weakAmber: Color,
    val weakAmberBg: Color,
    val wrongRed: Color,
    val wrongRedBg: Color,
    // --- lines ---
    val outline: Color,
    // --- tajweed ---
    val tajweedGhunnah: Color,
    val tajweedQalqalah: Color,
    val tajweedMadd: Color,
    /**
     * True for the dark scheme.
     *
     * Most differences between the two themes are expressible as colours, but a
     * few are structural: a white specular highlight reads as glass on parchment
     * and as a smear on charcoal, because on dark there is far less light to
     * catch. Those treatments ask this instead of guessing from a colour value.
     */
    val isDark: Boolean,
)

val LightPalette = MutqinPalette(
    cream = Color(0xFFF7F4ED),
    creamDeep = Color(0xFFEDE7DB),
    card = Color(0xFFFFFFFF),
    cardAlt = Color(0xFFF2EEE5),
    ink = Color(0xFF16222E),
    inkSoft = Color(0xFF5C6A78),
    inkFaint = Color(0xFF94A0AC),
    primary = Color(0xFF1F3B57),
    primaryDeep = Color(0xFF142838),
    primarySoft = Color(0xFFE6ECF2),
    primaryMid = Color(0xFF2E567C),
    onPrimary = Color(0xFFFFFFFF),
    gold = Color(0xFFA9873F),
    goldBright = Color(0xFFC0A15C),
    goldDeep = Color(0xFF7A6122),
    goldWash = Color(0xFFF1EBDE),
    correctGreen = Color(0xFF2F7D5A),
    correctGreenBg = Color(0xFFE3EFE8),
    weakAmber = Color(0xFFB07A16),
    weakAmberBg = Color(0xFFFBF0D8),
    wrongRed = Color(0xFFBF3F35),
    wrongRedBg = Color(0xFFFBE4E1),
    outline = Color(0xFFE2DCD0),
    tajweedGhunnah = Color(0xFF1F6F8B),
    tajweedQalqalah = Color(0xFF6A4C93),
    tajweedMadd = Color(0xFFA6553A),
    isDark = false,
)

val DarkPalette = MutqinPalette(
    // Deep black-green, not neutral black: the page keeps the parchment warmth
    // in hue, so the app still looks like itself after dark.
    cream = Color(0xFF0B1411),
    creamDeep = Color(0xFF16211D),
    card = Color(0xFF16211D),
    cardAlt = Color(0xFF1C2A24),
    ink = Color(0xFFE8EFEA),
    inkSoft = Color(0xFF9DAFA7),
    inkFaint = Color(0xFF7E8F88),
    primary = Color(0xFF3FC4A6),
    // Selected nav text has to be the *bright* end of the scale in dark, which
    // is the opposite of light mode's "deep means emphasised".
    primaryDeep = Color(0xFFA9EFDC),
    primarySoft = Color(0xFF16332C),
    primaryMid = Color(0xFF2F8F7C),
    onPrimary = Color(0xFF06231C),
    gold = Color(0xFFD9B96B),
    goldBright = Color(0xFFE8CE8F),
    goldDeep = Color(0xFFB08F45),
    goldWash = Color(0xFF241F14),
    correctGreen = Color(0xFF5FCF9B),
    correctGreenBg = Color(0xFF12291F),
    weakAmber = Color(0xFFE3B455),
    weakAmberBg = Color(0xFF2C2416),
    wrongRed = Color(0xFFE9806F),
    wrongRedBg = Color(0xFF2E1714),
    outline = Color(0xFF2A3934),
    tajweedGhunnah = Color(0xFF5AB6D6),
    tajweedQalqalah = Color(0xFFA98BD0),
    tajweedMadd = Color(0xFFD08A6A),
    isDark = true,
)

/**
 * The palette in force. Defaults to light so a preview or a test never has to
 * provide one; [MutqinTheme] always overrides it.
 */
val LocalMutqinPalette = staticCompositionLocalOf { LightPalette }

// --- surfaces ---
val Cream: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.cream
val CreamDeep: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.creamDeep
val Card: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.card
val CardAlt: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.cardAlt

// --- text ---
val Ink: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.ink
val InkSoft: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.inkSoft
val InkFaint: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.inkFaint

// --- primary ---
val Primary: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.primary
val PrimaryDeep: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.primaryDeep
val PrimarySoft: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.primarySoft
val PrimaryMid: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.primaryMid

// --- brass ---
val Gold: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.gold
val GoldBright: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.goldBright
val GoldDeep: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.goldDeep
val GoldWash: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.goldWash

// --- recitation state ---
val CorrectGreen: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.correctGreen
val CorrectGreenBg: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.correctGreenBg
val WeakAmber: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.weakAmber
val WeakAmberBg: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.weakAmberBg
val WrongRed: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.wrongRed
val WrongRedBg: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.wrongRedBg

// --- lines ---
val OutlineWarm: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.outline

/** Content colour for anything filled with [Primary]. */
val OnPrimary: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.onPrimary

/** True when the dark scheme is active. See [MutqinPalette.isDark]. */
val IsDarkTheme: Boolean @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.isDark

// --- tajweed ---
val TajweedGhunnah: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.tajweedGhunnah
val TajweedQalqalah: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.tajweedQalqalah
val TajweedMadd: Color @Composable @ReadOnlyComposable get() = LocalMutqinPalette.current.tajweedMadd

// --- aliases kept from the web port ---
// These are the names the recitation code was written against. They are plain
// forwarders so a rename never has to touch a call site.
val SuccessText: Color @Composable @ReadOnlyComposable get() = CorrectGreen
val MistakeText: Color @Composable @ReadOnlyComposable get() = WrongRed
val WeakText: Color @Composable @ReadOnlyComposable get() = WeakAmber
val MutedInk: Color @Composable @ReadOnlyComposable get() = InkSoft
val SurfaceWarm: Color @Composable @ReadOnlyComposable get() = CardAlt
val Ivory: Color @Composable @ReadOnlyComposable get() = Cream

/**
 * State colour for one recitation word status.
 *
 * Composable because the grade colours are theme lookups now — the same red on a
 * parchment page would be too dark to read on a black-green one.
 */
@Composable
@ReadOnlyComposable
fun recitationColorFor(state: String, accent: Color, ink: Color): Color = when (state) {
    "correct" -> CorrectGreen
    "weak" -> WeakAmber
    "missed" -> WrongRed
    "current" -> accent
    else -> ink
}
