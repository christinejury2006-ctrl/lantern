package com.crimsonlibrary.app

import android.animation.ValueAnimator
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phone-sized layout evidence for the shelf.
 *
 * The reported problem was crowding and unreadable text over the blossom artwork. This test
 * pins the structural fixes: the controls live on their own opaque panel, the count row and
 * the grid never overlap the controls, and the empty state is a readable card. Screenshots are
 * written next to the splash evidence so CI can be inspected instead of relying on the claim.
 */
@RunWith(AndroidJUnit4::class)
class ShelfPhoneLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun book(id: String, title: String) = ShelfItem(
        id = id, title = title, author = "Crimson Author", description = "",
        coverPath = null, status = "READING", position = 10, lastOpened = 1, positionRevision = 1,
        importedAt = 1, progressPercent = 10, epubScrollOffset = 0, epubLocator = null,
        series = "", seriesNumber = null, format = "EPUB", relativePath = id, bytes = 10,
        sha256 = "a".repeat(64)
    )

    /**
     * Capture the composed shelf window itself.
     *
     * UiDevice screen capture returned a black frame on this emulator image when the test window
     * had not taken the display focus, so the evidence is rendered from the view hierarchy.
     */
    private fun captureTo(name: String) {
        val file = evidence(name)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.FileOutputStream(file).use { out ->
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)) { "Could not encode $name" }
        }
        bitmap.recycle()
        check(file.length() > 0L) { "Empty evidence file $name" }
    }

    private fun evidence(name: String): File {
        val dir = File(checkNotNull(compose.activity.getExternalFilesDir(null)), "shelf-evidence").apply { mkdirs() }
        return File(dir, name)
    }

    @Test fun phoneShelfSeparatesControlsCountAndGrid() {
        val filesDir = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        val shelf = listOf(book("book-1", "A very long blossom title that needs two lines"),
            book("book-2", "Short"), book("book-3", "Third"))
        compose.setContent {
            MaterialTheme(colorScheme = crimsonDarkColorScheme()) {
                Column(Modifier.fillMaxSize()) {
                    LibraryShelf(shelf, "", emptySet(), filesDir, emptyList(), emptyList(), onSelect = {})
                }
            }
        }
        compose.onNodeWithTag("shelf-controls").assertIsDisplayed()
        compose.onNodeWithTag("shelf-count").assertIsDisplayed()
        compose.onNodeWithTag("shelf-grid").assertIsDisplayed()

        val controls = compose.onNodeWithTag("shelf-controls").getUnclippedBoundsInRoot()
        val count = compose.onNodeWithTag("shelf-count").getUnclippedBoundsInRoot()
        val grid = compose.onNodeWithTag("shelf-grid").getUnclippedBoundsInRoot()
        assertTrue("Controls must not overlap the count row", controls.bottom <= count.top + 1.dp)
        assertTrue("The count row must not overlap the book grid", count.bottom <= grid.top + 1.dp)
        assertTrue("The control panel must be a full-width surface", (controls.right - controls.left) > 300.dp)

        compose.onNodeWithTag("book-card-book-1").assertIsDisplayed()
        captureTo("shelf-phone-populated.png")
    }

    @Test fun phoneEmptyShelfUsesAReadableCard() {
        val filesDir = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        compose.setContent {
            MaterialTheme(colorScheme = crimsonDarkColorScheme()) {
                Column(Modifier.fillMaxSize()) {
                    LibraryShelf(emptyList(), "", emptySet(), filesDir, emptyList(), emptyList(), onSelect = {})
                }
            }
        }
        compose.onNodeWithTag("shelf-empty-state").assertIsDisplayed()
        compose.onNodeWithText("Your shelf is empty. Import books from your device to begin.").assertIsDisplayed()
        compose.onNodeWithTag("shelf-count").assertIsDisplayed()
        val empty = compose.onNodeWithTag("shelf-empty-state").getUnclippedBoundsInRoot()
        val panel = compose.onNodeWithTag("shelf-controls").getUnclippedBoundsInRoot()
        assertTrue("The empty state must sit below the controls", empty.top >= panel.bottom)
        captureTo("shelf-phone-empty.png")
    }

    /** The splash must keep the approved 720x1260 frame un-cropped and un-stretched. */
    @Test fun splashFrameKeepsApprovedAspectRatioAndSkipStaysInTheCorner() {
        assumeTrue("Video framing needs animations enabled", ValueAnimator.areAnimatorsEnabled())
        compose.setContent { MaterialTheme(colorScheme = crimsonDarkColorScheme()) { CrimsonSplash { } } }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("crimson-splash-video").fetchSemanticsNodes().isNotEmpty()
        }
        val videoBounds = compose.onNodeWithTag("crimson-splash-video").getUnclippedBoundsInRoot()
        val skip = compose.onNodeWithTag("skip-splash").getUnclippedBoundsInRoot()
        val root = compose.onNodeWithTag("crimson-splash").getUnclippedBoundsInRoot()

        val videoWidth = videoBounds.right - videoBounds.left
        val videoHeight = videoBounds.bottom - videoBounds.top
        val rootWidth = root.right - root.left
        val rootHeight = root.bottom - root.top
        val ratio = videoWidth.value / videoHeight.value
        assertTrue("Splash frame ratio $ratio must remain 720/1260", kotlin.math.abs(ratio - (720f / 1260f)) < 0.01f)
        assertTrue("The skip control must stay a small corner affordance", (skip.right - skip.left) <= 120.dp)
        assertTrue("The skip control must stay in the top eighth of the screen",
            skip.top - root.top <= rootHeight * 0.125f)
        assertTrue("The skip control must not extend over the artwork's lower half",
            skip.bottom < root.top + rootHeight * 0.5f)
        assertTrue(videoWidth <= rootWidth + 1.dp)
        assertTrue(videoHeight <= rootHeight + 1.dp)
    }
}
