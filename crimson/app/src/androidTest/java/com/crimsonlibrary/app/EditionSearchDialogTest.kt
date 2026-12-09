package com.crimsonlibrary.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditionSearchDialogTest {
    @get:Rule val compose = createComposeRule()
    private fun book(id: String, title: String) = ShelfItem(id, title, "Writer", "", null, "UNREAD", 0, 0, 0, 1, 0, 0, null, "", null, "PDF", id, 10, id)

    @Test fun searchAllowsDifferentTitleAndRequiresExplicitConfirmation() {
        val anchor = book("a", "Original")
        val other = book("b", "Translated title")
        var linked = ""
        compose.setContent { MaterialTheme {
            OtherEditionsDialog(anchor, emptyList(), {}, {}, onLink = { linked = it.id },
                searchableBooks = listOf(anchor, other), shelfNames = mapOf("b" to "Archive"))
        } }
        compose.onNodeWithTag("edition-b").assertDoesNotExist()
        compose.onNodeWithTag("edition-search").performTextInput("translated")
        compose.onNodeWithTag("edition-b").assertExists()
        compose.onNodeWithText("PDF · Archive").assertExists()
        compose.onNodeWithTag("edition-link-b").performClick()
        compose.runOnIdle { assertEquals("", linked) }
        compose.onNodeWithTag("confirm-edition-link").performClick()
        compose.runOnIdle { assertEquals("b", linked) }
    }
}
