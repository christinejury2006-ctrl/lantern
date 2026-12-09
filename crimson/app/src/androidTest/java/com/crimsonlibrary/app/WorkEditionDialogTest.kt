package com.crimsonlibrary.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkEditionDialogTest {
    @get:Rule val compose = createComposeRule()
    private fun book(id: String, format: String) = ShelfItem(id, "Story", "Writer", "", null, "UNREAD", 0, 0, 0, 1, 0, 0, null, "", null, format, id, 10, id)

    @Test fun explicitLinkAndUnlinkAreSeparateFromOpeningEdition() {
        val a = book("a", "EPUB"); val b = book("b", "PDF")
        var linked by mutableStateOf(false)
        var opened = ""
        compose.setContent { MaterialTheme {
            OtherEditionsDialog(a, listOf(b), {}, { opened = it.id }, linkedIds = if (linked) setOf("a", "b") else emptySet(),
                onLink = { linked = true }, onUnlink = { linked = false })
        } }
        compose.onNodeWithTag("edition-link-b").performClick()
        compose.onNodeWithTag("edition-link-confirmation").assertExists()
        compose.onNodeWithTag("confirm-edition-link").performClick()
        compose.onNodeWithTag("edition-unlink-b").assertExists()
        compose.runOnIdle { assertEquals("", opened) }
        compose.onNodeWithTag("edition-b").performClick()
        compose.runOnIdle { assertEquals("b", opened) }
        compose.onNodeWithTag("edition-unlink-b").performClick()
        compose.onNodeWithTag("edition-link-b").assertExists()
    }
}
