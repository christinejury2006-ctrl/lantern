package com.crimsonlibrary.app

import android.content.Context
import com.crimsonlibrary.app.storage.BookAccess
import com.crimsonlibrary.app.storage.discardCloudPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Permanent removal of a trashed book.
 *
 * Order is the whole point:
 * 1. The recorded Drive payload(s) are deleted. A provider failure leaves the catalogue,
 *    the local file and the manifest completely untouched.
 * 2. The book's own metadata objects are deleted: the catalogue manifest
 *    (`manifest:<bookId>`) and the uploaded cover (`cover:<bookId>`). A leftover manifest
 *    makes every later cloud discovery report a rejected entry; a leftover cover keeps the
 *    book's artwork in the account. Device-wide objects (library state, listening queue)
 *    are deliberately left alone.
 * 3. Only then is the row removed (cascading to files, bookmarks, annotations, listening
 *    position and collection links) and finally only files this app owns.
 *
 * Remote deletion is idempotent at the provider (a missing object is treated as deleted),
 * so a purge interrupted between steps is safe to retry. Once the remote objects are gone
 * the local tail runs non-cancellably, so leaving the screen cannot strand a book whose
 * backup has already been deleted.
 */
object LibraryPurge {
    /**
     * Raised when a purge stops.
     *
     * [remoteCleanupStarted] is true only when at least one remote deletion was *confirmed*.
     * It is false when nothing remote was confirmed deleted — which includes the ambiguous
     * case where a DELETE request may have reached the provider but its response was lost.
     * Callers must therefore never render a false "nothing was removed" claim against the
     * account; the messages already say what is certain (the device is unchanged) and that
     * retrying is safe, because a copy that is already gone counts as deleted.
     */
    class PurgeException(message: String, val remoteCleanupStarted: Boolean = false) : Exception(message)

    data class Result(val removedFiles: Int, val leftoverFiles: Int)

    suspend fun purge(
        context: Context,
        dao: LibraryDao,
        book: ShelfItem,
        filesDir: File,
        cacheDir: File,
        deleteRemote: suspend (CloudCopy) -> Unit = { throw PurgeException("This build cannot remove cloud backups.") },
        deleteAuxiliary: suspend (bookId: String) -> Unit = {}
    ): Result {
        if (dao.libraryStateOf(book.id) != "TRASHED") {
            throw PurgeException("Move the book to Trash before deleting it permanently.")
        }
        val lease = BookAccess.purge(context, book.id)
            ?: throw PurgeException("This book is open or a position save is still running. Close it and try again.")
        try {
            val cloudCopies = dao.cloudCopiesForBook(book.id)
            // A book has at most one recorded copy (CloudCopy is keyed by bookId); iterate
            // defensively and note that each provider deletion is idempotent.
            for (copy in cloudCopies) {
                try {
                    deleteRemote(copy)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: PurgeException) {
                    throw failure
                } catch (failure: Exception) {
                    // A DELETE whose response never arrived may still have been applied, so the
                    // only certain claim is about this device. Retrying is safe either way.
                    throw PurgeException(
                        "The Google Drive copy could not be confirmed deleted " +
                            "(${failure.message ?: "provider error"}). Nothing on this device was removed; " +
                            "delete again to retry — a copy that is already gone counts as deleted."
                    )
                }
            }
            // Only a book with a recorded cloud copy owns remote metadata objects, so a purely
            // local delete must never need the network or the provider.
            if (cloudCopies.isNotEmpty()) {
                try {
                    deleteAuxiliary(book.id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: PurgeException) {
                    throw failure
                } catch (failure: Exception) {
                    // The payload is already gone at this point; saying "nothing was removed"
                    // here would be false.
                    throw PurgeException(
                        "The Google Drive book file was deleted, but its catalogue entry or cover was not " +
                            "(${failure.message ?: "provider error"}). The book is still in Trash and everything on " +
                            "this device is intact; delete it again to finish cleaning up Drive.",
                        remoteCleanupStarted = true
                    )
                }
            }
            return try {
                withContext(NonCancellable) { removeLocalCopy(context, dao, book, filesDir, cacheDir) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (cloudCopies.isEmpty()) throw failure
                throw PurgeException(
                    "The Drive copy is already deleted, but the book could not be removed from this device " +
                        "(${failure.message ?: "storage error"}). It is still in Trash; delete it again to finish.",
                    remoteCleanupStarted = true
                )
            }
        } finally {
            lease.close()
        }
    }

    /** Runs only after remote cleanup succeeded, so it must not be abandoned halfway. */
    private suspend fun removeLocalCopy(
        context: Context,
        dao: LibraryDao,
        book: ShelfItem,
        filesDir: File,
        cacheDir: File
    ): Result {
        val allFiles = withContext(Dispatchers.IO) { dao.allFiles() }
        val originals = dao.filesForBook(book.id).mapNotNull { file ->
            ownedOriginal(filesDir, file.relativePath)
                ?.takeIf { candidate -> allFiles.count { it.relativePath == file.relativePath } == 1 && candidate.isFile }
        }
        val cover = book.coverPath
            ?.takeIf { isSupportedOwnedCoverPath(it) }
            ?.let { existingOwnedCover(filesDir, it) }
            ?.takeIf { dao.otherBooksWithCover(book.coverPath!!, book.id) == 0 }

        val removed = dao.deleteBooksPermanently(listOf(book.id))
        if (removed != 1) throw PurgeException("The book could not be removed from the library. Refresh and try again.")

        val leftovers = withContext(Dispatchers.IO) {
            runCatching { discardCloudPayload(cacheDir, book.id) }
            if (book.format == "AUDIO_BUNDLE") runCatching { AudioBundle.clearCachedTracks(context, book.id) }
            (originals + listOfNotNull(cover)).count { !it.delete() && it.exists() }
        }
        val owned = originals.size + (if (cover != null) 1 else 0)
        return Result(removedFiles = owned - leftovers, leftoverFiles = leftovers)
    }

    /** Resolve a stored relative path only when it is a direct child of the private originals directory. */
    private fun ownedOriginal(filesDir: File, relativePath: String): File? {
        if (relativePath.isBlank() || File(relativePath).isAbsolute || relativePath.contains("..")) return null
        val root = File(filesDir, "originals").canonicalFile
        val candidate = File(root, relativePath).canonicalFile
        return candidate.takeIf { it.parentFile == root }
    }
}
