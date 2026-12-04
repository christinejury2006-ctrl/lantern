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
    val createdAt: Long,
    val author: String? = null,
    val coverPath: String? = null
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
    tableName = "reading_journal",
    foreignKeys = [ForeignKey(entity = EditionEntity::class, parentColumns = ["id"], childColumns = ["editionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("editionId"), Index("updatedAt")]
)
data class ReadingJournalEntryEntity(
    @PrimaryKey val id: String,
    val editionId: String,
    val locator: String,
    val kind: String,
    val excerpt: String?,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long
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
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "1.0") val playbackSpeed: Float = 1.0f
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
    val readingProgress: Float?,
    val hasBookmarks: Boolean,
    val collectionIds: String?,
    val author: String?,
    val publisher: String?,
    val listeningProgress: Float?,
    val coverPath: String?
)


@Entity(tableName = "collections", indices = [Index("name")])
data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long
)

@Entity(
    tableName = "collection_books",
    primaryKeys = ["collectionId", "workId"],
    foreignKeys = [
        ForeignKey(entity = CollectionEntity::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = WorkEntity::class, parentColumns = ["id"], childColumns = ["workId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("workId")]
)
data class CollectionBookEntity(
    val collectionId: String,
    val workId: String,
    val addedAt: Long
)

@Dao
interface LibraryDao {
    @Query("""
        SELECT works.id AS workId, works.title AS title,
               works.subtitle AS subtitle, works.description AS description,
               works.author AS author, works.coverPath AS coverPath, editions.publisher AS publisher,
               editions.id AS editionId, editions.format AS format,
               file_assets.id AS assetId, file_assets.internalPath AS internalPath,
               file_assets.originalFilename AS originalFilename,
               file_assets.importedAt AS importedAt,
               reading_positions.progress AS readingProgress,
               CASE WHEN listening_positions.durationMs > 0 THEN CAST(listening_positions.positionMs AS REAL) / listening_positions.durationMs ELSE NULL END AS listeningProgress,
               EXISTS(SELECT 1 FROM bookmarks WHERE bookmarks.editionId = editions.id) AS hasBookmarks,
               (SELECT GROUP_CONCAT(collectionId, ',') FROM collection_books WHERE workId = works.id) AS collectionIds
        FROM works
        INNER JOIN editions ON editions.workId = works.id
        INNER JOIN file_assets ON file_assets.editionId = editions.id
        LEFT JOIN reading_positions ON reading_positions.editionId = editions.id
        LEFT JOIN listening_positions ON listening_positions.editionId = editions.id
        ORDER BY file_assets.importedAt DESC
    """)
    fun observeLibrary(): Flow<List<LibraryRow>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWork(work: WorkEntity)

    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCollection(collection: CollectionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addWorkToCollection(entry: CollectionBookEntity)

    @Query("SELECT collectionId FROM collection_books WHERE workId = :workId")
    fun observeCollectionIds(workId: String): Flow<List<String>>

    @Query("SELECT * FROM collections WHERE id = :collectionId LIMIT 1")
    suspend fun getCollection(collectionId: String): CollectionEntity?

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollection(collectionId: String)

    @Query("UPDATE collections SET name = :name WHERE id = :collectionId")
    suspend fun renameCollection(collectionId: String, name: String)

    @Query("UPDATE works SET title = :title, subtitle = :subtitle, description = :description, author = :author WHERE id = :workId")
    suspend fun updateWorkFields(workId: String, title: String, subtitle: String?, description: String?, author: String?)

    @Query("UPDATE editions SET publisher = :publisher WHERE id = :editionId")
    suspend fun updateEditionPublisher(editionId: String, publisher: String?)

    @Transaction
    suspend fun updateWorkMetadata(workId: String, editionId: String, title: String, subtitle: String?, description: String?, author: String?, publisher: String?) {
        updateWorkFields(workId, title, subtitle, description, author)
        updateEditionPublisher(editionId, publisher)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEdition(edition: EditionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAsset(asset: FileAssetEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJournalEntry(entry: ReadingJournalEntryEntity)

    @Query("SELECT * FROM reading_journal WHERE editionId = :editionId ORDER BY updatedAt DESC")
    fun observeJournalEntries(editionId: String): Flow<List<ReadingJournalEntryEntity>>

    @Query("DELETE FROM reading_journal WHERE id = :entryId")
    suspend fun deleteJournalEntry(entryId: String)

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

    @Transaction
    suspend fun insertImportedEdition(edition: EditionEntity, asset: FileAssetEntity) {
        insertEdition(edition)
        insertAsset(asset)
    }
}

@Database(
    entities = [WorkEntity::class, EditionEntity::class, FileAssetEntity::class, ReadingPositionEntity::class, BookmarkEntity::class, ListeningPositionEntity::class, CollectionEntity::class, CollectionBookEntity::class, ReadingJournalEntryEntity::class],
    version = 8,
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
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS collections (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_collections_name ON collections(name)")
                db.execSQL("CREATE TABLE IF NOT EXISTS collection_books (collectionId TEXT NOT NULL, workId TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(collectionId, workId), FOREIGN KEY(collectionId) REFERENCES collections(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_collection_books_workId ON collection_books(workId)")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE works ADD COLUMN author TEXT")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE listening_positions ADD COLUMN playbackSpeed REAL NOT NULL DEFAULT 1.0")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE works ADD COLUMN coverPath TEXT")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS reading_journal (
                        id TEXT NOT NULL PRIMARY KEY,
                        editionId TEXT NOT NULL,
                        locator TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        excerpt TEXT,
                        content TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_journal_editionId ON reading_journal(editionId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_journal_updatedAt ON reading_journal(updatedAt)")
            }
        }
    }
}
