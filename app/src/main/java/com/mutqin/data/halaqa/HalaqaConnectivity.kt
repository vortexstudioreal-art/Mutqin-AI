package com.mutqin.data.halaqa

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Whether the phone has a connection that can actually carry an upload.
 *
 * `NET_CAPABILITY_INTERNET` alone is not enough: a captive portal or a Wi-Fi
 * network with no route advertises it and then fails every request. Requiring
 * `VALIDATED` means the Halaqa screen says "Online" only when a request has a
 * chance of succeeding, which is the only reading of the badge that is useful.
 */
fun Context.isOnline(): Boolean {
    val manager = getSystemService(ConnectivityManager::class.java) ?: return false
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

/**
 * Connection changes, as a flow of booleans.
 *
 * The initial value is emitted before the callback is registered, so a screen
 * that opens while offline never shows a hopeful "Online" frame first. Only
 * transitions matter to the caller: a reconnect flushes the Halaqa queue, and a
 * drop flips the badge.
 */
fun connectivityFlow(context: Context): Flow<Boolean> = callbackFlow {
    val app = context.applicationContext
    val manager = app.getSystemService(ConnectivityManager::class.java)
    if (manager == null) {
        trySend(false)
        awaitClose { }
        return@callbackFlow
    }

    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            trySend(app.isOnline())
        }

        override fun onLost(network: Network) {
            trySend(app.isOnline())
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            trySend(app.isOnline())
        }
    }

    val request = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()

    trySend(app.isOnline())
    runCatching { manager.registerNetworkCallback(request, callback) }
    awaitClose { runCatching { manager.unregisterNetworkCallback(callback) } }
}.distinctUntilChanged()

/** The current connection state, recomposed whenever the network changes. */
@Composable
fun rememberOnlineState(): Boolean {
    val context = LocalContext.current
    val online by produceState(initialValue = context.isOnline(), context) {
        connectivityFlow(context).collect { value = it }
    }
    return online
}
