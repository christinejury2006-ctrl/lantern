package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.os.Looper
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class HtmlBundleJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun find(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
        return null
    }
    @Test fun offlineBundleRendersAssetsAndRestoresPosition() {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext
        assertNoInternetNetwork(app) // Drive permission is present, but this journey must work with no network.
        val dao = LibraryDatabase.get(app).library(); val source = File(app.cacheDir, "html-bundle.zip")
        ZipOutputStream(source.outputStream()).use { zip ->
            fun add(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            val html = """<html><head><title>Offline garden</title><meta name="viewport" content="width=device-width, initial-scale=1"><link rel="stylesheet" href="assets/style.css"></head><body><h1>Offline garden</h1><img src="assets/picture.png"><a style="display:block" href="https://example.invalid/">External blocked</a><a style="display:block" href="chapters/second.htm">Go to chapter</a><div class="long">Keep reading offline</div></body></html>"""
            add("site/index.html", html.toByteArray())
            add("site/chapters/second.htm", "<html><head><title>Chapter Two</title><link rel='stylesheet' href='../assets/style.css'></head><body><h1>Second chapter</h1><img src='../assets/picture.png'><div class='long'>More offline reading</div></body></html>".toByteArray())
            val font = File("/system/fonts/Roboto-Regular.ttf")
            assertTrue("Emulator fixture font unavailable",font.isFile)
            add("site/assets/font.ttf",font.readBytes())
            add("site/assets/style.css", "@font-face { font-family: LocalFixture; src: url(font.ttf); } body { margin: 0; background: rgb(23,145,72); font-family: LocalFixture; } img { width: 200px; height: 200px; } .long { height: 2500px; }".toByteArray())
            val image = Bitmap.createBitmap(50,50,Bitmap.Config.ARGB_8888); image.eraseColor(Color.rgb(200,35,50))
            val out = ByteArrayOutputStream(); image.compress(Bitmap.CompressFormat.PNG,100,out); image.recycle(); add("site/assets/picture.png",out.toByteArray())
        }
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/html-bundle.zip")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "Offline garden" } }
        var success = false
        try {
            assertTrue(source.delete()); assertTrue(File(app.filesDir,"originals/${book.relativePath}").exists())
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun open() {
                    compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Offline garden"))
                    val titleNode = compose.onNodeWithText("Offline garden").fetchSemanticsNode()
                    val cardNode = compose.onNodeWithTag("book-card-${book.id}").fetchSemanticsNode()
                    compose.onNodeWithText("Offline garden").performClick()
                    try { compose.onNodeWithText("Read").performClick() }
                    catch (failure: AssertionError) {
                        throw AssertionError("Shelf click failed; title=${titleNode.boundsInRoot}, card=${cardNode.boundsInRoot}; tree=${compose.onRoot(useUnmergedTree = true).printToString()}", failure)
                    }
                    compose.waitUntil(30000) { compose.onAllNodesWithTag("html-bundle-webview").fetchSemanticsNodes().isNotEmpty() }
                }
                open()
                val deadline = SystemClock.uptimeMillis() + 30000; var good = false; var snapshot = false; var diagnostic = ""
                while (SystemClock.uptimeMillis() < deadline && !good) {
                    compose.waitForIdle()
                    if (!snapshot && SystemClock.uptimeMillis() > deadline - 25000) {
                        android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("screencap -p /sdcard/html-debug.png")).use { it.readBytes() }; snapshot = true
                    }
                    val image = inst.uiAutomation.takeScreenshot(); var green = 0; var red = 0
                    if (image != null) { for (y in 0 until image.height step 4) for (x in 0 until image.width step 4) {
                        val px = image.getPixel(x,y); if (kotlin.math.abs(Color.red(px)-23)<10 && kotlin.math.abs(Color.green(px)-145)<10 && kotlin.math.abs(Color.blue(px)-72)<10) green++
                        if (kotlin.math.abs(Color.red(px)-200)<10 && kotlin.math.abs(Color.green(px)-35)<10 && kotlin.math.abs(Color.blue(px)-50)<10) red++
                    }; image.recycle() }; good = green > 200 && red > 200; if (!good) SystemClock.sleep(100)
                }
                if (!good) {
                    scenario.onActivity { activity ->
                        val v = find(activity.window.decorView)
                        diagnostic = "view=${v?.width}x${v?.height} shown=${v?.isShown} url=${v?.url} progress=${v?.progress} contentHeight=${v?.contentHeight} root=${activity.window.decorView.width}x${activity.window.decorView.height}"
                    }
                }
                assertTrue("CSS background and local image pixels must be visible: $diagnostic", good)
                var web: WebView? = null; scenario.onActivity { web = find(it.window.decorView) }
                assertNotNull(web)
                compose.onNodeWithText("Bookmark").performClick()
                compose.waitUntil(10000) { runBlocking { dao.bookmarks(book.id).first().isNotEmpty() } }
                val device = androidx.test.uiautomator.UiDevice.getInstance(inst)
                val external = device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("External blocked")), 10000)
                assertNotNull("External link not visible", external); external.click()
                SystemClock.sleep(500)
                scenario.onActivity { val url = find(it.window.decorView)?.url.orEmpty(); assertTrue("External navigation changed page to $url", url.contains("index.html")) }
                val link = device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("Go to chapter")), 10000)
                assertNotNull("Internal link not visible", link); link.click()
                compose.waitUntil(30000) { var url = ""; scenario.onActivity { url = find(it.window.decorView)?.url.orEmpty() }; url.contains("second.htm") }
                compose.waitUntil(20000) { runBlocking { dao.getBook(book.id)?.epubLocator == "html:site/chapters/second.htm" } }
                SystemClock.sleep(800)
                scenario.onActivity { web!!.scrollTo(0, 800) }
                compose.waitUntil(20000) { runBlocking { dao.getBook(book.id)!!.position >= 500 } }
                compose.onNodeWithText("Bookmark").performClick()
                compose.waitUntil(10000) { runBlocking { dao.bookmarks(book.id).first().size == 2 } }
                compose.onNodeWithText("Bookmarks").performClick()
                compose.onNodeWithText("index.html", substring = true).performClick()
                compose.waitUntil(20000) { var url = ""; scenario.onActivity { url = find(it.window.decorView)?.url.orEmpty() }; url.contains("index.html") }
                compose.onNodeWithText("Bookmarks").performClick()
                compose.onNodeWithText("second.htm", substring = true).performClick()
                compose.waitUntil(20000) { var y = 0; var url = ""; scenario.onActivity { val w = find(it.window.decorView); y = w?.scrollY ?: 0; url = w?.url.orEmpty() }; y >= 500 && url.contains("second.htm") }
                compose.onNodeWithText("← Library").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                open()
                compose.waitUntil(20000) { var y = 0; scenario.onActivity { y = find(it.window.decorView)?.scrollY ?: 0 }; y >= 500 }
                scenario.onActivity { find(it.window.decorView)?.scrollTo(0,0) }
                compose.onNodeWithText("Bookmarks").performClick()
                compose.onNodeWithText("second.htm", substring = true).performClick()
                compose.waitUntil(20000) { var y = 0; scenario.onActivity { y = find(it.window.decorView)?.scrollY ?: 0 }; y >= 500 }
                assertNoInternetNetwork(app)
            }
            success = true
        } finally {
            if (!success || InstrumentationRegistry.getArguments().getString("retainHtmlForRestart") != "true") {
                LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
            }
            source.delete()
        }
    }

    @Test fun webViewFactoryMarshalsConstructionToMainLooper() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val executor = Executors.newSingleThreadExecutor()
        var view: WebView? = null
        try {
            view = executor.submit<WebView> {
                createOnMainLooper {
                    assertSame(Looper.getMainLooper(), Looper.myLooper())
                    WebView(app)
                }
            }.get(10, TimeUnit.SECONDS)
            // An unattached View may have no handler; the factory assertion above
            // checks the actual construction thread.
        } finally {
            view?.let { created -> inst.runOnMainSync { created.stopLoading(); created.destroy() } }
            executor.shutdownNow()
        }
    }

    @Test fun recoveryReconstructsFromJournaledVerifiedZip() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = LibraryDatabase.get(app).library(); val id = java.util.UUID.randomUUID().toString()
        val root = File(app.filesDir, "originals").apply { mkdirs() }; val stage = File(root, ".$id.partial")
        ZipOutputStream(stage.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("index.html")); zip.write("<title>Recovered HTML bundle</title><p>Recoverable text</p>".toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("assets/a.css")); zip.write("body { color: red }".toByteArray()); zip.closeEntry()
        }
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(stage.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }
        ImportJournal.write(root, PendingImport(id, "Recovered HTML bundle", "HTML_BUNDLE", stage.length(), hash, sourceVerified = true))
        try {
            val issues = runBlocking { LocalImporter(app, dao).recover() }
            val item = runBlocking { dao.shelf().first().firstOrNull { it.id == id } }
            assertNotNull("Journal did not recover: $issues", item)
            val dest = File(root, id); assertTrue(dest.isFile); assertFalse(ImportJournal.path(root,id).exists())
            val cache = File(app.cacheDir, "html-recovery-$id")
            try { val info = HtmlBundle.extract(dest, cache); assertEquals("Recovered HTML bundle", info.title); assertTrue(File(cache, "assets/a.css").isFile) } finally { cache.deleteRecursively() }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            File(root,id).delete(); stage.delete(); ImportJournal.path(root,id).delete()
        }
    }
}
