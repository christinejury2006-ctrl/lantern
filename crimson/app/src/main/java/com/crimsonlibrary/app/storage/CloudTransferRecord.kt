package com.crimsonlibrary.app.storage

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Durable user-visible transfer intent. Credentials and Drive resumable session URIs
 * are deliberately excluded; they live in a separate app-private secret store.
 */
@Entity(
    tableName = "cloud_transfers",
    indices = [Index("status"), Index("updatedAt"), Index("objectKey")]
)
data class CloudTransferRecord(
    @PrimaryKey val id: String,
    val direction: String,
    val status: String,
    val phase: String,
    val bookId: String? = null,
    val providerId: String = "google_drive",
    val sourceUri: String? = null,
    val sourceDisplayName: String = "",
    val mimeType: String = "application/octet-stream",
    val format: String? = null,
    val stageRelativePath: String? = null,
    val expectedBytes: Long? = null,
    val expectedSha256: String? = null,
    val objectKey: String? = null,
    val remoteObjectId: String? = null,
    val coverObjectId: String? = null,
    val manifestObjectId: String? = null,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long? = null,
    val attemptCount: Int = 0,
    val lastErrorCode: String? = null,
    val lastError: String? = null,
    val allowMeteredNetwork: Boolean = false,
    val persistedSourceGrant: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
) {
    init {
        require(id.isNotBlank())
        require(direction in CloudTransferDirection.ALL)
        require(status in CloudTransferStatus.ALL)
        require(phase in CloudTransferPhase.ALL)
        require(bytesTransferred >= 0L && (totalBytes == null || totalBytes >= 0L))
        require(attemptCount >= 0)
        require(expectedBytes == null || expectedBytes >= 0L)
        require(expectedSha256 == null || expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
    }
}

object CloudTransferDirection {
    const val IMPORT_UPLOAD = "IMPORT_UPLOAD"
    const val BACKUP_UPLOAD = "BACKUP_UPLOAD"
    const val RESTORE_DOWNLOAD = "RESTORE_DOWNLOAD"
    const val CLOUD_OPEN = "CLOUD_OPEN"
    val ALL = setOf(IMPORT_UPLOAD, BACKUP_UPLOAD, RESTORE_DOWNLOAD, CLOUD_OPEN)
}

object CloudTransferStatus {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val WAITING_FOR_NETWORK = "WAITING_FOR_NETWORK"
    const val WAITING_FOR_AUTH = "WAITING_FOR_AUTH"
    const val PAUSED = "PAUSED"
    const val RETRYABLE_FAILURE = "RETRYABLE_FAILURE"
    const val PERMANENT_FAILURE = "PERMANENT_FAILURE"
    const val NEEDS_SOURCE = "NEEDS_SOURCE"
    const val SUCCEEDED = "SUCCEEDED"
    const val CANCELLED = "CANCELLED"
    val ALL = setOf(QUEUED, RUNNING, WAITING_FOR_NETWORK, WAITING_FOR_AUTH, PAUSED,
        RETRYABLE_FAILURE, PERMANENT_FAILURE, NEEDS_SOURCE, SUCCEEDED, CANCELLED)
    val ACTIVE = setOf(QUEUED, RUNNING, WAITING_FOR_NETWORK, WAITING_FOR_AUTH,
        PAUSED, RETRYABLE_FAILURE, NEEDS_SOURCE)
}

object CloudTransferPhase {
    const val ACQUIRE_SOURCE = "ACQUIRE_SOURCE"
    const val STAGE_SOURCE = "STAGE_SOURCE"
    const val VERIFY_SOURCE = "VERIFY_SOURCE"
    const val UPLOAD_ORIGINAL = "UPLOAD_ORIGINAL"
    const val VERIFY_ORIGINAL = "VERIFY_ORIGINAL"
    const val UPLOAD_COVER = "UPLOAD_COVER"
    const val UPLOAD_MANIFEST = "UPLOAD_MANIFEST"
    const val VERIFY_MANIFEST = "VERIFY_MANIFEST"
    const val COMMIT_CATALOGUE = "COMMIT_CATALOGUE"
    const val DOWNLOAD = "DOWNLOAD"
    const val VERIFY_LOCAL = "VERIFY_LOCAL"
    const val COMMIT_RESTORE = "COMMIT_RESTORE"
    const val CLEANUP = "CLEANUP"
    val ALL = setOf(ACQUIRE_SOURCE, STAGE_SOURCE, VERIFY_SOURCE, UPLOAD_ORIGINAL,
        VERIFY_ORIGINAL, UPLOAD_COVER, UPLOAD_MANIFEST, VERIFY_MANIFEST,
        COMMIT_CATALOGUE, DOWNLOAD, VERIFY_LOCAL, COMMIT_RESTORE, CLEANUP)
}

/** Pure transition rules keep stale workers from reviving terminal transfer records. */
object CloudTransferTransitions {
    private val allowed = mapOf(
        CloudTransferStatus.QUEUED to setOf(
            CloudTransferStatus.RUNNING, CloudTransferStatus.PAUSED,
            CloudTransferStatus.CANCELLED, CloudTransferStatus.PERMANENT_FAILURE,
            CloudTransferStatus.NEEDS_SOURCE
        ),
        CloudTransferStatus.RUNNING to setOf(
            CloudTransferStatus.WAITING_FOR_NETWORK, CloudTransferStatus.WAITING_FOR_AUTH,
            CloudTransferStatus.PAUSED, CloudTransferStatus.RETRYABLE_FAILURE,
            CloudTransferStatus.PERMANENT_FAILURE, CloudTransferStatus.NEEDS_SOURCE,
            CloudTransferStatus.SUCCEEDED, CloudTransferStatus.CANCELLED
        ),
        CloudTransferStatus.WAITING_FOR_NETWORK to setOf(
            CloudTransferStatus.RUNNING, CloudTransferStatus.PAUSED,
            CloudTransferStatus.CANCELLED, CloudTransferStatus.PERMANENT_FAILURE
        ),
        CloudTransferStatus.WAITING_FOR_AUTH to setOf(
            CloudTransferStatus.RUNNING, CloudTransferStatus.PAUSED,
            CloudTransferStatus.CANCELLED, CloudTransferStatus.PERMANENT_FAILURE
        ),
        CloudTransferStatus.PAUSED to setOf(
            CloudTransferStatus.QUEUED, CloudTransferStatus.RUNNING, CloudTransferStatus.CANCELLED
        ),
        CloudTransferStatus.RETRYABLE_FAILURE to setOf(
            CloudTransferStatus.QUEUED, CloudTransferStatus.RUNNING,
            CloudTransferStatus.CANCELLED, CloudTransferStatus.PERMANENT_FAILURE
        ),
        CloudTransferStatus.PERMANENT_FAILURE to setOf(
            CloudTransferStatus.QUEUED, CloudTransferStatus.CANCELLED
        ),
        CloudTransferStatus.NEEDS_SOURCE to setOf(
            CloudTransferStatus.QUEUED, CloudTransferStatus.CANCELLED
        ),
        CloudTransferStatus.SUCCEEDED to emptySet(),
        CloudTransferStatus.CANCELLED to emptySet()
    )

    fun canMove(from: String, to: String): Boolean {
        if (from !in CloudTransferStatus.ALL || to !in CloudTransferStatus.ALL) return false
        return from == to || allowed[from].orEmpty().contains(to)
    }

    fun isRetryableHttpStatus(code: Int): Boolean =
        code == 408 || code == 429 || code in 500..599
}
