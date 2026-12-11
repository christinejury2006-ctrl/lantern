package com.crimsonlibrary.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class StorageInventoryJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun inventoryDialogMeasuresLocalFilesWithoutChangingThem() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        app.getSharedPreferences("crimson_google_books_discovery", 0).edit()
            .putStringSet("genre_ids", setOf("fantasy"))
            .putString("subjects", "Fantasy")
            .apply()
        val fixture = File(app.filesDir, "originals/storage-inventory-journey-fixture.bin")
        fixture.parentFile?.mkdirs()
        fixture.writeBytes(ByteArray(4096) { (it % 251).toByte() })
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                // Recovery audits and retained-stage reconciliation run before the shelf
                // becomes interactive. Use the shared onboarding-aware readiness helper
                // instead of a 15-second optimistic wait that flakes on cold emulators.
                compose.awaitShelfAfterOnboarding()
                compose.waitForIdle()
                // "Local files" is the fourth button in a horizontally scrollable row
                // and is off-screen on narrow emulators. Scroll it into view before
                // clicking; a click on an off-screen node never opens the dialog and
                // the content wait below times out waiting for text that never appears.
                compose.onNodeWithTag("storage-inventory").performScrollTo().assertIsDisplayed()
                compose.onNodeWithTag("storage-inventory").performClick()
                // Confirm the dialog itself opened. The header row scrolls horizontally and
                // a tap can be swallowed while the shelf is still settling on a cold
                // emulator, so retry the tap once before treating it as a product failure.
                val opened = runCatching {
                    compose.waitUntil(10000) {
                        compose.onAllNodesWithText("Local storage snapshot").fetchSemanticsNodes().isNotEmpty()
                    }
                }.isSuccess
                if (!opened) {
                    compose.onNodeWithTag("storage-inventory").performScrollTo().performClick()
                }
                // The scanner has an 8s UI timeout plus composition overhead.
                compose.waitUntil(30000) {
                    compose.onAllNodesWithText("Local storage snapshot").fetchSemanticsNodes().isNotEmpty()
                }
                val measured = runCatching {
                    compose.waitUntil(30000) {
                        compose.onAllNodesWithText("Originals and retained import stages:", substring = true)
                            .fetchSemanticsNodes().isNotEmpty() ||
                            compose.onAllNodesWithText("Could not finish measuring local storage in time.", substring = true)
                                .fetchSemanticsNodes().isNotEmpty()
                    }
                }
                if (measured.isFailure) {
                    // Surface what the dialog actually shows instead of only a timeout.
                    throw AssertionError(
                        "Inventory dialog never resolved: " +
                            compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 20)
                    )
                }
                compose.onNodeWithText("Originals and retained import stages:", substring = true).assertExists()
                compose.onNodeWithText("Approximate snapshot, not a storage limit.", substring = true).assertExists()
                assertTrue("Inventory fixture must remain untouched.", fixture.isFile && fixture.length() == 4096L)
                compose.onNodeWithText("Close").performClick()
            }
        } finally {
            fixture.delete()
            fixture.parentFile?.let { parent -> if (parent.listFiles().isNullOrEmpty()) parent.delete() }
        }
    }
}
