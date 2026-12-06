package com.crimsonlibrary.app

import android.content.pm.PackageManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineLaunchTest {
    @Test fun launchAndBackgroundWhenNetworkIsUnavailable() {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        @Suppress("DEPRECATION")
        val permissions = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertTrue("Drive and public discovery need INTERNET permission even though offline reading must still work.",
            permissions.contains(android.Manifest.permission.INTERNET))
        assertNoInternetNetwork(app)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { assertFalse(it.isFinishing); assertTrue(it.window != null) }
            assertNoInternetNetwork(app)
        }
    }
}
