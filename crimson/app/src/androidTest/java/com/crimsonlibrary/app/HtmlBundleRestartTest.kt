package com.crimsonlibrary.app

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class HtmlBundleRestartTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun restoresPositionAndBookmarkAfterForceStop() {
        org.junit.Assume.assumeTrue("Requires force-stop fixture harness", InstrumentationRegistry.getArguments().getString("verifyHtmlRestart") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext; assertNoInternetNetwork(app)
        val dao = LibraryDatabase.get(app).library(); val book = runBlocking { dao.shelf().first().first { it.title == "Offline garden" } }
        val mark = runBlocking { dao.bookmarks(book.id).first().first() }; assertTrue(mark.position >= 500)
        assertEquals("html:site/chapters/second.htm",mark.locator)
        assertEquals("html:site/chapters/second.htm",runBlocking { dao.getBook(book.id)!!.epubLocator })
        fun find(view: View): WebView? {
            if (view is WebView) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
            return null
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Offline garden")); compose.onNodeWithText("Offline garden").performClick(); compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { var y = 0; var url = ""; scenario.onActivity { val web = find(it.window.decorView); y = web?.scrollY ?: 0; url = web?.url.orEmpty() }; y >= 500 && url.contains("second.htm") }
                scenario.onActivity { find(it.window.decorView)?.scrollTo(0, 0) }
                compose.onNodeWithText("Bookmarks").performClick(); compose.onNodeWithText(mark.label).performClick()
                compose.waitUntil(20000) { var y = 0; scenario.onActivity { y = find(it.window.decorView)?.scrollY ?: 0 }; y >= 500 }
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir,"originals/${book.relativePath}").delete()
        }
    }
}
