package com.mutqin.salah

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * A tapped Salah reminder: `mutqin://salah`.
 *
 * A Compose state rather than a one-shot flag because the tap can arrive while
 * the app is already running (`SingleTop` delivers it to `onNewIntent`). A plain
 * boolean set there would be invisible to the navigation graph, and the
 * notification would appear to do nothing until the app was restarted.
 *
 * It is held, not consumed in `MainActivity`, for the same reason the Halaqa
 * invite is: a learner can tap a reminder before finishing onboarding, and the
 * intention should survive the gate rather than be swallowed by it.
 */
object SalahDeepLink {

    var pending by mutableStateOf(false)
        private set

    fun accept(uri: Uri?) {
        if (uri == null) return
        if (uri.scheme?.lowercase(Locale.ROOT) != "mutqin") return
        if (uri.host?.lowercase(Locale.ROOT) != "salah") return
        pending = true
    }

    fun consume() {
        pending = false
    }
}
