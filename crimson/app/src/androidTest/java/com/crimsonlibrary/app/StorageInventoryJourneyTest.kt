package com.crimsonlibrary.app

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.fetchSemanticsNodes
import androidx.compose.ui.test.junit4.ComposeTestRule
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
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("storage-inventory").performClick()
                compose.waitUntil(12_000) {
                    compose.onAllNodesWithText("Originals and retained import stages:", substring = true)
                        .fetchSemanticsNodes().isNotEmpty() ||
                        compose.onAllNodesWithText("Could not finish measuring local storage in time.", substring = true)
                            .fetchSemanticsNodes().isNotEmpty()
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
