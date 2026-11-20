/**
 * Appearance preference.
 *
 * A persisted contract, so it lives in `core` with the other settings rather than
 * in SharedPreferences directly: `MutqinStore` is the Android adapter, and another
 * platform has to be able to store the same three-valued choice.
 *
 * [SYSTEM] is the default because most learners expect an app to follow the phone,
 * and a reading app that is bright at 2 a.m. because someone forgot a toggle is a
 * worse default than one that follows the device.
 */
package com.mutqin.core.settings

/** Which colour scheme the app draws with. */
enum class ThemeMode(val label: String, val detail: String) {
    SYSTEM(
        label = "System",
        detail = "Follow the phone's light or dark setting.",
    ),
    LIGHT(
        label = "Light",
        detail = "Warm parchment page, navy ink.",
    ),
    DARK(
        label = "Dark",
        detail = "Deep black-green page, turquoise ink, gold accents.",
    ),
}
