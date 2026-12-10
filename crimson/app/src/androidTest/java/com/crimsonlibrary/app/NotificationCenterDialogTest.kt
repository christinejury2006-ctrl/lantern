package com.crimsonlibrary.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.crimsonlibrary.app.notifications.NotificationCenterDialog

@RunWith(AndroidJUnit4::class)
class NotificationCenterDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun settingsButtonOpensSystemNotificationChannelControls() {
        var opened by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                NotificationCenterDialog(
                    items = emptyList(),
                    onDismiss = {},
                    onRead = {},
                    onMarkAllRead = {},
                    onClear = {},
                    onSettings = { opened = true }
                )
            }
        }
        compose.onNodeWithText("Settings").performClick()
        compose.runOnIdle { assertTrue(opened) }
    }
}
