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

    @Test fun offlineVideoPlaysAndSkipExits() {
        assertTrue("Test requires animations enabled", ValueAnimator.areAnimatorsEnabled())
        // The splash has a watchdog delay. Compose's test clock otherwise jumps
        // directly to that timeout while waiting for idleness, before Android's
        // real-time media decoder can produce a frame.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            var showing by remember { mutableStateOf(true) }
            if (showing) CrimsonSplash { showing = false } else Text("Splash finished")
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("skip-splash").assertIsDisplayed()
        val position = AtomicInteger()
        var videoState = "not observed"
        try {
            compose.waitUntil(7_000) {
                compose.runOnIdle {
                    val found = videos(compose.activity.window.decorView)
                    val video = found.firstOrNull()
                    position.set(video?.currentPosition ?: 0)
                    videoState = "views=${found.size}, position=${video?.currentPosition}, duration=${video?.duration}, playing=${video?.isPlaying}"
                }
                position.get() >= 300
            }
        } catch (failure: Throwable) {
            throw AssertionError("Playback never advanced: $videoState", failure)
        }
        assertNoInternetNetwork(compose.activity)
        assertTrue("Splash video did not advance", position.get() >= 300)
        assertTrue(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(evidenceDir(), "splash-playing.png")))
        // The skip control stays out of the painting: its bottom edge must not reach the frame.
        // When the frame leaves a top band, the control must live inside that band and never on
        // the painting. A 16:9 window has almost no band, so the corner is all it can use.
        val skipBounds = compose.onNodeWithTag("skip-splash").getUnclippedBoundsInRoot()
        val frameBounds = compose.onNodeWithTag("crimson-splash-video").getUnclippedBoundsInRoot()
        if (frameBounds.top >= 60.dp) {
            assertTrue("Skip control must sit above the artwork: skip=$skipBounds frame=$frameBounds",
                skipBounds.bottom <= frameBounds.top + 1.dp)
        }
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
        compose.runOnIdle { assertTrue("Reduced motion should not create a video", videos(compose.activity.window.decorView).isEmpty()) }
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
