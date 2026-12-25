package com.wfsproject.wetubestream.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Cheap "is there any network at all" signal. Only the absence of a network counts as offline;
 * a slow or captive network still reports online so we never show a false banner.
 */
object Connectivity {
    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online
    val isOnline: Boolean get() = _online.value

    private var cm: ConnectivityManager? = null
    private var registered = false

    @Synchronized
    fun start(context: Context) {
        if (registered) return
        val manager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        cm = manager
        _online.value = currentlyOnline(manager)
        registered = runCatching {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _online.value = hasInternet(manager.getNetworkCapabilities(network))
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    _online.value = hasInternet(caps)
                }

                override fun onLost(network: Network) {
                    _online.value = currentlyOnline(manager)
                }
            })
        }.isSuccess
    }

    /** Re-read the real state (Retry button); the callback may lag on some devices. */
    fun recheck(): Boolean {
        val manager = cm ?: return isOnline
        return currentlyOnline(manager).also { _online.value = it }
    }

    private fun currentlyOnline(manager: ConnectivityManager): Boolean = runCatching {
        hasInternet(manager.getNetworkCapabilities(manager.activeNetwork))
    }.getOrDefault(true)

    private fun hasInternet(caps: NetworkCapabilities?): Boolean =
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    const val OFFLINE_ERROR = "No internet connection"
}
