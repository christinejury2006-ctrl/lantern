package com.crimsonlibrary.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComicDirectionButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun directionIsVisibleAndCanBeToggled() {
        var direction by mutableStateOf(ComicReadingDirection.LEFT_TO_RIGHT)
        compose.setContent {
            MaterialTheme {
                ComicDirectionButton(direction) {
                    direction = if (direction == ComicReadingDirection.LEFT_TO_RIGHT) ComicReadingDirection.RIGHT_TO_LEFT else ComicReadingDirection.LEFT_TO_RIGHT
                }
            }
        }
        compose.onNodeWithText("Reading: left to right").assertExists()
        compose.onNodeWithTag("comic-direction").performClick()
        compose.onNodeWithText("Reading: right to left").assertExists()
    }
}
