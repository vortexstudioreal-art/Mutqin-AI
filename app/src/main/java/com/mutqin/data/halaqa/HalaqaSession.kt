package com.mutqin.data.halaqa

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mutqin.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.Locale

/** The signed-in person behind a Halaqa profile. */
data class HalaqaUser(
    val id: String,
    val email: String,
    val displayName: String,
)

/**
 * Email/password auth against the project's Supabase GoTrue endpoint.
 *
 * ## Why this is not the Supabase SDK
 *
 * The app's only network dependency before Halaqa was `HttpURLConnection`, and
 * the Halaqa surface is six small calls. Pulling in `supabase-kt` would add
 * Ktor, its engines and another serialization stack to a 58 MB APK whose main
 * payload is an on-device speech model. The auth protocol is stable and small:
 * sign up, password grant, refresh grant, sign out.
 *
 * ## Session storage
 *
 * Tokens live in private SharedPreferences. That is not hardware-backed storage,
 * so this is honest about what it protects: a token that is already readable on
 * a rooted phone. The refresh token is revocable server-side and signing out
 * revokes it, which limits the damage; the publishable key in the APK cannot
 * read another user's rows because every table is guarded by RLS.
 */
class HalaqaSession private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("mutqin.halaqa", Context.MODE_PRIVATE)

    private val baseUrl = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY.trim()

    /** False when the build was made without the project keys. */
    val configured: Boolean get() = baseUrl.isNotEmpty() && anonKey.isNotEmpty()

    var user by mutableStateOf(loadUser())
        private set

    private var accessToken: String? = prefs.getString(KEY_ACCESS, null)
    private var refreshToken: String? = prefs.getString(KEY_REFRESH, null)
    private var expiresAtMillis: Long = prefs.getLong(KEY_EXPIRES, 0L)

    private val refreshLock = Mutex()

    val isSignedIn: Boolean get() = user != null

    // --- auth ---------------------------------------------------------------

    /**
     * Create an account.
     *
     * Returns `null` when Supabase accepted the account but wants the email
     * confirmed first — that is not an error, and showing "failed" would send a
     * learner to retry a sign-up that already worked.
     */
    suspend fun signUp(
        email: String,
        password: String,
        displayName: String,
    ): Result<HalaqaUser?> = attempt {
        requireConfigured()
        val body = JSONObject()
            .put("email", email.trim().lowercase(Locale.ROOT))
            .put("password", password)
            .put("data", JSONObject().put("display_name", displayName.trim()))
        val reply = withContext(Dispatchers.IO) {
            HalaqaHttp.request(
                method = "POST",
                url = "$baseUrl/auth/v1/signup",
                headers = publicHeaders(),
                body = body.toString(),
            )
        }
        if (!reply.ok) throw HalaqaException(HalaqaHttp.message(reply))

        // A null session means "confirm your email first". That is success, not
        // failure: the profile trigger already has the display name from `data`.
        readSession(JSONObject(reply.body))
    }

    suspend fun signIn(email: String, password: String): Result<HalaqaUser> = attempt {
        requireConfigured()
        val body = JSONObject()
            .put("email", email.trim().lowercase(Locale.ROOT))
            .put("password", password)
        val reply = withContext(Dispatchers.IO) {
            HalaqaHttp.request(
                method = "POST",
                url = "$baseUrl/auth/v1/token?grant_type=password",
                headers = publicHeaders(),
                body = body.toString(),
            )
        }
        if (!reply.ok) throw HalaqaException(HalaqaHttp.message(reply))
        readSession(JSONObject(reply.body)) ?: throw HalaqaException(
            "Signed in, but the server returned no session. Try again.",
        )
    }

    suspend fun signOut() {
        val token = accessToken
        if (token != null && configured) {
            runCatching {
                withContext(Dispatchers.IO) {
                    HalaqaHttp.request(
                        method = "POST",
                        url = "$baseUrl/auth/v1/logout",
                        headers = authHeaders(token),
                    )
                }
            }
        }
        clearSession()
    }

    /** Change the name the circle sees, on the server and in the local cache. */
    suspend fun updateDisplayName(name: String): Result<Unit> = attempt {
        val trimmed = name.trim()
        if (trimmed.length !in 1..60) throw HalaqaException("A name is 1–60 characters.")
        val token = validToken() ?: throw HalaqaException("Sign in first.")
        val body = JSONObject().put("display_name", trimmed)
        val reply = withContext(Dispatchers.IO) {
            HalaqaHttp.request(
                method = "PATCH",
                url = "$baseUrl/rest/v1/profiles?id=eq.${user?.id.orEmpty()}",
                headers = authHeaders(token) + ("Prefer" to "return=minimal"),
                body = body.toString(),
            )
        }
        if (!reply.ok) throw HalaqaException(HalaqaHttp.message(reply))
        user = user?.copy(displayName = trimmed)
        prefs.edit().putString(KEY_NAME, trimmed).apply()
    }

    /**
     * A bearer token that will not expire during the next minute.
     *
     * The lookup is serialised because several screens can ask at once; without
     * the lock two refreshes race and the loser can overwrite the winner with a
     * token GoTrue has already rotated away.
     */
    suspend fun validToken(): String? {
        if (!configured) return null
        val token = accessToken ?: return null
        if (System.currentTimeMillis() < expiresAtMillis - 60_000L) return token

        return refreshLock.withLock {
            val current = accessToken
            if (current != null && System.currentTimeMillis() < expiresAtMillis - 60_000L) {
                return@withLock current
            }
            refresh()
        }
    }

    private suspend fun refresh(): String? {
        // Signed in with an access token but no way to renew it: the session is
        // over. Keeping it would leave a screen whose every request fails.
        val token = refreshToken ?: run {
            clearSession()
            return null
        }
        val body = JSONObject().put("refresh_token", token)
        val reply = try {
            withContext(Dispatchers.IO) {
                HalaqaHttp.request(
                    method = "POST",
                    url = "$baseUrl/auth/v1/token?grant_type=refresh_token",
                    headers = publicHeaders(),
                    body = body.toString(),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline is not a revoked session. Keep the refresh token, but tell
            // the caller why the request cannot proceed instead of pretending
            // the learner signed out.
            throw HalaqaException(
                if (HalaqaHttp.isOffline(e)) {
                    "No connection. Halaqa will sync when you are back online."
                } else {
                    e.message ?: "Could not renew the Halaqa session."
                },
            )
        }

        if (reply.code == 400 || reply.code == 401) {
            // The refresh token is gone or revoked: staying "signed in" would
            // leave a screen that can never load.
            clearSession()
            return null
        }
        if (!reply.ok) throw HalaqaException(HalaqaHttp.message(reply))

        if (readSession(JSONObject(reply.body)) == null) {
            clearSession()
            return null
        }
        return accessToken
    }

    // --- headers and parsing ------------------------------------------------

    fun publicHeaders(): Map<String, String> = mapOf(
        "apikey" to anonKey,
        "Accept" to "application/json",
    )

    fun authHeaders(token: String): Map<String, String> = mapOf(
        "apikey" to anonKey,
        "Authorization" to "Bearer $token",
        "Accept" to "application/json",
    )

    private fun readSession(json: JSONObject): HalaqaUser? {
        val access = json.optString("access_token").takeIf { it.isNotBlank() } ?: return null
        val refresh = json.optString("refresh_token").takeIf { it.isNotBlank() }
        val expiresIn = json.optLong("expires_in", 3600L).coerceAtLeast(60L)
        val userJson = json.optJSONObject("user")

        val id = userJson?.optString("id").orEmpty().takeIf { it.isNotBlank() }
            ?: user?.id
            ?: return null
        val email = userJson?.optString("email").orEmpty().takeIf { it.isNotBlank() }
            ?: user?.email
            ?: ""
        val metadataName = userJson
            ?.optJSONObject("user_metadata")
            ?.optString("display_name")
            .orEmpty()
            .trim()
        val current = user
        val name = metadataName.takeIf { it.isNotEmpty() }
            ?: current?.displayName
            ?: email.substringBefore('@').ifBlank { "Learner" }

        accessToken = access
        if (refresh != null) refreshToken = refresh
        expiresAtMillis = System.currentTimeMillis() + expiresIn * 1000L

        prefs.edit()
            .putString(KEY_ACCESS, access)
            .putString(KEY_REFRESH, refreshToken)
            .putLong(KEY_EXPIRES, expiresAtMillis)
            .putString(KEY_USER_ID, id)
            .putString(KEY_EMAIL, email)
            .putString(KEY_NAME, name)
            .apply()

        val next = HalaqaUser(id = id, email = email, displayName = name)
        user = next
        return next
    }

    private fun loadUser(): HalaqaUser? {
        val id = prefs.getString(KEY_USER_ID, null) ?: return null
        val token = prefs.getString(KEY_ACCESS, null) ?: return null
        if (token.isBlank()) return null
        return HalaqaUser(
            id = id,
            email = prefs.getString(KEY_EMAIL, null).orEmpty(),
            displayName = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }
                ?: "Learner",
        )
    }

    private fun clearSession() {
        accessToken = null
        refreshToken = null
        expiresAtMillis = 0L
        user = null
        prefs.edit().clear().apply()
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun requireConfigured() {
        if (!configured) throw HalaqaException(
            "Halaqa is not configured in this build. Add MUTQIN_SUPABASE_URL and " +
                "MUTQIN_SUPABASE_ANON_KEY to local.properties.",
        )
    }

    companion object {
        private const val KEY_ACCESS = "access_token"
        private const val KEY_REFRESH = "refresh_token"
        private const val KEY_EXPIRES = "expires_at"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_EMAIL = "email"
        private const val KEY_NAME = "display_name"

        @Volatile
        private var instance: HalaqaSession? = null

        fun get(context: Context): HalaqaSession =
            instance ?: synchronized(this) {
                instance ?: HalaqaSession(context).also { instance = it }
            }
    }
}

/** A message the UI can show verbatim. */
class HalaqaException(message: String) : Exception(message)
