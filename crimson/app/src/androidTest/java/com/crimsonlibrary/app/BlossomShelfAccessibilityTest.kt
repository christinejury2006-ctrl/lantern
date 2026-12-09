package com.crimsonlibrary.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BlossomShelfAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun shelfControlsAndBookCardsRemainInteractiveOverDecorativeBackground() {
        val book = ShelfItem(
            id = "book-1", title = "A real book", author = "Author", description = "",
            coverPath = null, status = "READING", position = 10, lastOpened = 1, positionRevision = 1,
            importedAt = 1, progressPercent = 10, epubScrollOffset = 0, epubLocator = null,
            series = "", seriesNumber = null, format = "PDF", relativePath = "book-1", bytes = 10, sha256 = "a".repeat(64)
        )
        var selected by mutableStateOf("")
        val filesDir = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        compose.setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize()) {
                    LibraryShelf(listOf(book), "", emptySet(), filesDir, emptyList(), emptyList(), onSelect = { selected = it.id })
                }
            }
        }
        compose.onNodeWithTag("shelf-controls").assertExists()
        compose.onNodeWithTag("shelf-grid").assertExists()
        compose.onNodeWithTag("book-card-book-1").assertExists().performClick()
        compose.runOnIdle { assertEquals("book-1", selected) }
    }
}
