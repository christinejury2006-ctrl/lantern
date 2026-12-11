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
 * Order matters: a recorded cloud backup is removed first through [deleteRemote], so a
 * provider failure leaves the catalogue and the local file completely untouched. Only
 * then is the row deleted (cascading to files, bookmarks, annotations and collection
 * links) and finally only the files this app owns are unlinked. Files outside the
 * private `originals/` and `covers/` directories are never touched, and a cover that
 * another book also references is kept.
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
        deleteRemote: suspend (CloudCopy) -> Unit = { throw PurgeException("This build cannot remove cloud backups.") }
    ): Result {
        if (dao.libraryStateOf(book.id) != "TRASHED") {
            throw PurgeException("Move the book to Trash before deleting it permanently.")
        }
        val lease = BookAccess.purge(context, book.id)
            ?: throw PurgeException("This book is open or a position save is still running. Close it and try again.")
        try {
            for (copy in dao.cloudCopiesForBook(book.id)) {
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
            val sharedPaths = withContext(Dispatchers.IO) { dao.allFiles() }
            val originals = dao.filesForBook(book.id).mapNotNull { file ->
                ownedOriginal(filesDir, file.relativePath)
                    ?.takeIf { candidate -> sharedPaths.count { it.relativePath == file.relativePath } == 1 && candidate.isFile }
            }
            val cover = book.coverPath
                ?.takeIf { isSupportedOwnedCoverPath(it) }
                ?.let { existingOwnedCover(filesDir, it) }
                ?.takeIf { dao.otherBooksWithCover(book.coverPath!!, book.id) == 0 }

            val removed = withContext(NonCancellable) { dao.deleteBooksPermanently(listOf(book.id)) }
            if (removed != 1) throw PurgeException("The book could not be removed from the library. Refresh and try again.")

            val leftovers = withContext(NonCancellable + Dispatchers.IO) {
                runCatching { discardCloudPayload(cacheDir, book.id) }
                if (book.format == "AUDIO_BUNDLE") runCatching { AudioBundle.clearCachedTracks(context, book.id) }
                (originals + listOfNotNull(cover)).count { !it.delete() && it.exists() }
            }
            val owned = originals.size + (if (cover != null) 1 else 0)
            return Result(removedFiles = owned - leftovers, leftoverFiles = leftovers)
        } finally {
            lease.close()
        }
    }

    /** Resolve a stored relative path only when it is a direct child of the private originals directory. */
    private fun ownedOriginal(filesDir: File, relativePath: String): File? {
        if (relativePath.isBlank() || File(relativePath).isAbsolute || relativePath.contains("..")) return null
        val root = File(filesDir, "originals").canonicalFile
        val candidate = File(root, relativePath).canonicalFile
        return candidate.takeIf { it.parentFile == root }
    }
}
