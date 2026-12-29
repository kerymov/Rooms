package com.kerymov.data_core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.kerymov.domain_core.sync.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn

class AndroidNetworkMonitor(
    context: Context,
    applicationScope: CoroutineScope,
) : NetworkMonitor {

    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override val isOnline: Flow<Boolean> = callbackFlow {
        val cm = connectivityManager
        if (cm == null) {
            Log.w(TAG, "ConnectivityManager unavailable; defaulting network status to online")
            trySend(true)
            awaitClose { }
            return@callbackFlow
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // Intentionally do not query activeNetwork/getNetworkCapabilities synchronously here:
                // per Android ConnectivityManager docs, onCapabilitiesChanged immediately follows
                // onAvailable with authoritative capabilities.
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                trySend(networkCapabilities.isValidatedInternet())
            }

            override fun onLost(network: Network) {
                // On API 26-30+, activeNetwork may still briefly point to the just-lost network.
                // Emit false when activeNetwork is null or still equals the lost network; otherwise
                // inspect the replacement active network's capabilities.
                val active = cm.activeNetwork
                if (active == null || active == network) {
                    trySend(false)
                } else {
                    val isValidated = cm.getNetworkCapabilities(active)?.isValidatedInternet() == true
                    trySend(isValidated)
                }
            }

            override fun onUnavailable() {
                trySend(false)
            }
        }

        trySend(cm.isCurrentNetworkValidated())
        val registered = runCatching {
            cm.registerDefaultNetworkCallback(callback)
        }.onFailure { error ->
            Log.w(TAG, "Failed to register default network callback", error)
        }.isSuccess

        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }
        .distinctUntilChanged()
        .shareIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(
                stopTimeoutMillis = STOP_TIMEOUT_MS,
                replayExpirationMillis = 0L
            ),
            replay = 1
        )

    private fun ConnectivityManager.isCurrentNetworkValidated(): Boolean {
        val activeNetwork = activeNetwork ?: return false
        val capabilities = getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.isValidatedInternet()
    }

    private fun NetworkCapabilities.isValidatedInternet(): Boolean {
        return hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    internal companion object {
        const val TAG = "AndroidNetworkMonitor"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
