package com.crimsonlibrary.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BulkCollectionAssignmentTest {
    @Test fun oneCollectionCanBeAssignedToSeveralBooksWithoutChangingTheirFiles() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val collectionName = "Bulk test " + UUID.randomUUID().toString().take(8)
        val ids = (1..3).map { UUID.randomUUID().toString() }
        val originals = ids.mapIndexed { index, id ->
            val file = File(app.filesDir, "originals/$id").apply {
                parentFile!!.mkdirs()
                writeText("bulk collection fixture $index")
            }
            val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            dao.add(
                Book(id, "Collection fixture $index", "Test Author"),
                BookFile(UUID.randomUUID().toString(), id, "TXT", id, file.length(), hash)
            )
            file
        }
        try {
            assertTrue(dao.createCollection(collectionName))
            val collection = dao.collectionByName(collectionName)!!
            ids.forEach { dao.addToCollection(CollectionBook(collection.id, it)) }
            val members = dao.collectionMemberships().first().filter { it.collectionId == collection.id }
            assertEquals(ids.toSet(), members.map { it.bookId }.toSet())
            assertTrue(originals.all { it.isFile && it.length() > 0L })
            assertEquals(ids.size, dao.archiveBooks(ids))
            assertEquals(ids.toSet(), dao.archivedShelf().first().filter { it.id in ids }.map { it.id }.toSet())
            assertEquals(ids.size, dao.restoreArchivedBooks(ids))
            assertEquals(ids.toSet(), dao.shelf().first().filter { it.id in ids }.map { it.id }.toSet())
            ids.forEach { dao.removeFromCollection(collection.id, it) }
            assertFalse(dao.collectionMemberships().first().any { it.collectionId == collection.id })
        } finally {
            dao.collectionByName(collectionName)?.let { dao.deleteCollection(it.id) }
            ids.forEach { id ->
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
                File(app.filesDir, "originals/$id").delete()
            }
        }
    }
}
