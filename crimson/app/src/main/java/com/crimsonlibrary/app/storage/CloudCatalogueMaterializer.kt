package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.Book
import com.crimsonlibrary.app.BookFile
import com.crimsonlibrary.app.CloudCopy
import com.crimsonlibrary.app.LibraryDao
import java.util.UUID

/**
 * Rebuilds metadata-only shelf entries from already validated Drive manifests.
 *
 * This never downloads an original or cover. The placeholder relativePath intentionally
 * points to a file that does not exist yet; CloudCopy + the manifest checksum allow the
 * normal verified cloud-open path to resolve a temporary payload when the user asks.
 */
internal class CloudCatalogueMaterializer(private val dao: LibraryDao) {
    data class Result(
        val added: Int,
        val alreadyPresent: Int,
        val duplicatePayloads: Int
    )

    suspend fun materialize(entries: List<Pair<RemoteObject, CloudLibraryManifest>>): Result {
        var added = 0
        var alreadyPresent = 0
        var duplicatePayloads = 0

        for ((remote, manifest) in entries) {
            manifest.validateFor(remote)
            require(remote.providerId == GoogleDriveStorageProvider.PROVIDER_ID) {
                "Only Crimson Google Drive objects can populate this catalogue."
            }
            require(manifest.bookId.matches(Regex("^[A-Za-z0-9_-]{1,128}$"))) {
                "The cloud book ID is not a safe local catalogue identifier."
            }

            if (dao.getBook(manifest.bookId) != null) {
                alreadyPresent++
                continue
            }
            if (dao.fileByHash(manifest.originalSha256) != null) {
                // The bytes already exist under another local catalogue identity. Do not
                // violate the unique digest index or silently merge two book records.
                duplicatePayloads++
                continue
            }

            val format = manifest.format.uppercase()
            val extension = when (format) {
                "PDF" -> "pdf"
                "EPUB" -> "epub"
                "MOBI" -> "mobi"
                "COMIC_CBZ" -> "cbz"
                "COMIC_CBR" -> "cbr"
                "AUDIO_BUNDLE" -> "zip"
                "AUDIO" -> manifest.displayName.substringAfterLast('.', "").lowercase()
                    .takeIf { it.matches(Regex("^[a-z0-9]{1,8}$")) } ?: "audio"
                else -> error("Unsupported cloud catalogue format: $format")
            }
            val progress = manifest.readingProgress
            val book = Book(
                id = manifest.bookId,
                title = manifest.title,
                author = manifest.author,
                description = manifest.description,
                status = progress?.status?.takeIf { it in setOf("UNREAD", "READING", "READ") } ?: "UNREAD",
                position = progress?.position ?: 0,
                lastOpened = progress?.lastOpenedEpochMillis ?: 0L,
                positionRevision = progress?.revision ?: 0L,
                importedAt = manifest.libraryState?.importedAtEpochMillis ?: manifest.updatedAtEpochMillis.coerceAtLeast(0L),
                libraryState = manifest.libraryState?.state ?: "ACTIVE",
                archivedAt = manifest.libraryState?.archivedAtEpochMillis,
                trashedAt = manifest.libraryState?.trashedAtEpochMillis,
                progressPercent = progress?.progressPercent?.coerceIn(0, 100) ?: 0,
                epubScrollOffset = progress?.epubScrollOffset?.coerceAtLeast(0) ?: 0,
                epubLocator = progress?.epubLocator,
                series = manifest.series,
                seriesNumber = manifest.seriesNumber,
                isbn = manifest.isbn,
                asin = manifest.asin,
                publisher = manifest.publisher,
                publicationDate = manifest.publicationDate,
                language = manifest.language
            )
            val file = BookFile(
                id = UUID.nameUUIDFromBytes("crimson-cloud-file:${manifest.bookId}".toByteArray()).toString(),
                bookId = manifest.bookId,
                format = format,
                relativePath = ".cloud-only-${manifest.bookId}.$extension",
                bytes = manifest.originalSizeBytes,
                sha256 = manifest.originalSha256.lowercase()
            )
            val copy = CloudCopy(
                bookId = manifest.bookId,
                providerId = remote.providerId,
                objectId = remote.objectId,
                objectKey = remote.objectKey,
                displayName = remote.displayName,
                mimeType = remote.mimeType,
                sizeBytes = remote.sizeBytes,
                sha256 = manifest.originalSha256.lowercase(),
                verified = true,
                updatedAt = manifest.updatedAtEpochMillis.coerceAtLeast(0L)
            )

            dao.addRestoredBook(book, file, copy, manifest)
            added++
        }

        return Result(added, alreadyPresent, duplicatePayloads)
    }
}
