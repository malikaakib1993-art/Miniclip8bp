package com.example.eightballai

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * The screen guide must never help in an online match, so it only runs while the phone is offline.
 * If the state cannot be read, the phone counts as online.
 */
class OfflineLock(private val context: Context, private val onOnline: () -> Unit) {

    private val manager = context.getSystemService(ConnectivityManager::class.java)

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            showBlocked(context)
            onOnline()
        }
    }
    private var watching = false

    /** Calls [onOnline] on the main thread as soon as any internet connection appears. */
    fun watch() {
        if (watching) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        manager.registerNetworkCallback(request, callback, Handler(Looper.getMainLooper()))
        watching = true
    }

    fun stop() {
        if (watching) manager.unregisterNetworkCallback(callback)
        watching = false
    }

    companion object {
        @Suppress("DEPRECATION") // allNetworks also sees a network that is not the default one
        fun isOnline(context: Context): Boolean {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
            return manager.allNetworks.any {
                manager.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            }
        }

        fun showBlocked(context: Context) {
            Toast.makeText(
                context,
                "Internet is on, so the screen guide is locked. It never works in online matches.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}
