package com.crimsonlibrary.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Transaction
import kotlinx.coroutines.CancellationException
import com.crimsonlibrary.app.storage.StorageBudgetPolicy
import com.crimsonlibrary.app.storage.CloudFirstFormatSupport
import com.crimsonlibrary.app.storage.CloudLibraryManifest
import com.crimsonlibrary.app.storage.ManifestListeningProgress
import com.crimsonlibrary.app.storage.CloudStorageProvider
import com.crimsonlibrary.app.storage.GoogleDriveStorageProvider
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID

@Entity(tableName = "books", indices = [Index("libraryState"), Index("isbn"), Index("asin")])
data class Book(
    @PrimaryKey val id: String, val title: String, val author: String,
    val description: String = "", val coverPath: String? = null,
    val status: String = "UNREAD", val position: Int = 0, val lastOpened: Long = 0, @androidx.room.ColumnInfo(defaultValue = "0") val positionRevision: Long = 0,
    val importedAt: Long = System.currentTimeMillis(), @androidx.room.ColumnInfo(defaultValue = "0") val progressPercent: Int = 0, @androidx.room.ColumnInfo(defaultValue = "0") val epubScrollOffset: Int = 0, val epubLocator: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "''") val series: String = "", val seriesNumber: Int? = null,
    @androidx.room.ColumnInfo(defaultValue = "'ACTIVE'") val libraryState: String = "ACTIVE",
    val archivedAt: Long? = null, val trashedAt: Long? = null,
    val isbn: String? = null, val asin: String? = null, val publisher: String? = null,
    val publicationDate: String? = null, val language: String? = null
)

@Entity(tableName = "book_files", foreignKeys = [ForeignKey(entity = Book::class,
    parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index(value = ["sha256"], unique = true)])
data class BookFile(
    @PrimaryKey val id: String, val bookId: String, val format: String,
    val relativePath: String, val bytes: Long, val sha256: String
)

@Entity(tableName = "cloud_copies", foreignKeys = [ForeignKey(entity = Book::class,
    parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index(value = ["providerId", "objectId"], unique = true)])
data class CloudCopy(
    @PrimaryKey val bookId: String,
    val providerId: String,
    val objectId: String,
    val objectKey: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val verified: Boolean,
    val updatedAt: Long = System.currentTimeMillis()
)
@Entity(tableName = "bookmarks", foreignKeys = [ForeignKey(entity = Book::class,
    parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")])
data class Bookmark(@PrimaryKey val id: String, val bookId: String, val position: Int, val label: String, val createdAt: Long = System.currentTimeMillis(), val locator: String? = null)

@Entity(tableName = "epub_annotations", foreignKeys = [ForeignKey(entity = BookFile::class,
    parentColumns = ["id"], childColumns = ["fileAssetId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("fileAssetId"), Index("updatedAt")])
data class EpubAnnotation(
    @PrimaryKey val id: String,
    val fileAssetId: String,
    val locatorJson: String,
    val quote: String,
    val tintArgb: Int,
    val anchorVersion: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "collections", indices = [Index(value = ["name"], unique = true)])
data class LibraryCollection(@PrimaryKey val id: String, val name: String)

@Entity(tableName = "collection_books", primaryKeys = ["collectionId", "bookId"],
    foreignKeys = [ForeignKey(entity = LibraryCollection::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Book::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")])
data class CollectionBook(val collectionId: String, val bookId: String)

@Entity(tableName = "listening_positions", foreignKeys = [ForeignKey(entity = BookFile::class,
    parentColumns = ["id"], childColumns = ["fileId"], onDelete = ForeignKey.CASCADE)])
data class ListeningPosition(@PrimaryKey val fileId: String, val positionMs: Long, val durationMs: Long,
    val speed: Float, val lastPlayed: Long, val completed: Boolean, val revision: Long,
    @androidx.room.ColumnInfo(defaultValue = "0") val trackIndex: Int = 0)

/** Per-track history complements, but never replaces, the last-active audiobook checkpoint. */
@Entity(tableName = "audio_track_positions", primaryKeys = ["fileId", "trackIndex"],
    foreignKeys = [ForeignKey(entity = BookFile::class, parentColumns = ["id"], childColumns = ["fileId"], onDelete = ForeignKey.CASCADE)])
data class AudioTrackPosition(val fileId: String, val trackIndex: Int, val positionMs: Long, val durationMs: Long,
    val speed: Float, val lastPlayed: Long, val completed: Boolean, val revision: Long)

/** Explicit user-confirmed work identity; book records remain independent editions. */
@Entity(tableName = "work_edition_links", indices = [Index("workId")],
    foreignKeys = [ForeignKey(entity = Book::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)])
data class WorkEditionLink(@PrimaryKey val bookId: String, val workId: String)

/** A user's explicit Google Books decision, retained independently of the current recommendation feed. */
@Entity(tableName = "recommendation_decisions", indices = [Index("workKey"), Index("updatedAt")])
data class RecommendationDecision(
    @PrimaryKey val volumeId: String,
    val workKey: String,
    val title: String,
    val author: String,
    val decision: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val metadataJson: String? = null
) {
    init {
        require(volumeId.isNotBlank() && workKey.isNotBlank() && title.isNotBlank())
        require(decision in setOf("SAVED", "OWNED", "DISMISSED", "REMOVED"))
    }
}

data class ShelfItem(val id: String, val title: String, val author: String, val description: String,
    val coverPath: String?, val status: String, val position: Int, val lastOpened: Long, val positionRevision: Long,
    val importedAt: Long, val progressPercent: Int, val epubScrollOffset: Int, val epubLocator: String?, val series: String, val seriesNumber: Int?, val format: String, val relativePath: String, val bytes: Long, val sha256: String, val isbn: String? = null, val asin: String? = null, val publisher: String? = null, val publicationDate: String? = null, val language: String? = null)

@Dao
abstract class LibraryDao {
    @Query("SELECT books.*, book_files.format, book_files.relativePath, book_files.bytes, book_files.sha256 FROM books JOIN book_files ON books.id = book_files.bookId WHERE books.libraryState = 'ACTIVE' ORDER BY books.importedAt DESC")
    abstract fun shelf(): Flow<List<ShelfItem>>
    @Query("SELECT books.*, book_files.format, book_files.relativePath, book_files.bytes, book_files.sha256 FROM books JOIN book_files ON books.id = book_files.bookId WHERE books.libraryState = 'ARCHIVED' ORDER BY books.archivedAt DESC, books.importedAt DESC")
    abstract fun archivedShelf(): Flow<List<ShelfItem>>
    @Query("SELECT books.*, book_files.format, book_files.relativePath, book_files.bytes, book_files.sha256 FROM books JOIN book_files ON books.id = book_files.bookId WHERE books.libraryState = 'TRASHED' ORDER BY books.trashedAt DESC, books.importedAt DESC")
    abstract fun trashShelf(): Flow<List<ShelfItem>>
    @Query("UPDATE books SET libraryState = 'ARCHIVED', archivedAt = :now WHERE id = :id AND libraryState = 'ACTIVE'")
    abstract suspend fun archiveBook(id: String, now: Long = System.currentTimeMillis()): Int
    @Query("UPDATE books SET libraryState = 'ACTIVE', archivedAt = NULL WHERE id = :id AND libraryState = 'ARCHIVED'")
    abstract suspend fun restoreArchivedBook(id: String): Int
    @Query("UPDATE books SET libraryState = 'TRASHED', trashedAt = :now WHERE id = :id AND libraryState IN ('ACTIVE', 'ARCHIVED')")
    abstract suspend fun moveBookToTrash(id: String, now: Long = System.currentTimeMillis()): Int
    @Query("UPDATE books SET libraryState = CASE WHEN archivedAt IS NULL THEN 'ACTIVE' ELSE 'ARCHIVED' END, trashedAt = NULL WHERE id = :id AND libraryState = 'TRASHED'")
    abstract suspend fun restoreTrashedBook(id: String): Int
    @Query("UPDATE books SET libraryState = 'ARCHIVED', archivedAt = :now WHERE id IN (:ids) AND libraryState = 'ACTIVE'")
    abstract suspend fun archiveBooks(ids: List<String>, now: Long = System.currentTimeMillis()): Int
    @Query("UPDATE books SET libraryState = 'ACTIVE', archivedAt = NULL WHERE id IN (:ids) AND libraryState = 'ARCHIVED'")
    abstract suspend fun restoreArchivedBooks(ids: List<String>): Int
    @Query("UPDATE books SET libraryState = 'TRASHED', trashedAt = :now WHERE id IN (:ids) AND libraryState IN ('ACTIVE', 'ARCHIVED')")
    abstract suspend fun moveBooksToTrash(ids: List<String>, now: Long = System.currentTimeMillis()): Int
    @Query("UPDATE books SET libraryState = CASE WHEN archivedAt IS NULL THEN 'ACTIVE' ELSE 'ARCHIVED' END, trashedAt = NULL WHERE id IN (:ids) AND libraryState = 'TRASHED'")
    abstract suspend fun restoreTrashedBooks(ids: List<String>): Int
    @androidx.room.Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertCloudTransfer(transfer: com.crimsonlibrary.app.storage.CloudTransferRecord)
    @Query("SELECT * FROM cloud_transfers WHERE id = :id LIMIT 1")
    abstract suspend fun cloudTransfer(id: String): com.crimsonlibrary.app.storage.CloudTransferRecord?
    @Query("SELECT * FROM cloud_transfers WHERE status IN ('QUEUED','RUNNING','WAITING_FOR_NETWORK','WAITING_FOR_AUTH','PAUSED','RETRYABLE_FAILURE','NEEDS_SOURCE') ORDER BY createdAt")
    abstract fun activeCloudTransfers(): Flow<List<com.crimsonlibrary.app.storage.CloudTransferRecord>>
    @Query("SELECT * FROM cloud_transfers ORDER BY updatedAt DESC")
    abstract fun cloudTransfers(): Flow<List<com.crimsonlibrary.app.storage.CloudTransferRecord>>
    @Query("UPDATE cloud_transfers SET status = :nextStatus, phase = :nextPhase, lastErrorCode = :errorCode, lastError = :error, updatedAt = :updatedAt WHERE id = :id AND status IN (:expectedStatuses)")
    abstract suspend fun transitionCloudTransfer(id: String, expectedStatuses: List<String>, nextStatus: String, nextPhase: String, errorCode: String?, error: String?, updatedAt: Long = System.currentTimeMillis()): Int
    @Query("UPDATE cloud_transfers SET bytesTransferred = :bytes, totalBytes = :total, phase = :phase, updatedAt = :updatedAt WHERE id = :id AND status = 'RUNNING'")
    abstract suspend fun updateCloudTransferProgress(id: String, bytes: Long, total: Long?, phase: String, updatedAt: Long = System.currentTimeMillis()): Int
    @Query("UPDATE cloud_transfers SET attemptCount = attemptCount + 1, updatedAt = :updatedAt WHERE id = :id AND status IN ('QUEUED','RUNNING','WAITING_FOR_NETWORK','RETRYABLE_FAILURE')")
    abstract suspend fun incrementCloudTransferAttempt(id: String, updatedAt: Long = System.currentTimeMillis()): Int
    @Query("DELETE FROM cloud_transfers WHERE id = :id AND status IN ('SUCCEEDED','CANCELLED')")
    abstract suspend fun deleteTerminalCloudTransfer(id: String): Int

    @Query("SELECT * FROM cloud_copies WHERE bookId = :bookId LIMIT 1") abstract suspend fun cloudCopy(bookId: String): CloudCopy?
    @Query("SELECT * FROM cloud_copies WHERE bookId = :bookId") abstract suspend fun cloudCopiesForBook(bookId: String): List<CloudCopy>
    @Query("SELECT libraryState FROM books WHERE id = :id LIMIT 1") abstract suspend fun libraryStateOf(id: String): String?
    @Query("SELECT COUNT(*) FROM books WHERE coverPath = :path AND id != :bookId") abstract suspend fun otherBooksWithCover(path: String, bookId: String): Int
    @Query("DELETE FROM books WHERE id IN (:ids)") abstract suspend fun deleteBooksPermanently(ids: List<String>): Int
    @Query("SELECT * FROM cloud_copies ORDER BY updatedAt DESC") abstract fun cloudCopies(): Flow<List<CloudCopy>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun saveCloudCopy(copy: CloudCopy)
    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    abstract suspend fun getBook(id: String): Book?
    @Query("SELECT COUNT(*) FROM books WHERE id = :id")
    abstract suspend fun countBook(id: String): Int
    @Query("SELECT COUNT(*) FROM book_files WHERE sha256 = :hash")
    abstract suspend fun countHash(hash: String): Int
    @Query("SELECT * FROM book_files WHERE id = :id LIMIT 1") abstract suspend fun fileById(id: String): BookFile?
    @Query("SELECT * FROM book_files WHERE bookId = :bookId AND format IN ('AUDIO', 'AUDIO_BUNDLE') LIMIT 1") abstract suspend fun audioForBook(bookId: String): BookFile?
    @Query("SELECT * FROM listening_positions WHERE fileId = :fileId LIMIT 1") abstract suspend fun listeningPosition(fileId: String): ListeningPosition?
    @Query("SELECT * FROM listening_positions WHERE fileId IN (SELECT id FROM book_files WHERE bookId = :bookId) ORDER BY lastPlayed DESC")
    abstract suspend fun manifestListeningPositions(bookId: String): List<ListeningPosition>
    @Query("SELECT * FROM book_files WHERE bookId = :bookId") abstract suspend fun filesForBook(bookId: String): List<BookFile>
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertListeningPosition(position: ListeningPosition): Long
    @Query("UPDATE listening_positions SET positionMs = :positionMs, durationMs = :durationMs, speed = :speed, lastPlayed = :lastPlayed, completed = :completed, revision = :revision, trackIndex = :trackIndex WHERE fileId = :fileId AND revision < :revision")
    abstract suspend fun updateListeningPosition(fileId: String, positionMs: Long, durationMs: Long, speed: Float, lastPlayed: Long, completed: Boolean, revision: Long, trackIndex: Int): Int
    @Query("SELECT * FROM audio_track_positions WHERE fileId = :fileId ORDER BY trackIndex")
    abstract suspend fun audioTrackPositions(fileId: String): List<AudioTrackPosition>
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertAudioTrackPosition(position: AudioTrackPosition): Long
    @Query("UPDATE audio_track_positions SET positionMs = :positionMs, durationMs = :durationMs, speed = :speed, lastPlayed = :lastPlayed, completed = :completed, revision = :revision WHERE fileId = :fileId AND trackIndex = :trackIndex AND revision < :revision")
    abstract suspend fun updateAudioTrackPosition(fileId: String, trackIndex: Int, positionMs: Long, durationMs: Long, speed: Float, lastPlayed: Long, completed: Boolean, revision: Long): Int
    @Transaction open suspend fun saveListeningPosition(position: ListeningPosition, trackCompleted: Boolean = position.completed): Boolean {
        // Both views are written atomically. Independent per-track revision checks preserve
        // an older track's last position even if another track is now active.
        val file = fileById(position.fileId) ?: return false
        if (file.format !in listOf("AUDIO", "AUDIO_BUNDLE") || position.trackIndex < 0) return false
        val track = AudioTrackPosition(position.fileId, position.trackIndex, position.positionMs, position.durationMs,
            position.speed, position.lastPlayed, trackCompleted, position.revision)
        if (insertAudioTrackPosition(track) == -1L) updateAudioTrackPosition(track.fileId, track.trackIndex,
            track.positionMs, track.durationMs, track.speed, track.lastPlayed, track.completed, track.revision)
        if (insertListeningPosition(position) != -1L) return true
        return updateListeningPosition(position.fileId, position.positionMs, position.durationMs, position.speed, position.lastPlayed, position.completed, position.revision, position.trackIndex) == 1
    }
    @Query("SELECT * FROM book_files")
    abstract suspend fun allFiles(): List<BookFile>
    @Query("SELECT * FROM book_files WHERE sha256 = :hash LIMIT 1")
    abstract suspend fun fileByHash(hash: String): BookFile?
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertBook(book: Book)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertFile(file: BookFile)
    @Transaction open suspend fun add(book: Book, file: BookFile) { insertBook(book); insertFile(file) }
    @Transaction open suspend fun addCloudImportedBook(book: Book, file: BookFile, copy: CloudCopy) {
        insertBook(book)
        insertFile(file)
        saveCloudCopy(copy)
    }
    @Transaction open suspend fun addRestoredBook(
        book: Book, file: BookFile, copy: CloudCopy, manifest: CloudLibraryManifest? = null
    ) {
        insertBook(book)
        insertFile(file)
        saveCloudCopy(copy)
        if (manifest != null) {
            // A restored edition is new: preserve the saved user-confirmed identity, without
            // changing any existing book, progress, annotations, or an existing local decision.
            manifest.workId?.let { insertWorkEditionLink(WorkEditionLink(book.id, it)) }
            manifest.collections.forEach { item ->
                val collection = collectionByName(item.name) ?: LibraryCollection(
                    if (collectionById(item.id) == null) item.id else UUID.randomUUID().toString(), item.name
                ).also { insertManifestCollection(it) }
                addToCollection(CollectionBook(collection.id, book.id))
            }
            manifest.bookmarks.forEach { item ->
                // IDs are globally unique in Room, but a different device may already have
                // an unrelated bookmark with the same ID. Preserve both, never overwrite.
                val id = if (bookmarkById(item.id) == null) item.id else UUID.randomUUID().toString()
                insertManifestBookmark(Bookmark(id, book.id, item.position, item.label, item.createdAtEpochMillis, item.locator))
            }
            if (file.format.equals("EPUB", ignoreCase = true)) {
                manifest.annotations.forEach { item ->
                    insertManifestEpubAnnotation(
                        EpubAnnotation(
                            id = if (epubAnnotationById(item.id) == null) item.id else UUID.randomUUID().toString(),
                            fileAssetId = file.id,
                            locatorJson = item.locatorJson,
                            quote = item.quote,
                            tintArgb = item.tintArgb,
                            anchorVersion = item.anchorVersion,
                            createdAt = item.createdAtEpochMillis,
                            updatedAt = item.updatedAtEpochMillis
                        )
                    )
                }
            }
            if (file.format in listOf("AUDIO", "AUDIO_BUNDLE")) {
                manifest.listeningProgress.firstOrNull()?.let { state ->
                    // Both snapshots come from the same device; avoid restoring an older
                    // active offset if the same track was saved again during backup.
                    val savedBundle = if (file.format == "AUDIO_BUNDLE") manifest.bundleMapping() else null
                    val newerTrack = savedBundle?.progress
                        ?.firstOrNull { it.trackIndex == state.trackIndex && it.revision > state.revision }
                    val current = if (newerTrack == null) state else state.copy(
                        positionMs = newerTrack.positionMs, durationMs = newerTrack.durationMs,
                        speed = newerTrack.speed.toFloat(), lastPlayedEpochMillis = newerTrack.lastPlayedEpochMillis,
                        completed = newerTrack.completed && newerTrack.trackIndex == savedBundle?.tracks?.lastIndex,
                        revision = newerTrack.revision
                    )
                    insertListeningPosition(ListeningPosition(
                        fileId = file.id, positionMs = current.positionMs, durationMs = current.durationMs,
                        speed = current.speed, lastPlayed = current.lastPlayedEpochMillis,
                        completed = current.completed, revision = current.revision, trackIndex = current.trackIndex
                    ))
                    val trackCompleted = savedBundle?.progress?.firstOrNull {
                        it.trackIndex == current.trackIndex && it.revision == current.revision
                    }?.completed ?: current.completed
                    insertAudioTrackPosition(AudioTrackPosition(file.id, current.trackIndex, current.positionMs, current.durationMs,
                        current.speed, current.lastPlayedEpochMillis, trackCompleted, current.revision))
                }
                if (file.format == "AUDIO_BUNDLE") {
                    manifest.bundleMapping()?.progress.orEmpty().forEach { state ->
                        val track = AudioTrackPosition(file.id, state.trackIndex, state.positionMs, state.durationMs,
                            state.speed.toFloat(), state.lastPlayedEpochMillis, state.completed, state.revision)
                        if (insertAudioTrackPosition(track) == -1L) updateAudioTrackPosition(track.fileId, track.trackIndex,
                            track.positionMs, track.durationMs, track.speed, track.lastPlayed, track.completed, track.revision)
                    }
                }
            }
        }
    }
    /** Recheck the complete uploaded state under Room's write transaction before unlinking. */
    @Transaction open suspend fun markVerifiedOriginalCloudOnlyIfUnchanged(
        expectedBook: Book, expectedFile: BookFile, expectedCopy: CloudCopy,
        manifest: CloudLibraryManifest, filesDir: File
    ): Boolean {
        val id = expectedBook.id
        if (getBook(id) != expectedBook || fileById(expectedFile.id) != expectedFile || cloudCopy(id) != expectedCopy) return false
        if (workEditionLink(id)?.workId != manifest.workId) return false
        if (expectedFile.bookId != id) return false
        if (!expectedCopy.verified || expectedCopy.bookId != id || expectedCopy.objectKey != id ||
            expectedCopy.sizeBytes != expectedFile.bytes || !expectedCopy.sha256.equals(expectedFile.sha256, true) ||
            manifest.bookId != id || manifest.originalObjectKey != id || manifest.originalSizeBytes != expectedFile.bytes ||
            !manifest.originalSha256.equals(expectedFile.sha256, true) || manifest.format != expectedFile.format) return false
        if (expectedFile.format in listOf("AUDIO", "AUDIO_BUNDLE")) {
            val audioFile = audioForBook(id) ?: return false
            if (audioFile != expectedFile) return false
            val currentListening = manifestListeningPositions(id).map {
                ManifestListeningProgress(it.fileId, it.positionMs, it.durationMs, it.speed,
                    it.lastPlayed, it.completed, it.revision, it.trackIndex)
            }.toSet()
            if (currentListening != manifest.listeningProgress.toSet()) return false
            val currentTracks = audioTrackPositions(audioFile.id).map {
                com.crimsonlibrary.app.audiocloud.AudioCloudProgress(it.trackIndex, it.positionMs,
                    it.durationMs, it.speed.toDouble(), it.completed, it.revision, it.lastPlayed)
            }.sortedBy { it.trackIndex }
            if (expectedFile.format == "AUDIO") {
                if (manifest.audioBundleSnapshot != null) return false
                val savedTracks = manifest.listeningProgress.map {
                    com.crimsonlibrary.app.audiocloud.AudioCloudProgress(it.trackIndex, it.positionMs,
                        it.durationMs, it.speed.toDouble(), it.completed, it.revision, it.lastPlayedEpochMillis)
                }.sortedBy { it.trackIndex }
                if (currentTracks != savedTracks || currentTracks.any { it.trackIndex != 0 }) return false
            } else {
                val bundle = runCatching { manifest.bundleMapping() }.getOrNull() ?: return false
                if (bundle.progress.sortedBy { it.trackIndex } != currentTracks) return false
            }
        } else if (manifest.listeningProgress.isNotEmpty() || manifest.audioBundleSnapshot != null) return false
        if (manifest.title != expectedBook.title || manifest.author != expectedBook.author || manifest.description != expectedBook.description ||
            manifest.isbn != expectedBook.isbn || manifest.asin != expectedBook.asin || manifest.publisher != expectedBook.publisher ||
            manifest.publicationDate != expectedBook.publicationDate || manifest.language != expectedBook.language ||
            manifest.series != expectedBook.series || manifest.seriesNumber != expectedBook.seriesNumber) return false
        val state = manifest.libraryState ?: return false
        val progress = manifest.readingProgress ?: return false
        if (state.state != expectedBook.libraryState || state.importedAtEpochMillis != expectedBook.importedAt ||
            state.archivedAtEpochMillis != expectedBook.archivedAt || state.trashedAtEpochMillis != expectedBook.trashedAt ||
            progress.position != expectedBook.position || progress.progressPercent != expectedBook.progressPercent ||
            progress.epubScrollOffset != expectedBook.epubScrollOffset || progress.epubLocator != expectedBook.epubLocator ||
            progress.status != expectedBook.status || progress.lastOpenedEpochMillis != expectedBook.lastOpened ||
            progress.revision != expectedBook.positionRevision) return false
        if (manifestBookmarks(id).map { com.crimsonlibrary.app.storage.ManifestBookmark(it.id, it.position, it.label, it.createdAt, it.locator) }.toSet() != manifest.bookmarks.toSet()) return false
        if (manifestCollections(id).map { com.crimsonlibrary.app.storage.ManifestCollection(it.id, it.name) }.toSet() != manifest.collections.toSet()) return false
        val annotations = if (expectedFile.format.equals("EPUB", ignoreCase = true)) manifestEpubAnnotations(id).map {
            com.crimsonlibrary.app.storage.ManifestAnnotation(it.id, it.locatorJson, it.quote, it.tintArgb, it.anchorVersion, it.createdAt, it.updatedAt)
        }.toSet() else emptySet()
        if (annotations != manifest.annotations.toSet()) return false
        val root = File(filesDir, "originals").canonicalFile
        val original = File(root, expectedFile.relativePath).canonicalFile
        if (original.parentFile != root || !original.isFile) return false
        if (!ImportJournal.matches(original, PendingImport(id, "", expectedFile.format, expectedFile.bytes, expectedFile.sha256))) return false
        // Commit the catalogue transition before deleting user bytes. Filesystem deletion
        // cannot participate in Room's transaction: deleting here could strand a committed
        // local-path record if the SQL update or transaction commit failed afterward.
        return updateFileRelativePath(expectedFile.id, ".cloud-only-$id") == 1
    }
    @Query("UPDATE books SET title = :title, author = :author, description = :description WHERE id = :id")
    abstract suspend fun updateMetadata(id: String, title: String, author: String, description: String): Int
    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :id")
    abstract suspend fun updateCoverPath(id: String, coverPath: String?): Int
    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :id AND coverPath IS NULL")
    abstract suspend fun setCoverIfMissing(id: String, coverPath: String): Int
    @Query("UPDATE books SET coverPath = :newPath WHERE id = :id AND coverPath = :expectedPath")
    abstract suspend fun replaceCoverIfUnchanged(id: String, expectedPath: String, newPath: String): Int
    @Query("UPDATE book_files SET relativePath = :relativePath WHERE id = :fileId")
    abstract suspend fun updateFileRelativePath(fileId: String, relativePath: String): Int
    @Query("UPDATE books SET title = :title, author = :author, description = :description, series = :series, seriesNumber = :number, isbn = :isbn, asin = :asin, publisher = :publisher, publicationDate = :publicationDate, language = :language WHERE id = :id")
    abstract suspend fun updateCatalogueMetadata(id: String, title: String, author: String, description: String, series: String, number: Int?, isbn: String?, asin: String?, publisher: String?, publicationDate: String?, language: String?): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun saveRecommendationDecision(decision: RecommendationDecision)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun saveRecommendationDecisions(decisions: List<RecommendationDecision>)
    @Query("SELECT * FROM recommendation_decisions ORDER BY updatedAt DESC")
    abstract fun recommendationDecisions(): Flow<List<RecommendationDecision>>
    @Query("SELECT * FROM recommendation_decisions ORDER BY updatedAt DESC")
    abstract suspend fun allRecommendationDecisions(): List<RecommendationDecision>
    @Query("SELECT * FROM recommendation_decisions WHERE volumeId = :volumeId LIMIT 1")
    abstract suspend fun recommendationDecision(volumeId: String): RecommendationDecision?
    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE")
    abstract suspend fun allCollections(): List<LibraryCollection>
    @Query("SELECT * FROM collection_books")
    abstract suspend fun allCollectionBooks(): List<CollectionBook>
    @Query("SELECT * FROM work_edition_links")
    abstract suspend fun allWorkEditionLinks(): List<WorkEditionLink>

    /** Read all device-wide user state from one consistent Room snapshot. */
    @Transaction open suspend fun snapshotCloudLibraryState(): com.crimsonlibrary.app.storage.CloudLibraryState =
        com.crimsonlibrary.app.storage.CloudLibraryState(
            collections = allCollections(),
            memberships = allCollectionBooks(),
            recommendationDecisions = allRecommendationDecisions(),
            editionLinks = allWorkEditionLinks(),
            updatedAtEpochMillis = System.currentTimeMillis()
        )

    /** Merge is atomic and idempotent; newer local decisions and explicit edition links win. */
    @Transaction open suspend fun mergeCloudLibraryStateTransaction(state: com.crimsonlibrary.app.storage.CloudLibraryState) {
        val collectionIds = mutableMapOf<String, String>()
        state.collections.forEach { remote ->
            val local = collectionByName(remote.name)
            val target = local ?: LibraryCollection(
                if (collectionById(remote.id) == null) remote.id else UUID.randomUUID().toString(),
                remote.name
            ).also { insertManifestCollection(it) }
            collectionIds[remote.id] = target.id
        }
        state.memberships.forEach { remote ->
            val collectionId = collectionIds[remote.collectionId] ?: return@forEach
            if (getBook(remote.bookId) != null) addToCollection(CollectionBook(collectionId, remote.bookId))
        }
        state.recommendationDecisions.forEach { remote ->
            val local = recommendationDecision(remote.volumeId)
            if (local == null || remote.updatedAt > local.updatedAt) saveRecommendationDecision(remote)
        }
        state.editionLinks.forEach { remote ->
            if (getBook(remote.bookId) != null && workEditionLink(remote.bookId) == null) {
                insertWorkEditionLink(remote)
            }
        }
    }
    @Query("SELECT * FROM recommendation_decisions WHERE decision = :decision ORDER BY updatedAt DESC")
    abstract suspend fun recommendationDecisions(decision: String): List<RecommendationDecision>
    @Query("DELETE FROM recommendation_decisions WHERE volumeId = :volumeId")
    abstract suspend fun removeRecommendationDecision(volumeId: String): Int
    @Query("SELECT title FROM books") abstract fun allBookTitles(): Flow<List<String>>
    @Query("SELECT * FROM work_edition_links") abstract fun workEditionLinks(): Flow<List<WorkEditionLink>>
    @Query("SELECT * FROM work_edition_links WHERE bookId = :bookId LIMIT 1") abstract suspend fun workEditionLink(bookId: String): WorkEditionLink?
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertWorkEditionLink(link: WorkEditionLink)
    @Query("DELETE FROM work_edition_links WHERE bookId = :bookId") abstract suspend fun removeWorkEditionLink(bookId: String): Int
    /** Apply one explicit cloud proposal only if the compared local state is still current. */
    @Transaction open suspend fun applyCloudEditionChoice(bookId: String, sha256: String, bytes: Long, format: String,
        expectedLocalWorkId: String?, desiredWorkId: String?): Boolean {
        if (desiredWorkId != null && !desiredWorkId.matches(Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$"))) return false
        if (getBook(bookId) == null || workEditionLink(bookId)?.workId != expectedLocalWorkId) return false
        if (filesForBook(bookId).count { it.bytes == bytes && it.format.equals(format, true) && it.sha256.equals(sha256, true) } != 1) return false
        if (expectedLocalWorkId == desiredWorkId) return true
        if (expectedLocalWorkId != null && removeWorkEditionLink(bookId) != 1) return false
        if (desiredWorkId != null) insertWorkEditionLink(WorkEditionLink(bookId, desiredWorkId))
        return true
    }
    @Transaction open suspend fun linkEditions(firstId: String, secondId: String): Boolean {
        if (firstId == secondId || getBook(firstId) == null || getBook(secondId) == null) return false
        val first = workEditionLink(firstId)
        val second = workEditionLink(secondId)
        // Conflicting existing works must not be silently merged.
        if (first != null && second != null) return first.workId == second.workId
        val workId = first?.workId ?: second?.workId ?: UUID.randomUUID().toString()
        if (first == null) insertWorkEditionLink(WorkEditionLink(firstId, workId))
        if (second == null) insertWorkEditionLink(WorkEditionLink(secondId, workId))
        return true
    }
    @Transaction open suspend fun unlinkEditions(firstId: String, secondId: String): Boolean {
        if (firstId == secondId) return false
        val first = workEditionLink(firstId) ?: return false
        val second = workEditionLink(secondId) ?: return false
        if (first.workId != second.workId) return false
        return removeWorkEditionLink(secondId) == 1
    }
    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE") abstract fun collections(): Flow<List<LibraryCollection>>
    @Query("SELECT * FROM collection_books") abstract fun collectionMemberships(): Flow<List<CollectionBook>>
    @Query("SELECT COUNT(*) FROM collections WHERE name = :name COLLATE NOCASE") abstract suspend fun collectionNameCount(name: String): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertCollection(collection: LibraryCollection)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertManifestCollection(collection: LibraryCollection)
    @Query("SELECT * FROM collections WHERE name = :name COLLATE NOCASE LIMIT 1")
    abstract suspend fun collectionByName(name: String): LibraryCollection?
    @Query("SELECT * FROM collections WHERE id = :id LIMIT 1")
    abstract suspend fun collectionById(id: String): LibraryCollection?
    @Transaction open suspend fun createCollection(name: String): Boolean {
        val clean = CatalogueRules.collectionName(name) ?: return false
        if (collectionNameCount(clean) != 0) return false
        insertCollection(LibraryCollection(UUID.randomUUID().toString(), clean))
        return true
    }
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addToCollection(member: CollectionBook): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addToCollections(members: List<CollectionBook>): List<Long>
    @Query("DELETE FROM collection_books WHERE collectionId = :collectionId AND bookId = :bookId") abstract suspend fun removeFromCollection(collectionId: String, bookId: String): Int
    @Query("DELETE FROM collection_books WHERE collectionId = :collectionId AND bookId IN (:bookIds)") abstract suspend fun removeBooksFromCollection(collectionId: String, bookIds: List<String>): Int
    @Transaction open suspend fun setBooksInCollection(collectionId: String, bookIds: List<String>, included: Boolean) {
        val uniqueIds = bookIds.distinct()
        if (uniqueIds.isEmpty()) return
        if (included) addToCollections(uniqueIds.map { CollectionBook(collectionId, it) })
        else removeBooksFromCollection(collectionId, uniqueIds)
    }
    @Query("UPDATE collections SET name = :name WHERE id = :id")
    protected abstract suspend fun updateCollectionName(id: String, name: String): Int

    /** Renames a collection in place. Books, memberships and files are untouched. */
    @Transaction open suspend fun renameCollection(id: String, name: String): Boolean {
        val clean = CatalogueRules.collectionName(name) ?: return false
        val existing = collectionById(id) ?: return false
        if (existing.name == clean) return true
        if (collectionNameCount(clean) != 0) return false
        return updateCollectionName(id, clean) > 0
    }

    @Query("DELETE FROM collections WHERE id = :id") abstract suspend fun deleteCollection(id: String): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun addBookmark(bookmark: Bookmark)
    @Query("SELECT * FROM bookmarks WHERE id = :id LIMIT 1") abstract suspend fun bookmarkById(id: String): Bookmark?
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertManifestBookmark(bookmark: Bookmark)
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC") abstract fun bookmarks(bookId: String): Flow<List<Bookmark>>
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC") abstract suspend fun manifestBookmarks(bookId: String): List<Bookmark>
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun replaceEpubAnnotation(annotation: EpubAnnotation)
    @Query("SELECT * FROM epub_annotations WHERE id = :id LIMIT 1") abstract suspend fun epubAnnotationById(id: String): EpubAnnotation?
    @Transaction open suspend fun upsertEpubAnnotation(annotation: EpubAnnotation) {
        val existing = epubAnnotationById(annotation.id)
        require(existing == null || existing.fileAssetId == annotation.fileAssetId) {
            "Annotation ID belongs to another file."
        }
        replaceEpubAnnotation(if (existing == null) annotation else annotation.copy(createdAt = existing.createdAt))
    }
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertManifestEpubAnnotation(annotation: EpubAnnotation)
    @Query("SELECT * FROM epub_annotations WHERE fileAssetId = :fileAssetId ORDER BY createdAt ASC") abstract suspend fun epubAnnotations(fileAssetId: String): List<EpubAnnotation>
    @Query("SELECT epub_annotations.* FROM epub_annotations INNER JOIN book_files ON book_files.id = epub_annotations.fileAssetId WHERE book_files.bookId = :bookId ORDER BY epub_annotations.createdAt ASC")
    abstract suspend fun manifestEpubAnnotations(bookId: String): List<EpubAnnotation>
    @Query("DELETE FROM epub_annotations WHERE id = :id AND fileAssetId = :fileAssetId") abstract suspend fun deleteEpubAnnotation(id: String, fileAssetId: String): Int
    @Query("SELECT collections.id, collections.name FROM collections JOIN collection_books ON collections.id = collection_books.collectionId WHERE collection_books.bookId = :bookId ORDER BY collections.name COLLATE NOCASE")
    abstract suspend fun manifestCollections(bookId: String): List<LibraryCollection>
    @Query("DELETE FROM bookmarks WHERE id = :id AND bookId = :bookId") abstract suspend fun removeBookmark(id: String, bookId: String): Int
    @Query("UPDATE books SET position = :position, progressPercent = :percent, epubScrollOffset = :scrollOffset, lastOpened = :opened, positionRevision = :revision, status = 'READING' WHERE id = :id AND positionRevision < :revision")
    abstract suspend fun saveEpubPosition(id: String, position: Int, percent: Int, scrollOffset: Int, opened: Long, revision: Long): Int
    @Query("UPDATE books SET epubLocator = :locator, progressPercent = :percent, lastOpened = :opened, positionRevision = :revision, status = 'READING' WHERE id = :id AND positionRevision < :revision")
    abstract suspend fun saveEpubLocator(id: String, locator: String, percent: Int, opened: Long, revision: Long): Int
    @Query("UPDATE books SET position = :position, progressPercent = :percent, lastOpened = :opened, positionRevision = :revision, status = 'READING' WHERE id = :id AND positionRevision < :revision")
    abstract suspend fun savePdfPosition(id: String, position: Int, percent: Int, opened: Long, revision: Long): Int
    @Query("UPDATE books SET position = :position, lastOpened = :opened, positionRevision = :revision, status = 'READING' WHERE id = :id AND positionRevision < :revision")
    abstract suspend fun savePosition(id: String, position: Int, opened: Long, revision: Long): Int
}

@Database(entities = [Book::class, BookFile::class, Bookmark::class, EpubAnnotation::class, LibraryCollection::class, CollectionBook::class, ListeningPosition::class, AudioTrackPosition::class, WorkEditionLink::class, CloudCopy::class, RecommendationDecision::class, com.crimsonlibrary.app.storage.CloudTransferRecord::class], version = 17, exportSchema = false)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    companion object {
        @Volatile private var INSTANCE: LibraryDatabase? = null
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN progressPercent INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS bookmarks (id TEXT NOT NULL, bookId TEXT NOT NULL, position INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_bookId ON bookmarks(bookId)")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN epubScrollOffset INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN epubLocator TEXT")
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN locator TEXT")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN series TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE books ADD COLUMN seriesNumber INTEGER")
                db.execSQL("CREATE TABLE IF NOT EXISTS collections (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_collections_name ON collections(name)")
                db.execSQL("CREATE TABLE IF NOT EXISTS collection_books (collectionId TEXT NOT NULL, bookId TEXT NOT NULL, PRIMARY KEY(collectionId, bookId), FOREIGN KEY(collectionId) REFERENCES collections(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_collection_books_bookId ON collection_books(bookId)")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS listening_positions (fileId TEXT NOT NULL PRIMARY KEY, positionMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, speed REAL NOT NULL, lastPlayed INTEGER NOT NULL, completed INTEGER NOT NULL, revision INTEGER NOT NULL, FOREIGN KEY(fileId) REFERENCES book_files(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN libraryState TEXT NOT NULL DEFAULT 'ACTIVE'")
                db.execSQL("ALTER TABLE books ADD COLUMN archivedAt INTEGER")
                db.execSQL("ALTER TABLE books ADD COLUMN trashedAt INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_books_libraryState ON books(libraryState)")
            }
        }
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Two unreleased branches independently used v8: #7 added trackIndex;
                // #9 added lifecycle columns. Bring #7's v8 forward without data loss.
                val columns = db.query("PRAGMA table_info(books)").use { cursor ->
                    val names = mutableSetOf<String>()
                    val column = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) names.add(cursor.getString(column))
                    names
                }
                if ("libraryState" !in columns) db.execSQL("ALTER TABLE books ADD COLUMN libraryState TEXT NOT NULL DEFAULT 'ACTIVE'")
                if ("archivedAt" !in columns) db.execSQL("ALTER TABLE books ADD COLUMN archivedAt INTEGER")
                if ("trashedAt" !in columns) db.execSQL("ALTER TABLE books ADD COLUMN trashedAt INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_books_libraryState ON books(libraryState)")
                db.execSQL("CREATE TABLE IF NOT EXISTS cloud_copies (bookId TEXT NOT NULL PRIMARY KEY, providerId TEXT NOT NULL, objectId TEXT NOT NULL, objectKey TEXT NOT NULL, displayName TEXT NOT NULL, mimeType TEXT NOT NULL, sizeBytes INTEGER NOT NULL, sha256 TEXT NOT NULL, verified INTEGER NOT NULL, updatedAt INTEGER NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cloud_copies_bookId ON cloud_copies(bookId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_cloud_copies_providerId_objectId ON cloud_copies(providerId, objectId)")
            }
        }
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN isbn TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN asin TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN publisher TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN publicationDate TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN language TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_books_isbn ON books(isbn)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_books_asin ON books(asin)")
            }
        }
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS recommendation_decisions (volumeId TEXT NOT NULL PRIMARY KEY, workKey TEXT NOT NULL, title TEXT NOT NULL, author TEXT NOT NULL, decision TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recommendation_decisions_workKey ON recommendation_decisions(workKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recommendation_decisions_updatedAt ON recommendation_decisions(updatedAt)")
            }
        }
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE recommendation_decisions ADD COLUMN metadataJson TEXT")
            }
        }
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS cloud_transfers (id TEXT NOT NULL PRIMARY KEY, direction TEXT NOT NULL, status TEXT NOT NULL, phase TEXT NOT NULL, bookId TEXT, providerId TEXT NOT NULL, sourceUri TEXT, sourceDisplayName TEXT NOT NULL, mimeType TEXT NOT NULL, format TEXT, stageRelativePath TEXT, expectedBytes INTEGER, expectedSha256 TEXT, objectKey TEXT, remoteObjectId TEXT, coverObjectId TEXT, manifestObjectId TEXT, bytesTransferred INTEGER NOT NULL, totalBytes INTEGER, attemptCount INTEGER NOT NULL, lastErrorCode TEXT, lastError TEXT, allowMeteredNetwork INTEGER NOT NULL, persistedSourceGrant INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, completedAt INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cloud_transfers_status ON cloud_transfers(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cloud_transfers_updatedAt ON cloud_transfers(updatedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cloud_transfers_objectKey ON cloud_transfers(objectKey)")
            }
        }
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // PR #9 v13 lacks the audiobook track index introduced by PR #7 v8.
                val hasTrack = db.query("PRAGMA table_info(listening_positions)").use { cursor ->
                    val column = cursor.getColumnIndexOrThrow("name")
                    var found = false
                    while (cursor.moveToNext()) if (cursor.getString(column) == "trackIndex") found = true
                    found
                }
                if (!hasTrack) db.execSQL("ALTER TABLE listening_positions ADD COLUMN trackIndex INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `epub_annotations` (`id` TEXT NOT NULL, `fileAssetId` TEXT NOT NULL, `locatorJson` TEXT NOT NULL, `quote` TEXT NOT NULL, `tintArgb` INTEGER NOT NULL, `anchorVersion` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`fileAssetId`) REFERENCES `book_files`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_epub_annotations_fileAssetId` ON `epub_annotations` (`fileAssetId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_epub_annotations_updatedAt` ON `epub_annotations` (`updatedAt`)")
            }
        }
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `audio_track_positions` (`fileId` TEXT NOT NULL, `trackIndex` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `speed` REAL NOT NULL, `lastPlayed` INTEGER NOT NULL, `completed` INTEGER NOT NULL, `revision` INTEGER NOT NULL, PRIMARY KEY(`fileId`, `trackIndex`), FOREIGN KEY(`fileId`) REFERENCES `book_files`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("INSERT INTO audio_track_positions (fileId, trackIndex, positionMs, durationMs, speed, lastPlayed, completed, revision) SELECT p.fileId, p.trackIndex, p.positionMs, p.durationMs, p.speed, p.lastPlayed, p.completed, p.revision FROM listening_positions p INNER JOIN book_files f ON f.id = p.fileId WHERE p.trackIndex >= 0 AND f.format IN ('AUDIO', 'AUDIO_BUNDLE')")
            }
        }
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Do not infer work relationships: all existing editions start ungrouped.
                db.execSQL("CREATE TABLE IF NOT EXISTS `work_edition_links` (`bookId` TEXT NOT NULL, `workId` TEXT NOT NULL, PRIMARY KEY(`bookId`), FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_work_edition_links_workId` ON `work_edition_links` (`workId`)")
            }
        }
        fun get(context: Context): LibraryDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, LibraryDatabase::class.java, "crimson-library.db")
                .addMigrations(object : Migration(1, 2) {
                    override fun migrate(db: SupportSQLiteDatabase) {
                        db.execSQL("ALTER TABLE books ADD COLUMN positionRevision INTEGER NOT NULL DEFAULT 0")
                    }
                }, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17).build().also { INSTANCE = it }
        }
    }
}

private object ImportLock { val mutex = com.crimsonlibrary.app.storage.StorageMutationGate.mutex }

data class ImportBudgetAssessment(val decision: StorageBudgetPolicy.Decision, val estimatedAdditionalBytes: Long?)

/** Copies only selected documents, never moves/deletes provider originals. No network or cloud code. */
class LocalImporter(
    private val context: Context,
    private val dao: LibraryDao,
    private val root: File = File(context.filesDir, "originals")
) {
    init {
        com.crimsonlibrary.app.storage.StorageMutationGate.configure(context.filesDir, context.cacheDir, context.noBackupFilesDir)
    }

    private fun sourceSize(uri: Uri): Long? = context.contentResolver.query(
        uri, arrayOf(OpenableColumns.SIZE), null, null, null
    )?.use { cursor ->
        if (!cursor.moveToFirst()) null else {
            val index = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (index < 0 || cursor.isNull(index)) null else cursor.getLong(index).takeIf { it >= 0 }
        }
    }

    /** Counts every resident original, cover and cache payload, including interrupted partial files. */
    private fun currentDevicePayloadBytes(): Long =
        StorageInventory.managedPayloadBytes(StorageInventory.scan(context.filesDir, context.cacheDir))

    suspend fun assessBudget(uri: Uri, alreadySelectedBytes: Long = 0L): ImportBudgetAssessment = withContext(Dispatchers.IO) {
        ImportLock.mutex.withLock {
            val size = sourceSize(uri)
            val estimate = size ?: 512L * 1024L * 1024L
            val current = currentDevicePayloadBytes()
            val selected = alreadySelectedBytes.coerceAtLeast(0L)
            val projectedBase = if (Long.MAX_VALUE - current < selected) Long.MAX_VALUE else current + selected
            ImportBudgetAssessment(StorageBudgetPolicy.evaluate(projectedBase, estimate), size)
        }
    }

    suspend fun importFile(uri: Uri, allowOverBudget: Boolean = false, onProgress: suspend (String) -> Unit = {}): String = withContext(Dispatchers.IO) { ImportLock.mutex.withLock {
        root.mkdirs()
        val metadata = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) null else {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) cursor.getString(nameIndex) else null
                    val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex).takeIf { it >= 0 } else null
                    name to size
                }
            }
        }.getOrNull()
        val name = metadata?.first ?: "Untitled"
        val expectedSize = metadata?.second
        val budgetEstimate = expectedSize ?: 512L * 1024L * 1024L
        // Capture the resident baseline before staging so the staged bytes are not double-counted.
        val residentPayloadBytes = currentDevicePayloadBytes()
        when (StorageBudgetPolicy.evaluate(residentPayloadBytes, budgetEstimate)) {
            StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD ->
                return@withLock "Import blocked: this book could take local originals to 1 GiB or more. Back up or offload other books first."
            StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION -> if (!allowOverBudget) {
                return@withLock "Storage confirmation required: this import exceeds the 200 MiB default local budget."
            }
            StorageBudgetPolicy.Decision.ALLOW_WITHIN_BUDGET -> Unit
        }
        if (budgetEstimate <= 0L) return@withLock "Import blocked: the selected file is empty."
        val admission = com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(context.filesDir, context.cacheDir)
            .reserve(budgetEstimate, allowOverBudget)
        val reservation = when (admission) {
            is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted -> admission.reservation
            is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Rejected ->
                return@withLock if (admission.decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION)
                    "Storage confirmation required: this import exceeds the 200 MiB default local budget."
                else "Import blocked: the device storage protection limit would be reached."
        }
        // Never let provider bytes exceed the amount actually admitted by the coordinator.
        val hardRemaining = (StorageBudgetPolicy.PROTECTION_THRESHOLD_BYTES - residentPayloadBytes - 1L).coerceAtLeast(0L)
        val maxCopyBytes = minOf(512L * 1024L * 1024L, hardRemaining, budgetEstimate)
        val id = UUID.randomUUID().toString()
        val stage = File(root, ".$id.partial")
        var publishedId: String? = null
        try {
            ImportStateLog.write(root, id, ImportState.PENDING)
            ImportStateLog.write(root, id, ImportState.COPYING)
            onProgress("Copying original")
            val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot open selected file")
            val copied = stream.use { input -> stage.outputStream().use { output ->
                val result = ImportBytes.copy(input, output, maxCopyBytes)
                output.fd.sync()
                result
            } }
            val size = copied.size
            val hash = copied.sha256
            // Content providers can lie or omit DISPLAY_NAME/SIZE. Enforce the hard
            // protection threshold against the bytes actually copied, not just metadata.
            when (StorageBudgetPolicy.evaluate(residentPayloadBytes, size)) {
                StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD -> {
                    stage.delete()
                    ImportStateLog.write(root, id, ImportState.FAILED)
                    return@withLock "Import blocked: the actual file size would reach the 1 GiB device protection limit."
                }
                StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION -> if (!allowOverBudget) {
                    stage.delete()
                    ImportStateLog.write(root, id, ImportState.FAILED)
                    return@withLock "Storage confirmation required: actual size $size bytes."
                }
                StorageBudgetPolicy.Decision.ALLOW_WITHIN_BUDGET -> Unit
            }
            ImportStateLog.write(root, id, ImportState.VERIFYING)
            onProgress("Verifying source")
            val sizeAfter = sourceSize(uri)
            val secondSource = context.contentResolver.openInputStream(uri) ?: error("Cannot reread source for verification")
            SourceVerification.verify(expectedSize, sizeAfter, copied, secondSource, 512L * 1024 * 1024)
            require(sourceSize(uri) == expectedSize) { "Source size changed during verification" }
            // The complete, verified stage is now visible to the shared inventory under
            // originals/. Release its in-flight reservation before reserving validation
            // scratch space, avoiding a second count of the same staged payload.
            reservation.close()
            if (dao.countHash(hash) > 0) {
                ImportStateLog.write(root, id, ImportState.FAILED)
                return@withLock "Already in your library: $name; the new private copy was retained."
            }
            val format = FileInspector.detect(stage, name)
            onProgress("Inspecting book and cover")
            if (format == "AUDIO") AudioMetadata.validate(stage)
            if (format == "AUDIO_BUNDLE") AudioBundle.validate(context, stage, id, hash)
            val extracted = if (format == "AUDIO") AudioMetadata.extract(stage, context.filesDir, id) else BookMetadata.extract(stage, format, context.filesDir, id)
            val title = extracted.title ?: name.substringBeforeLast('.', name).ifBlank { "Untitled" }
            val pending = PendingImport(id, title, format, size, hash, sourceVerified = true)
            ImportJournal.write(root, pending)
            val dest = File(root, id)
            check(stage.renameTo(dest)) { "Could not safely save the local copy" }
            publishedId = id
            check(ImportJournal.matches(dest, pending)) { "Saved copy failed integrity verification" }
            onProgress("Saving to library")
            dao.add(Book(id = id, title = title, author = extracted.author ?: "Unknown author",
                description = extracted.description.orEmpty(), coverPath = extracted.coverPath,
                isbn = extracted.isbn, asin = extracted.asin, publisher = extracted.publisher,
                publicationDate = extracted.publicationDate, language = extracted.language),
                BookFile(UUID.randomUUID().toString(), id, format, id, size, hash))
            runCatching { ImportStateLog.write(root, id, ImportState.COMMITTED) }
            ImportJournal.path(root, id).delete() // journal only; never the user's original
            "Imported: $name"
        } catch (e: ImportLimitExceededException) {
            stage.delete()
            runCatching { ImportStateLog.write(root, id, ImportState.FAILED) }
            val reason = if (maxCopyBytes == budgetEstimate && expectedSize != null) {
                "the source exceeded its declared size"
            } else if (maxCopyBytes < 512L * 1024L * 1024L) {
                "the actual file would reach the 1 GiB device protection limit"
            } else {
                "the file exceeds the current 512 MiB per-import staging limit"
            }
            return@withLock "Import blocked: $reason. No local copy was published."
        } catch (e: Exception) {
            // An interrupted database commit may have succeeded: never delete a published copy here.
            // An orphan can be reconciled later; the source selected by the user is never touched.
            runCatching { ImportStateLog.write(root, id, if (ImportJournal.path(root, id).exists()) ImportState.RECOVERABLE else ImportState.FAILED) }
            if (e is CancellationException) throw e
            val retained = publishedId?.let { " A private copy was retained (ID: $it); recovery will retry on next launch." }.orEmpty()
            "Could not import $name: ${e.message ?: "unknown error"}.$retained"
        } finally {
            reservation.close()
        } // Incomplete stages are retained for review, never silently discarded.
    } }

    /**
     * Imports a document to the remote library first. The only device copy is a
     * bounded temporary staging file; no permanent original is published locally.
     * The catalogue row is committed only after both the original and manifest
     * have independently passed remote SHA-256 verification.
     */
    suspend fun importCloudFirst(
        uri: Uri,
        provider: CloudStorageProvider,
        allowOverBudget: Boolean = false,
        onProgress: suspend (String) -> Unit = {}
    ): String = withContext(Dispatchers.IO) { ImportLock.mutex.withLock {
        val metadata = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) null else {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) cursor.getString(nameIndex) else null
                    val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex).takeIf { it >= 0 } else null
                    name to size
                }
            }
        }.getOrNull()
        val name = metadata?.first?.takeIf { it.isNotBlank() } ?: "Untitled"
        val expectedSize = metadata?.second
        val baselineBytes = currentDevicePayloadBytes()
        val estimate = expectedSize ?: 512L * 1024L * 1024L
        when (StorageBudgetPolicy.evaluate(baselineBytes, estimate)) {
            StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD ->
                return@withLock "Import blocked: temporary cloud-first staging would reach the 1 GiB device protection limit."
            StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION -> if (!allowOverBudget) {
                return@withLock "Storage confirmation required: this cloud-first import exceeds the 200 MiB default staging budget."
            }
            StorageBudgetPolicy.Decision.ALLOW_WITHIN_BUDGET -> Unit
        }
        if (estimate <= 0L) return@withLock "Import blocked: the selected file is empty."
        val admission = com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(context.filesDir, context.cacheDir)
            .reserve(estimate, allowOverBudget)
        val reservation = when (admission) {
            is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted -> admission.reservation
            is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Rejected ->
                return@withLock if (admission.decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION)
                    "Storage confirmation required: this cloud-first import exceeds the 200 MiB default staging budget."
                else "Import blocked: the device storage protection limit would be reached."
        }
        val hardRemaining = (StorageBudgetPolicy.PROTECTION_THRESHOLD_BYTES - baselineBytes - 1L).coerceAtLeast(0L)
        val maxCopyBytes = minOf(hardRemaining, estimate)
        val id = UUID.randomUUID().toString()
        val stagingRoot = File(context.cacheDir, "cloud-payloads")
        val stage = File(stagingRoot, ".$id.partial")
        var uploadedOriginalId: String? = null
        var uploadedManifestId: String? = null
        var uploadedCoverId: String? = null
        var createdCoverPath: String? = null
        var catalogueCommitted = false
        try {
            check(stagingRoot.isDirectory || stagingRoot.mkdirs()) { "Could not create the cloud staging directory." }
            onProgress("Staging selected source")
            val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open selected file")
            val copied = input.use { source -> stage.outputStream().use { output ->
                val result = ImportBytes.copy(source, output, maxCopyBytes)
                output.fd.sync()
                result
            } }
            val size = copied.size
            val hash = copied.sha256
            when (StorageBudgetPolicy.evaluate(baselineBytes, size)) {
                StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD ->
                    return@withLock "Import blocked: actual staging bytes would reach the 1 GiB device protection limit."
                StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION -> if (!allowOverBudget) {
                    return@withLock "Storage confirmation required: actual size $size bytes."
                }
                StorageBudgetPolicy.Decision.ALLOW_WITHIN_BUDGET -> Unit
            }
            val secondSize = runCatching { sourceSize(uri) }.getOrNull()
            val secondSource = context.contentResolver.openInputStream(uri) ?: error("Cannot reread source for verification")
            SourceVerification.verify(expectedSize, secondSize, copied, secondSource, maxCopyBytes)
            require(sourceSize(uri) == expectedSize) { "The selected source changed during cloud-first import." }
            val format = FileInspector.detect(stage, name)
            require(CloudFirstFormatSupport.supports(format)) {
                "This file format is not supported for cloud-first import."
            }
            if (dao.countHash(hash) > 0) return@withLock "Already in your library: $name."
            onProgress("Reading book metadata")
            // Audio is validated with the platform media parser; grouped archives are indexed
            // without extracting their tracks. The manifest receives that stable mapping so a
            // cloud-only import can be opened and restored on another device.
            val bundleIndex = when (format) {
                "AUDIO" -> { AudioMetadata.validate(stage); null }
                "AUDIO_BUNDLE" -> com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex.build(stage, hash)
                else -> null
            }
            val extracted = when (format) {
                "AUDIO" -> AudioMetadata.extract(stage, context.filesDir, id)
                "AUDIO_BUNDLE" -> ExtractedMetadata(
                    title = name.substringBeforeLast('.', name).ifBlank { "Untitled audiobook" }
                )
                else -> BookMetadata.extract(stage, format, context.filesDir, id)
            }
            createdCoverPath = extracted.coverPath
            val title = extracted.title ?: name.substringBeforeLast('.', name).ifBlank { "Untitled" }
            val mime = CloudFirstFormatSupport.mimeType(format, name)
            onProgress("Uploading original to Google Drive")
            val uploaded = provider.upload(stage, id, name, mime, hash, format) { _, _ -> }
            uploadedOriginalId = uploaded.objectId
            val verifiedOriginal = provider.verifyRemote(uploaded.objectId, hash)
            require(verifiedOriginal.objectType == "original" && verifiedOriginal.objectKey == id &&
                verifiedOriginal.sizeBytes == size && verifiedOriginal.sha256.equals(hash, true)) {
                "The remote original failed its final identity and integrity check."
            }
            var coverObjectKey: String? = null
            var coverSha256: String? = null
            val coverFile = existingOwnedCover(context.filesDir, extracted.coverPath)
            if (extracted.coverPath != null) {
                requireNotNull(coverFile) { "The extracted cover is missing or invalid." }
                require(provider is GoogleDriveStorageProvider) { "This cloud provider cannot preserve the extracted cover." }
                val coverHash = sha256File(coverFile)
                val remoteCover = provider.uploadCover(coverFile, id, coverHash)
                uploadedCoverId = remoteCover.objectId
                coverObjectKey = remoteCover.objectKey
                coverSha256 = coverHash
            }
            onProgress("Uploading catalogue manifest")
            val importedAt = System.currentTimeMillis()
            val manifest = CloudLibraryManifest(
                schemaVersion = CloudLibraryManifest.EDITIONS_VERSION,
                audioBundleSnapshot = bundleIndex?.let { com.crimsonlibrary.app.storage.GroupedAudioCloud.mapping(id, it) },
                libraryState = com.crimsonlibrary.app.storage.ManifestLibraryState("ACTIVE", importedAt, null, null),
                bookId = id, originalObjectKey = id, originalSha256 = hash,
                originalSizeBytes = size, displayName = name, mimeType = mime, format = format,
                title = title, author = extracted.author ?: "Unknown author",
                description = extracted.description.orEmpty(), isbn = extracted.isbn, asin = extracted.asin,
                publisher = extracted.publisher, publicationDate = extracted.publicationDate,
                language = extracted.language, coverObjectKey = coverObjectKey,
                coverSha256 = coverSha256, updatedAtEpochMillis = System.currentTimeMillis()
            )
            val manifestFile = File(stagingRoot, "$id.crimson.json.partial")
            try {
                manifestFile.writeText(manifest.toJson(), Charsets.UTF_8)
                require(manifestFile.length() in 1L..(2L * 1024L * 1024L)) { "The catalogue manifest exceeds its size limit." }
                val manifestHash = sha256File(manifestFile)
                val remoteManifest = provider.uploadManifest(manifestFile, id, manifestHash)
                uploadedManifestId = remoteManifest.objectId
                val verifiedManifest = provider.verifyRemote(remoteManifest.objectId, manifestHash)
                require(verifiedManifest.objectType == "manifest" && verifiedManifest.objectKey == "manifest:$id" &&
                    verifiedManifest.sizeBytes == manifestFile.length() && verifiedManifest.sha256.equals(manifestHash, true)) {
                    "The remote catalogue manifest failed its final identity and integrity check."
                }
            } finally { manifestFile.delete() }
            onProgress("Adding cloud-only book to your library")
            val file = BookFile(UUID.randomUUID().toString(), id, format, ".cloud-only-$id", size, hash)
            val copy = CloudCopy(
                bookId = id, providerId = verifiedOriginal.providerId, objectId = verifiedOriginal.objectId,
                objectKey = verifiedOriginal.objectKey, displayName = name, mimeType = mime,
                sizeBytes = verifiedOriginal.sizeBytes, sha256 = hash, verified = true
            )
            // Once the DB transaction commits, cancellation must not roll back the
            // remote objects it references. Mark publication in the same non-cancellable block.
            withContext(kotlinx.coroutines.NonCancellable) {
            dao.addCloudImportedBook(
                Book(id = id, title = title, author = extracted.author ?: "Unknown author",
                    importedAt = importedAt,
                    description = extracted.description.orEmpty(), coverPath = extracted.coverPath,
                    isbn = extracted.isbn, asin = extracted.asin, publisher = extracted.publisher,
                    publicationDate = extracted.publicationDate, language = extracted.language),
                file, copy
            )
            catalogueCommitted = true
            }
            "Imported to Google Drive (cloud-only): $name"
        } catch (failure: Exception) {
            if (!catalogueCommitted) {
                uploadedManifestId?.let { runCatching { provider.delete(it) } }
                uploadedCoverId?.let { runCatching { provider.delete(it) } }
                uploadedOriginalId?.let { runCatching { provider.delete(it) } }
                createdCoverPath?.let { runCatching { CoverStore.deleteOwned(context, it) } }
            }
            if (failure is CancellationException) throw failure
            "Cloud-first import failed for $name: ${failure.message ?: "unknown error"}. No cloud-only catalogue entry was created."
        } finally {
            stage.delete()
            reservation.close()
        }
    } }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Full byte verification; reports damage without deleting any originals. */
    suspend fun auditFiles(): Set<String> = withContext(Dispatchers.IO) { ImportLock.mutex.withLock {
        dao.allFiles().filter { record ->
            if (record.relativePath.startsWith(".cloud-only-")) return@filter false
            runCatching {
                val expected = PendingImport(record.bookId, "", record.format, record.bytes, record.sha256)
                val file = File(root, record.relativePath)
                !ImportJournal.matches(file, expected)
            }.getOrDefault(true)
        }.map { it.bookId }.toSet()
    } }

    /** Runs before the shelf opens. Recover only fully copied, hashed, journaled files. */
    suspend fun recover(): List<String> = withContext(Dispatchers.IO) { ImportLock.mutex.withLock {
        root.mkdirs()
        val issues = mutableListOf<String>()
        val journals = root.listFiles()?.filter { it.name.endsWith(".pending") }.orEmpty()
        for (journal in journals) {
            try {
                val p = ImportJournal.read(journal)
                if (!p.sourceVerified) {
                    issues += "Retained unverified legacy import ${p.id}; reselect the original."
                    continue
                }
                val stage = File(root, ".${p.id}.partial")
                val dest = File(root, p.id)
                val candidate = if (dest.exists()) dest else stage
                if (!ImportJournal.matches(candidate, p)) {
                    issues += "Retained incomplete or changed import ${p.id}; reselect the original."
                    continue
                }
                val existing = dao.fileByHash(p.sha256)
                if (existing != null) {
                    if (existing.bookId == p.id && existing.relativePath == p.id) journal.delete()
                    else issues += "Retained a duplicate import ${p.id}; manual review required."
                    continue
                }
                if (!dest.exists() && !stage.renameTo(dest)) {
                    issues += "Could not publish retained import ${p.id}."; continue
                }
                if (p.format == "AUDIO") AudioMetadata.validate(dest)
                if (p.format == "AUDIO_BUNDLE") AudioBundle.validate(context, dest, p.id, p.sha256)
                val metadata = if (p.format == "AUDIO") AudioMetadata.extract(dest, context.filesDir, p.id) else BookMetadata.extract(dest, p.format, context.filesDir, p.id)
                dao.add(Book(id = p.id, title = metadata.title ?: p.title, author = metadata.author ?: "Unknown author",
                    description = metadata.description.orEmpty(), coverPath = metadata.coverPath,
                    isbn = metadata.isbn, asin = metadata.asin, publisher = metadata.publisher,
                    publicationDate = metadata.publicationDate, language = metadata.language),
                    BookFile(UUID.randomUUID().toString(), p.id, p.format, p.id, p.size, p.sha256))
                runCatching { ImportStateLog.write(root, p.id, ImportState.COMMITTED, recovery = true) }
                journal.delete()
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) { issues += "Retained an import journal for manual review: ${journal.name}" }
        }
        val pendingIds = journals.mapNotNull { runCatching { ImportJournal.read(it).id }.getOrNull() }.toSet()
        val incomplete = root.listFiles()?.count { f -> f.name.endsWith(".partial") && f.name.removePrefix(".").removeSuffix(".partial") !in pendingIds } ?: 0
        if (incomplete > 0) issues += "$incomplete incomplete private copy/copies retained; reselect the original to retry."
        val knownPaths = dao.allFiles().map { it.relativePath }.toSet()
        val orphaned = root.listFiles()?.count { f ->
            f.isFile && f.name.matches(Regex("[0-9a-fA-F-]{36}")) && f.name !in knownPaths && f.name !in pendingIds
        } ?: 0
        if (orphaned > 0) issues += "$orphaned unindexed private copy/copies retained for manual recovery; no data was deleted."
        issues
    } }

}
