package com.crimsonlibrary.app

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageOverviewTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun separatesReadableOriginalsFromRecoveryAndIncludesDatabaseAndCache() = runTest {
        val files = File(temp.root, "files").apply { mkdirs() }
        val originals = File(files, "originals").apply { mkdirs() }
        val covers = File(files, "covers").apply { mkdirs() }
        val cache = File(temp.root, "cache").apply { mkdirs() }
        val database = File(temp.root, "databases/crimson-library.db").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(11))
        }

        File(originals, "book-id").writeBytes(ByteArray(100))
        File(originals, ".import-id.pending").writeBytes(ByteArray(7))
        File(originals, ".import-id.partial").writeBytes(ByteArray(13))
        File(originals, ".import-id.state").writeBytes(ByteArray(5))
        File(covers, "cover.png").writeBytes(ByteArray(17))
        File(covers, ".cover-id.tmp").writeBytes(ByteArray(4))
        File(cache, "reader-cache").writeBytes(ByteArray(19))
        File(database.path + "-wal").writeBytes(ByteArray(3))
        File(database.path + "-shm").writeBytes(ByteArray(2))

        val snapshot = inspectCrimsonStorage(files, cache, database)

        assertEquals(100L, snapshot.originalsBytes)
        assertEquals(1, snapshot.originalCount)
        assertEquals(17L, snapshot.coversBytes)
        assertEquals(11L + 3L + 2L, snapshot.databaseBytes)
        assertEquals(19L, snapshot.cacheBytes)
        assertEquals(7L + 13L + 5L + 4L, snapshot.recoveryBytes)
        assertEquals(4, snapshot.recoveryCount)
        assertEquals(100L + 17L + 11L + 3L + 2L + 7L + 13L + 5L + 4L, snapshot.retainedBytes)
        assertEquals(snapshot.retainedBytes + 19L, snapshot.appFootprintBytes)
    }

    @Test fun missingStorageDirectoriesAreReportedAsZero() = runTest {
        val files = File(temp.root, "empty-files").apply { mkdirs() }
        val cache = File(temp.root, "empty-cache").apply { mkdirs() }
        val database = File(temp.root, "missing/db.sqlite")
        val snapshot = inspectCrimsonStorage(files, cache, database)

        assertEquals(0L, snapshot.originalsBytes)
        assertEquals(0L, snapshot.coversBytes)
        assertEquals(0L, snapshot.databaseBytes)
        assertEquals(0L, snapshot.cacheBytes)
        assertEquals(0L, snapshot.recoveryBytes)
        assertEquals(0L, snapshot.appFootprintBytes)
    }
}
