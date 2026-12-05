package com.crimsonlibrary.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.junit.Assert.assertFalse

internal fun assertNoInternetNetwork(context: Context) {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    fun hasInternet(): Boolean {
        val active = connectivity.activeNetwork
        return active != null && connectivity.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }
    val deadline = android.os.SystemClock.uptimeMillis() + 10000
    while (hasInternet() && android.os.SystemClock.uptimeMillis() < deadline) android.os.SystemClock.sleep(100)
    assertFalse("Device still has an internet-capable active network", hasInternet())
}
