package com.crimson.library.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "works", indices = [Index("title")])
data class WorkEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val createdAt: Long
)

@Entity(
    tableName = "editions",
    foreignKeys = [ForeignKey(entity = WorkEntity::class, parentColumns = ["id"], childColumns = ["workId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("workId")]
)
data class EditionEntity(
    @PrimaryKey val id: String,
    val workId: String,
    val format: String,
    val language: String? = null,
    val publisher: String? = null,
    val createdAt: Long
)

@Entity(
    tableName = "file_assets",
    foreignKeys = [ForeignKey(entity = EditionEntity::class, parentColumns = ["id"], childColumns = ["editionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("editionId"), Index("sha256")]
)
data class FileAssetEntity(
    @PrimaryKey val id: String,
    val editionId: String,
    val originalFilename: String,
    val internalPath: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val sha256: String,
    val importedAt: Long
)

@Entity(
    tableName = "reading_positions",
    foreignKeys = [ForeignKey(entity = EditionEntity::class, parentColumns = ["id"], childColumns = ["editionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["editionId"], unique = true)]
)
data class ReadingPositionEntity(
    @PrimaryKey val id: String,
    val editionId: String,
    val locator: String,
    val progress: Float,
    val updatedAt: Long,
    val revision: Long
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [ForeignKey(entity = EditionEntity::class, parentColumns = ["id"], childColumns = ["editionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("editionId"), Index("createdAt")]
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val editionId: String,
    val locator: String,
    val label: String,
    val createdAt: Long
)

@Entity(
    tableName = "listening_positions",
    foreignKeys = [ForeignKey(entity = EditionEntity::class, parentColumns = ["id"], childColumns = ["editionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["editionId"], unique = true)]
)
data class ListeningPositionEntity(
    @PrimaryKey val editionId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
)

data class LibraryRow(
    val workId: String,
    val title: String,
    val subtitle: String?,
    val description: String?,
    val editionId: String,
    val format: String,
    val assetId: String,
    val internalPath: String,
    val originalFilename: String,
    val importedAt: Long,
    val readingProgress: Float?
)

@Dao
interface LibraryDao {
    @Query("""
        SELECT works.id AS workId, works.title AS title,
               works.subtitle AS subtitle, works.description AS description,
               editions.id AS editionId, editions.format AS format,
               file_assets.id AS assetId, file_assets.internalPath AS internalPath,
               file_assets.originalFilename AS originalFilename,
               file_assets.importedAt AS importedAt,
               reading_positions.progress AS readingProgress
        FROM works
        INNER JOIN editions ON editions.workId = works.id
        INNER JOIN file_assets ON file_assets.editionId = editions.id
        LEFT JOIN reading_positions ON reading_positions.editionId = editions.id
        ORDER BY file_assets.importedAt DESC
    """)
    fun observeLibrary(): Flow<List<LibraryRow>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWork(work: WorkEntity)

    @Query("UPDATE works SET title = :title, subtitle = :subtitle, description = :description WHERE id = :workId")
    suspend fun updateWorkMetadata(workId: String, title: String, subtitle: String?, description: String?)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEdition(edition: EditionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAsset(asset: FileAssetEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("SELECT * FROM bookmarks WHERE editionId = :editionId ORDER BY createdAt DESC")
    fun observeBookmarks(editionId: String): Flow<List<BookmarkEntity>>

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmark(bookmarkId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replacePosition(position: ReadingPositionEntity)

    @Query("SELECT * FROM reading_positions WHERE editionId = :editionId LIMIT 1")
    suspend fun getPosition(editionId: String): ReadingPositionEntity?

    @Transaction
    suspend fun savePosition(position: ReadingPositionEntity) {
        val current = getPosition(position.editionId)
        if (current == null || position.updatedAt >= current.updatedAt) {
            replacePosition(position.copy(id = position.editionId))
        }
    }


    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceListeningPosition(position: ListeningPositionEntity)

    @Query("SELECT * FROM listening_positions WHERE editionId = :editionId LIMIT 1")
    suspend fun getListeningPosition(editionId: String): ListeningPositionEntity?

    @Transaction
    suspend fun saveListeningPosition(position: ListeningPositionEntity) {
        val current = getListeningPosition(position.editionId)
        if (current == null || position.updatedAt >= current.updatedAt) {
            replaceListeningPosition(position)
        }
    }

    @Transaction
    suspend fun insertImportedBook(work: WorkEntity, edition: EditionEntity, asset: FileAssetEntity) {
        insertWork(work)
        insertEdition(edition)
        insertAsset(asset)
    }
}

@Database(
    entities = [WorkEntity::class, EditionEntity::class, FileAssetEntity::class, ReadingPositionEntity::class, BookmarkEntity::class, ListeningPositionEntity::class],
    version = 3,
    exportSchema = true
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS bookmarks (
                        id TEXT NOT NULL PRIMARY KEY,
                        editionId TEXT NOT NULL,
                        locator TEXT NOT NULL,
                        label TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_editionId ON bookmarks(editionId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_createdAt ON bookmarks(createdAt)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS listening_positions (
                        editionId TEXT NOT NULL PRIMARY KEY,
                        positionMs INTEGER NOT NULL,
                        durationMs INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_listening_positions_editionId ON listening_positions(editionId)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS bookmarks (id TEXT NOT NULL PRIMARY KEY, editionId TEXT NOT NULL, locator TEXT NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_editionId ON bookmarks(editionId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_createdAt ON bookmarks(createdAt)")
            }
        }
    }
}
