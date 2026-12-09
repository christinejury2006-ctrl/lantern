package com.crimsonlibrary.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OtherEditionsDialogTest {
    @get:Rule val compose = createComposeRule()
    private fun book(id: String, format: String) = ShelfItem(id, "Story", "Writer", "", null, "UNREAD", 0, 0, 0, 1, 0, 0, null, "", null, format, id, 10, id)

    @Test fun userCanSelectASeparateSuggestedEdition() {
        val original = book("one", "EPUB")
        val pdf = book("two", "PDF")
        var selected = ""
        compose.setContent { MaterialTheme { OtherEditionsDialog(original, listOf(pdf), {}, { selected = it.id }) } }
        compose.onNodeWithText("Possible other editions").assertExists()
        compose.onNodeWithTag("edition-two").performClick()
        compose.runOnIdle { assertEquals("two", selected) }
    }
}
