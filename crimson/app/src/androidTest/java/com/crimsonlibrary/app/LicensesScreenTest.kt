package com.crimsonlibrary.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end check that the licence bundle is reachable from the shelf and readable
 * on a device: the entry point exists, every catalogued document is listed, a text can be
 * opened and is the packaged text, and the screen can be backed out of and closed.
 *
 * The dialog is a separate Compose window, so waits target dialog text rather than a
 * single root (see StorageInventoryJourneyTest for the same constraint).
 */
@RunWith(AndroidJUnit4::class)
class LicensesScreenTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun licenceBundleIsReachableAndReadable() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitShelfAfterOnboarding()
            compose.waitForIdle()

            // "Licences" sits at the end of a horizontally scrollable row: an off-screen
            // node can be clicked without opening anything, so scroll it in first.
            compose.onNodeWithTag("open-licenses").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("open-licenses").performClick()
            val opened = runCatching {
                compose.waitUntil(10000) { dialogTitleShown() }
            }.isSuccess
            if (!opened) {
                compose.onNodeWithTag("open-licenses").performScrollTo().performClick()
            }
            compose.waitUntil(10000) { dialogTitleShown() }

            // Every catalogued document must be listed; a missing row means the packaged
            // set and the catalogue have drifted apart.
            LicenseBundle.documents.forEach { document ->
                compose.onNodeWithTag("license-doc-" + document.asset).assertExists()
            }

            // The index opens and shows text that can only come from the packaged asset.
            compose.onNodeWithTag("license-doc-" + LicenseBundle.INDEX).performScrollTo().performClick()
            compose.waitUntil(15000) { licenceTextShown() }
            assertTrue(
                "Notices index text was not rendered",
                compose.onAllNodesWithText("THIRD-PARTY LICENCES AND NOTICES", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            )

            // Back returns to the list, another document opens, and Close dismisses.
            compose.onNodeWithText("Back").performClick()
            compose.onNodeWithTag("license-doc-apache-2.0.txt").performScrollTo().performClick()
            compose.waitUntil(15000) { licenceTextShown() }
            assertTrue(
                "Apache-2.0 text was not rendered",
                compose.onAllNodesWithText("Apache License", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            )
            compose.onNodeWithText("Back").performClick()
            compose.onNodeWithText("Close").performClick()
            compose.waitUntil(10000) { !dialogTitleShown() }
        }
    }

    @Test
    fun licenceRowsExposeAnAccessibleDescription() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitShelfAfterOnboarding()
            compose.waitForIdle()
            compose.onNodeWithTag("open-licenses").performScrollTo().performClick()
            val opened = runCatching { compose.waitUntil(10000) { dialogTitleShown() } }.isSuccess
            if (!opened) compose.onNodeWithTag("open-licenses").performScrollTo().performClick()
            compose.waitUntil(10000) { dialogTitleShown() }
            // Screen readers need more than a bare title: the licence family and the
            // covered components are part of each row's description.
            compose.onNodeWithTag("license-doc-bsd-3-clause-readium.txt")
                .assertContentDescriptionContains("BSD-3-Clause", substring = true)
            compose.onNodeWithTag("license-doc-bsd-3-clause-readium.txt")
                .assertContentDescriptionContains("readium-shared", substring = true)
        }
    }

    private fun dialogTitleShown(): Boolean =
        compose.onAllNodesWithText("Licences and notices").fetchSemanticsNodes().isNotEmpty()

    private fun licenceTextShown(): Boolean =
        compose.onAllNodesWithTag("license-text").fetchSemanticsNodes().isNotEmpty()
}
