package com.crimsonlibrary.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.junit.Assert.assertFalse

internal fun assertNoInternetNetwork(context: Context) {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    fun hasValidatedInternet(): Boolean {
        val active = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(active) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
    fun activeNetworkDescription(): String {
        val active = connectivity.activeNetwork ?: return "activeNetwork=null"
        val capabilities = connectivity.getNetworkCapabilities(active) ?: return "activeNetwork=$active capabilities=null"
        val transports = buildList {
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("wifi")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cellular")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ethernet")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("vpn")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("bluetooth")
        }
        return "activeNetwork=$active transports=$transports internet=${capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)} validated=${capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)}"
    }
    val deadline = android.os.SystemClock.uptimeMillis() + 15000
    while (hasValidatedInternet() && android.os.SystemClock.uptimeMillis() < deadline) android.os.SystemClock.sleep(100)
    assertFalse("Device still has a validated internet connection: ${activeNetworkDescription()}", hasValidatedInternet())
}
