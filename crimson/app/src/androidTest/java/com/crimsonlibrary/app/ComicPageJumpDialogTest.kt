package com.crimsonlibrary.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComicPageJumpDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun invalidPageCannotBeSubmittedAndValidPageUsesZeroBasedIndex() {
        var selected = -1
        compose.setContent { MaterialTheme { ComicPageJumpDialog(1, 200, {}, { selected = it }) } }
        compose.onNodeWithTag("comic-page-input").performTextClearance()
        compose.onNodeWithTag("comic-page-input").performTextInput("201")
        compose.onNodeWithTag("comic-page-go").assertIsNotEnabled()
        compose.onNodeWithTag("comic-page-input").performTextClearance()
        compose.onNodeWithTag("comic-page-input").performTextInput("125")
        compose.onNodeWithTag("comic-page-go").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(124, selected) }
    }
}
