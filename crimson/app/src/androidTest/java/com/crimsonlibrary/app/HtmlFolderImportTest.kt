package com.crimsonlibrary.app

import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class HtmlFolderImportTest {
    @Test fun copiesAndVerifiesNestedTreeAndRejectsUnsafeNames() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext; assertNoInternetNetwork(app)
        val root = File(app.cacheDir, "html-tree-fixture").apply { mkdirs() }
        val tree = DocumentsContract.buildTreeDocumentUri("${app.packageName}.test.htmltree", "root")
        val dao = LibraryDatabase.get(app).library()
        val index = File(root,"index.htm").apply { writeText("<title>Folder garden</title><a href='chapter/page.html'>Next</a><link rel='stylesheet' href='assets/style.css'>") }
        File(root,"assets").mkdirs(); File(root,"assets/style.css").writeText("body { color: green }")
        File(root,"chapter").mkdirs(); File(root,"chapter/page.html").writeText("<p>Nested page</p>")
        var book: ShelfItem? = null
        try {
            val result = runBlocking { HtmlFolderImporter.import(app, tree, LocalImporter(app,dao)) }
            assertTrue(result,result.startsWith("Imported:")); assertTrue(index.isFile)
            book = runBlocking { dao.shelf().first().first { it.title == "Folder garden" } }
            assertEquals("HTML_BUNDLE",book!!.format)
            ZipFile(File(app.filesDir,"originals/${book!!.relativePath}")).use { zip ->
                assertNotNull(zip.getEntry("index.htm")); assertNotNull(zip.getEntry("assets/style.css")); assertNotNull(zip.getEntry("chapter/page.html"))
            }
            File(root,"unsafe").writeText("not allowed")
            val rejected = runBlocking { HtmlFolderImporter.import(app, tree, LocalImporter(app,dao)) }
            assertTrue(rejected,rejected.contains("Unsafe folder name")); assertTrue(index.isFile)
        } finally {
            book?.let { LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(it.id)); File(app.filesDir,"originals/${it.relativePath}").delete() }
            root.deleteRecursively()
        }
    }
}
