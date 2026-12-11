package com.crimsonlibrary.app

import android.content.Context
import com.crimsonlibrary.app.storage.BookAccess
import com.crimsonlibrary.app.storage.discardCloudPayload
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
    class PurgeException(message: String) : Exception(message)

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
            for (copy in cloudCopies) {
                try {
                    deleteRemote(copy)
                } catch (failure: PurgeException) {
                    throw failure
                } catch (failure: Exception) {
                    throw PurgeException(
                        "The Google Drive backup could not be deleted (${failure.message ?: "provider error"}). Nothing was removed."
                    )
                }
            }
            // Only a book with a recorded cloud copy owns remote metadata objects, so a purely
            // local delete must never need the network or the provider.
            if (cloudCopies.isNotEmpty()) {
                try {
                    deleteAuxiliary(book.id)
                } catch (failure: PurgeException) {
                    throw failure
                } catch (failure: Exception) {
                    throw PurgeException(
                        "The Google Drive catalogue entry or cover could not be deleted (${failure.message ?: "provider error"}). Nothing was removed."
                    )
                }
            }
            return withContext(NonCancellable) { removeLocalCopy(context, dao, book, filesDir, cacheDir) }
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
