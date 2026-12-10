package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.StorageInventory
import java.io.File
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runInterruptible

/**
 * Serializes storage mutations inside this process and across Crimson processes.
 * The OS file lock is released automatically if the process dies.
 */
internal class CrossProcessStorageMutex {
    private val localMutex = Mutex()
    @Volatile private var lockFile: File? = null

    internal data class LockHandle(val channel: FileChannel, val fileLock: FileLock)

    fun configure(file: File) {
        val canonical = file.canonicalFile
        synchronized(this) {
            check(lockFile == null || lockFile == canonical) { "Storage lock path changed." }
            lockFile = canonical
        }
    }

    @PublishedApi
    internal suspend fun acquire(): LockHandle {
        localMutex.lock()
        try {
            val file = checkNotNull(lockFile) { "Storage mutation lock has not been configured." }
            check(file.parentFile?.exists() == true || file.parentFile?.mkdirs() == true) {
                "Could not create the storage lock directory."
            }
            val channel = withContext(Dispatchers.IO) {
                FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            }
            val fileLock = try {
                runInterruptible(Dispatchers.IO) { channel.lock() }
            } catch (failure: Throwable) {
                withContext(NonCancellable + Dispatchers.IO) { channel.close() }
                throw failure
            }
            return LockHandle(channel, fileLock)
        } catch (failure: Throwable) {
            localMutex.unlock()
            throw failure
        }
    }

    @PublishedApi
    internal suspend fun release(handle: LockHandle) {
        try {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { handle.fileLock.release() }
                handle.channel.close()
            }
        } finally {
            localMutex.unlock()
        }
    }

    /**
     * Inline to preserve the non-local returns supported by the previous Mutex.withLock
     * call sites. Do not mark action crossinline or convert it to a suspend lambda.
     */
    internal suspend inline fun <T> withLock(action: () -> T): T {
        val handle = acquire()
        try {
            return action()
        } finally {
            release(handle)
        }
    }
}

/**
 * Shared admission and mutation gate. Inventory and reservations remain process-local;
 * the file lock makes the critical read/check/write sections mutually exclusive across
 * processes, so each caller re-scans storage only after acquiring the OS lock.
 */
internal object StorageMutationGate {
    val mutex = CrossProcessStorageMutex()

    private var configuredRoots: Pair<String, String>? = null
    private var sharedCoordinator: StorageCoordinator? = null

    fun configure(filesDir: File, cacheDir: File, noBackupFilesDir: File) = synchronized(this) {
        val roots = filesDir.canonicalPath to cacheDir.canonicalPath
        check(configuredRoots == null || configuredRoots == roots) { "Storage coordinator root mismatch." }
        configuredRoots = roots
        mutex.configure(File(noBackupFilesDir, "crimson-storage-mutation.lock"))
    }

    fun coordinator(filesDir: File, cacheDir: File): StorageCoordinator = synchronized(this) {
        val roots = filesDir.canonicalPath to cacheDir.canonicalPath
        check(configuredRoots == null || configuredRoots == roots) { "Storage coordinator root mismatch." }
        sharedCoordinator ?: StorageCoordinator {
            StorageInventory.managedPayloadBytes(StorageInventory.scan(filesDir, cacheDir))
        }.also { configuredRoots = roots; sharedCoordinator = it }
    }
}
