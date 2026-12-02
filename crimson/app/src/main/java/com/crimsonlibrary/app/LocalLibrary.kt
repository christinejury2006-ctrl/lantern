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
import androidx.room.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile

@Entity(tableName = "books")
data class Book(
    @PrimaryKey val id: String, val title: String, val author: String,
    val description: String = "", val coverPath: String? = null,
    val status: String = "UNREAD", val position: Int = 0, val lastOpened: Long = 0,
    val importedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "book_files", foreignKeys = [ForeignKey(entity = Book::class,
    parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index(value = ["sha256"], unique = true)])
data class BookFile(
    @PrimaryKey val id: String, val bookId: String, val format: String,
    val relativePath: String, val bytes: Long, val sha256: String
)

data class ShelfItem(val id: String, val title: String, val author: String, val description: String,
    val coverPath: String?, val status: String, val position: Int, val lastOpened: Long,
    val importedAt: Long, val format: String, val relativePath: String, val bytes: Long, val sha256: String)

@Dao
abstract class LibraryDao {
    @Query("SELECT books.*, book_files.format, book_files.relativePath, book_files.bytes, book_files.sha256 FROM books JOIN book_files ON books.id = book_files.bookId ORDER BY books.importedAt DESC")
    abstract fun shelf(): Flow<List<ShelfItem>>
    @Query("SELECT COUNT(*) FROM book_files WHERE sha256 = :hash")
    abstract suspend fun countHash(hash: String): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertBook(book: Book)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertFile(file: BookFile)
    @Transaction open suspend fun add(book: Book, file: BookFile) { insertBook(book); insertFile(file) }
    @Query("UPDATE books SET position = :position, lastOpened = :opened, status = 'READING' WHERE id = :id")
    abstract suspend fun savePosition(id: String, position: Int, opened: Long)
}

@Database(entities = [Book::class, BookFile::class], version = 1, exportSchema = false)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    companion object {
        @Volatile private var INSTANCE: LibraryDatabase? = null
        fun get(context: Context): LibraryDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, LibraryDatabase::class.java, "crimson-library.db")
                .build().also { INSTANCE = it }
        }
    }
}

/** Copies only selected documents, never moves/deletes provider originals. No network or cloud code. */
class LocalImporter(private val context: Context, private val dao: LibraryDao) {
    private val root = File(context.filesDir, "originals")
    suspend fun importFile(uri: Uri): String = withContext(Dispatchers.IO) {
        root.mkdirs()
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: "Untitled"
        val stage = File(root, ".${UUID.randomUUID()}.partial")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot open selected file")
            stream.use { input -> stage.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    size += count
                    require(size <= 512L * 1024 * 1024) { "File exceeds the 512 MB local import limit" }
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            } }
            require(size > 0) { "File is empty" }
            val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            if (dao.countHash(hash) > 0) return@withContext "Already in your library: $name"
            val format = detect(stage, name)
            val id = UUID.randomUUID().toString()
            val dest = File(root, id)
            check(stage.renameTo(dest)) { "Could not safely save the local copy" }
            val title = name.substringBeforeLast('.', name).ifBlank { "Untitled" }
            dao.add(Book(id = id, title = title, author = "Unknown author"),
                BookFile(UUID.randomUUID().toString(), id, format, id, size, hash))
            "Imported: $name"
        } catch (e: Exception) {
            // An interrupted database commit may have succeeded: never delete a published copy here.
            // An orphan can be reconciled later; the source selected by the user is never touched.
            if (e is CancellationException) throw e
            "Could not import $name: ${e.message ?: "unknown error"}"
        } finally { stage.delete() }
    }

    private fun detect(file: File, name: String): String {
        val head = file.inputStream().use { it.readNBytesCompat(4096) }
        if (head.take(1024).toByteArray().toString(Charsets.ISO_8859_1).contains("%PDF-")) return "PDF"
        if (head.size >= 4 && head[0] == 0x50.toByte() && head[1] == 0x4b.toByte()) {
            val valid = runCatching { ZipFile(file).use { zip ->
                zip.getEntry("META-INF/container.xml") != null && zip.size() <= 10000
            } }.getOrDefault(false)
            require(valid) { "ZIP is not a supported EPUB" }
            return "EPUB"
        }
        require(!head.contains(0.toByte())) { "Unsupported binary format" }
        val lower = name.lowercase()
        require(lower.endsWith(".txt") || lower.endsWith(".html") || lower.endsWith(".htm")) { "Unsupported format" }
        return if (lower.endsWith(".txt")) "TXT" else "HTML"
    }
}
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val data = ByteArray(limit); var total = 0
    while (total < limit) { val n = read(data, total, limit - total); if (n <= 0) break; total += n }
    return data.copyOf(total)
}
