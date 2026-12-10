package com.crimsonlibrary.app.storage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crimsonlibrary.app.Book
import com.crimsonlibrary.app.BookFile
import com.crimsonlibrary.app.LibraryDatabase
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudEditionReconciliationTest {
    private fun manifest(id: String, hash: String, work: String?) = CloudLibraryManifest(
        schemaVersion = CloudLibraryManifest.EDITIONS_VERSION, bookId = id, originalObjectKey = id,
        originalSha256 = hash, originalSizeBytes = 12, displayName = "book.pdf", mimeType = "application/pdf",
        format = "PDF", title = "Cloud title", author = "Author", workId = work, updatedAtEpochMillis = 1)
    private fun remote(id: String, hash: String) = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "drive-$id", id,
        "book.pdf", "application/pdf", 12, hash, false, 1, "PDF")

    @Test fun choiceRequiresMatchingBytesAndUnchangedLocalDecision() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val dao = db.library(); val hash = "a".repeat(64); val cloudWork = UUID.randomUUID().toString()
            dao.add(Book("one", "Local title", "Author"), BookFile("file-one", "one", "PDF", "one.pdf", 12, hash))
            dao.add(Book("two", "Other", "Author"), BookFile("file-two", "two", "PDF", "two.pdf", 12, "b".repeat(64)))
            assertTrue(dao.linkEditions("one", "two"))
            val originalLink = dao.workEditionLink("one")!!.workId
            val entries = listOf(remote("one", hash) to manifest("one", hash, cloudWork))
            val proposal = CloudEditionReconciliation.find(dao, entries).single()
            assertEquals(originalLink, proposal.localWorkId)
            assertEquals(listOf("Other"), proposal.localPeers)
            assertEquals(cloudWork, proposal.cloudWorkId)
            assertEquals(originalLink, dao.workEditionLink("one")!!.workId)
            assertTrue(CloudEditionReconciliation.apply(dao, proposal))
            assertEquals(cloudWork, dao.workEditionLink("one")!!.workId)
            assertEquals(originalLink, dao.workEditionLink("two")!!.workId)
            assertFalse(CloudEditionReconciliation.apply(dao, proposal))
            assertTrue(CloudEditionReconciliation.find(dao, listOf(remote("one", "c".repeat(64)) to manifest("one", "c".repeat(64), null))).isEmpty())
            val unlink = CloudEditionReconciliation.find(dao, listOf(remote("one", hash) to manifest("one", hash, null))).single()
            assertTrue(CloudEditionReconciliation.apply(dao, unlink))
            assertNull(dao.workEditionLink("one"))
            assertNotNull(dao.getBook("one"))
        } finally { db.close() }
    }

    @Test fun duplicateOrLegacyBackupsNeverProposeChanges() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val dao = db.library(); val hash = "a".repeat(64); val work = UUID.randomUUID().toString()
            dao.add(Book("one", "Book", "Author"), BookFile("file", "one", "PDF", "one.pdf", 12, hash))
            val entry = remote("one", hash) to manifest("one", hash, work)
            assertTrue(CloudEditionReconciliation.find(dao, listOf(entry, entry)).isEmpty())
            val legacy = manifest("one", hash, null).copy(schemaVersion = CloudLibraryManifest.DEFAULT_VERSION)
            assertTrue(CloudEditionReconciliation.find(dao, listOf(remote("one", hash) to legacy)).isEmpty())
        } finally { db.close() }
    }
}
