package com.crimsonlibrary.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrimsonSplashTest {
    @get:Rule val compose = createComposeRule()

    @Test fun artworkHasDescriptionAndContinueIsAvailable() {
        val finishes = AtomicInteger()
        // Keep the splash composed even after the callback to exercise its controls
        // independently of device decoder speed or reduced-motion settings.
        compose.setContent { CrimsonSplash(onFinished = { finishes.incrementAndGet() }) }
        compose.onNodeWithContentDescription("Crimson, beneath a blossoming tree").assertIsDisplayed()
        val before = finishes.get()
        compose.onNodeWithTag("skip-splash").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(finishes.get() > before) }
    }
}
