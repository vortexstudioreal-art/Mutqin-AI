package com.mutqin.data.halaqa

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * A `mutqin://halaqa/join?code=ABCD2345` link, held until the Halaqa tab reads it.
 *
 * The link may arrive before the app has finished onboarding, or before the
 * learner has an account. Keeping it in memory instead of consuming it in
 * `MainActivity` means the join flow still has the code after sign-in, rather
 * than dropping the invitation on the floor.
 */
object HalaqaDeepLink {

    var pendingCode by mutableStateOf<String?>(null)
        private set

    fun accept(uri: Uri?) {
        if (uri == null) return
        if (uri.scheme?.lowercase(Locale.ROOT) != "mutqin") return
        val host = uri.host?.lowercase(Locale.ROOT) ?: return
        if (host != "halaqa") return

        val raw = uri.getQueryParameter("code") ?: return
        val clean = raw.trim().uppercase(Locale.ROOT)
        // Same alphabet and length the database check enforces.
        if (!clean.matches(Regex("^[A-Z2-9]{6,12}$"))) return
        pendingCode = clean
    }

    fun consume() {
        pendingCode = null
    }
}
