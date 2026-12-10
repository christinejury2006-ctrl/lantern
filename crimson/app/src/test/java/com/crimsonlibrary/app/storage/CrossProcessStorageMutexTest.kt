package com.crimsonlibrary.app.storage

import java.io.File
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossProcessStorageMutexTest {
    @Test fun holdsAnOperatingSystemFileLockForTheWholeMutation() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("crimson-storage-lock").toFile()
        val lockFile = File(root, "no-backup/storage.lock")
        val gate = CrossProcessStorageMutex().apply { configure(lockFile) }
        try {
            gate.withLock {
                val contender = FileChannel.open(
                    lockFile.toPath(),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE
                )
                try {
                    var blocked = false
                    try {
                        val lock = contender.tryLock()
                        blocked = lock == null
                        lock?.release()
                    } catch (_: OverlappingFileLockException) {
                        blocked = true
                    }
                    assertTrue("A second channel must not acquire the active OS lock.", blocked)
                } finally {
                    contender.close()
                }
            }

            FileChannel.open(
                lockFile.toPath(),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE
            ).use { channel ->
                assertNotNull("The OS lock must be released after the mutation.", channel.tryLock())
            }
        } finally {
            root.deleteRecursively()
        }
    }
}
