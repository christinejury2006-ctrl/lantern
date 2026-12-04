package com.crimson.library.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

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

data class LibraryRow(
    val workId: String,
    val title: String,
    val editionId: String,
    val format: String,
    val assetId: String,
    val internalPath: String,
    val originalFilename: String,
    val importedAt: Long
)

@Dao
interface LibraryDao {
    @Query("""
        SELECT works.id AS workId, works.title AS title,
               editions.id AS editionId, editions.format AS format,
               file_assets.id AS assetId, file_assets.internalPath AS internalPath,
               file_assets.originalFilename AS originalFilename,
               file_assets.importedAt AS importedAt
        FROM works
        INNER JOIN editions ON editions.workId = works.id
        INNER JOIN file_assets ON file_assets.editionId = editions.id
        ORDER BY file_assets.importedAt DESC
    """)
    fun observeLibrary(): Flow<List<LibraryRow>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWork(work: WorkEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEdition(edition: EditionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAsset(asset: FileAssetEntity)

    @Query("""
        INSERT INTO reading_positions(id, editionId, locator, progress, updatedAt, revision)
        VALUES(:id, :editionId, :locator, :progress, :updatedAt, :revision)
        ON CONFLICT(editionId) DO UPDATE SET
            locator = excluded.locator,
            progress = excluded.progress,
            updatedAt = excluded.updatedAt,
            revision = MAX(reading_positions.revision + 1, excluded.revision),
            id = reading_positions.id
        WHERE excluded.updatedAt >= reading_positions.updatedAt
    """)
    suspend fun savePosition(
        id: String,
        editionId: String,
        locator: String,
        progress: Float,
        updatedAt: Long,
        revision: Long
    )

    @Query("SELECT * FROM reading_positions WHERE editionId = :editionId LIMIT 1")
    suspend fun getPosition(editionId: String): ReadingPositionEntity?

    @Transaction
    suspend fun insertImportedBook(work: WorkEntity, edition: EditionEntity, asset: FileAssetEntity) {
        insertWork(work)
        insertEdition(edition)
        insertAsset(asset)
    }
}

@Database(
    entities = [WorkEntity::class, EditionEntity::class, FileAssetEntity::class, ReadingPositionEntity::class],
    version = 1,
    exportSchema = true
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
}
