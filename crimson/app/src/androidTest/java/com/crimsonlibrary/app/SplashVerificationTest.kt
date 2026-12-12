package com.crimsonlibrary.app

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opted in by the dedicated offline emulator job, which sets animator scale per test. */
@RunWith(AndroidJUnit4::class)
class SplashVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun onlyInDedicatedJob() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("splashVerification") == "true")
        assertNoInternetNetwork(compose.activity)
    }

    private fun videos(view: View): List<VideoView> {
        val children = if (view is ViewGroup) (0 until view.childCount).flatMap { videos(view.getChildAt(it)) } else emptyList()
        return (if (view is VideoView) listOf(view) else emptyList()) + children
    }

    private fun evidenceDir(): File = File(checkNotNull(compose.activity.getExternalFilesDir(null)), "splash-evidence").apply { mkdirs() }

    @Test fun offlineTreePaintsAndSkipExits() {
        assertTrue("Test requires animations enabled", ValueAnimator.areAnimatorsEnabled())
        // The splash has a watchdog delay. Compose's test clock otherwise jumps straight to
        // that timeout while waiting for idleness.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            var showing by remember { mutableStateOf(true) }
            if (showing) CrimsonSplash { showing = false } else Text("Splash finished")
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("skip-splash").assertIsDisplayed()
        compose.waitUntil(7_000) {
            compose.onAllNodesWithTag("crimson-splash-art").fetchSemanticsNodes().isNotEmpty()
        }
        val art = compose.onNodeWithTag("crimson-splash-art").getUnclippedBoundsInRoot()
        val splashRoot = compose.onNodeWithTag("crimson-splash").getUnclippedBoundsInRoot()
        assertTrue("The tree must be cut by the bottom edge: art=$art root=$splashRoot",
            art.bottom >= splashRoot.bottom - 1.dp)
        assertTrue("The tree must start against the left edge", art.left <= splashRoot.left + 1.dp)
        assertNoInternetNetwork(compose.activity)
        assertTrue(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(evidenceDir(), "splash-playing.png")))
        // The control lives in the top corner, clear of the wordmark and of the canopy.
        val skipBounds = compose.onNodeWithTag("skip-splash").getUnclippedBoundsInRoot()
        assertTrue("Skip control must stay a small corner affordance", (skipBounds.right - skipBounds.left) <= 120.dp)
        // Let the control finish fading in, then capture the settled splash as evidence.
        android.os.SystemClock.sleep(2_200)
        compose.waitForIdle()
        assertTrue(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            .takeScreenshot(File(evidenceDir(), "splash-skip-visible.png")))
        compose.onNodeWithTag("skip-splash").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Splash finished").assertIsDisplayed()
    }

    @Test fun offlineReducedMotionShowsStillAndContinues() {
        assertFalse("Test requires animations disabled", ValueAnimator.areAnimatorsEnabled())
        val finished = AtomicInteger()
        // Keep the still on screen after completion so both rendering and the
        // timeout callback can be checked without racing the next screen.
        compose.setContent { CrimsonSplash { finished.incrementAndGet() } }
        compose.onNodeWithContentDescription("Crimson, beneath a blossoming tree").assertIsDisplayed()
        compose.runOnIdle { assertTrue("Reduced motion should not create a video surface", videos(compose.activity.window.decorView).isEmpty()) }
        assertTrue(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(evidenceDir(), "splash-reduced-motion.png")))
        compose.waitUntil(6_000) { finished.get() > 0 }
        assertNoInternetNetwork(compose.activity)
    }

    @Test fun systemRendersLauncherIcon() {
        val context = compose.activity
        val icon = context.packageManager.getApplicationIcon(context.packageName)
        assertNotNull(icon)
        // Render the drawable returned by the device PackageManager, including
        // its adaptive mask. This is not a screenshot of a particular launcher.
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, bitmap.width, bitmap.height)
        icon.draw(Canvas(bitmap))
        File(evidenceDir(), "launcher-device-render.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2) != 0)
    }
}
