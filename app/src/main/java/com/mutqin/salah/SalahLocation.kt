package com.mutqin.salah

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import com.mutqin.core.salah.PrayerPlace
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * The device's answer to "where are you?".
 *
 * Deliberately **not** Google Play Services' fused provider: it would add a
 * dependency and a first-run Play Services handshake for one coordinate that
 * changes the timetable by a minute or two. `LocationManager` is on every
 * Android device, works with no Play Services, and its cached last-known fix is
 * usually all a prayer timetable needs.
 *
 * The strategy is cheap-first: use a recent last-known fix if there is one,
 * otherwise ask both GPS and the network for a single update and take the first
 * answer. A failure is a normal outcome (indoors, permission denied, airplane
 * mode) and returns `null`; the caller falls back to a chosen city rather than
 * showing an error the learner cannot act on.
 */
object SalahLocation {

    private const val LAST_FIX_MAX_AGE_MS = 10 * 60 * 1000L
    private const val FIX_TIMEOUT_MS = 12_000L

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** The best place we can name right now, or `null` if there is no fix. */
    suspend fun currentPlace(context: Context): PrayerPlace? {
        if (!hasPermission(context)) return null
        val fix = currentFix(context) ?: return null
        return withContext(Dispatchers.IO) {
            PrayerPlace(
                name = nameOf(context, fix.latitude, fix.longitude),
                latitude = fix.latitude,
                longitude = fix.longitude,
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentFix(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null

        // 1. A recent cached fix is almost always good enough, and it is instant.
        val cached = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }

        if (cached != null && System.currentTimeMillis() - cached.time <= LAST_FIX_MAX_AGE_MS) {
            return cached
        }

        // 2. Ask the network first (fast, indoor-friendly), then GPS. Both are
        // requested at once and the first usable answer wins.
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }

        val fresh = providers
            .map { provider -> awaitSingleFix(manager, provider, FIX_TIMEOUT_MS) }
            .filterNotNull()
            .maxByOrNull { it.time }

        // 3. A stale cached fix beats no answer at all: the timetable is still
        // for a place the learner was recently, and the UI says so.
        return fresh ?: cached
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun awaitSingleFix(
        manager: LocationManager,
        provider: String,
        timeoutMillis: Long,
    ): Location? = suspendCancellableCoroutine { continuation ->
        val handler = Handler(Looper.getMainLooper())
        var settled = false

        lateinit var listener: LocationListener

        fun settle(location: Location?) {
            if (settled) return
            settled = true
            handler.removeCallbacksAndMessages(null)
            runCatching { manager.removeUpdates(listener) }
            if (continuation.isActive) continuation.resume(location)
        }

        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = settle(location)
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit

            @Suppress("OVERRIDE_DEPRECATION")
            @Deprecated("Required by the interface below API 30.")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) =
                Unit
        }

        try {
            manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        } catch (e: SecurityException) {
            settle(null)
            return@suspendCancellableCoroutine
        } catch (e: IllegalArgumentException) {
            // Provider vanished between the enabled check and the request.
            settle(null)
            return@suspendCancellableCoroutine
        }

        handler.postDelayed({ settle(null) }, timeoutMillis)
        continuation.invokeOnCancellation { settle(null) }
    }

    /**
     * A human name for the fix.
     *
     * Reverse geocoding needs either a network or a bundled database, and on a
     * device with neither it throws or returns nothing. That is fine: the
     * coordinate string is a perfectly honest label, and it is what the qibla
     * card is computed from anyway.
     */
    @Suppress("DEPRECATION")
    private fun nameOf(context: Context, latitude: Double, longitude: Double): String {
        val fallback = PrayerPlace("", latitude, longitude).coordinates
        val geocoder = Geocoder(context, Locale.getDefault())
        if (!Geocoder.isPresent()) return fallback
        return runCatching {
            val address = geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
                ?: return fallback
            val locality = address.locality
                ?: address.subAdminArea
                ?: address.adminArea
                ?: return fallback
            val country = address.countryName
            if (country.isNullOrBlank() || country.equals(locality, ignoreCase = true)) {
                locality
            } else {
                "$locality, $country"
            }
        }.getOrDefault(fallback)
    }
}
