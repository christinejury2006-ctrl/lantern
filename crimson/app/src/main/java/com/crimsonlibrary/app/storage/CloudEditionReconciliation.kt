package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.LibraryDao
import kotlinx.coroutines.flow.first

/** A verified backup is a proposal, not permission to overwrite an existing local choice. */
internal data class EditionConflict(
    val bookId: String,
    val title: String,
    val sha256: String,
    val bytes: Long,
    val format: String,
    val localWorkId: String?,
    val cloudWorkId: String?,
    val localPeers: List<String>,
    val cloudPeers: List<String>
)

internal object CloudEditionReconciliation {
    suspend fun find(dao: LibraryDao, entries: List<Pair<RemoteObject, CloudLibraryManifest>>): List<EditionConflict> {
        // A duplicated book identity is never used to propose a destructive change.
        val unique = entries.groupBy { it.second.bookId }.filterValues { it.size == 1 }.values.map { it.single() }
            .filter { (remote, manifest) ->
                try { manifest.validateFor(remote); remote.providerId == GoogleDriveStorageProvider.PROVIDER_ID && manifest.schemaVersion >= CloudLibraryManifest.EDITIONS_VERSION }
                catch (_: IllegalArgumentException) { false }
            }
        val localLinks = dao.workEditionLinks().first()
        val byWork = unique.map { it.second }.filter { it.workId != null }.groupBy { it.workId }
        return unique.mapNotNull { (_, manifest) ->
            val book = dao.getBook(manifest.bookId) ?: return@mapNotNull null
            val matching = dao.filesForBook(book.id).singleOrNull {
                it.bytes == manifest.originalSizeBytes && it.format.equals(manifest.format, true) && it.sha256.equals(manifest.originalSha256, true)
            } ?: return@mapNotNull null
            val local = dao.workEditionLink(book.id)?.workId
            if (local == manifest.workId) return@mapNotNull null
            val localPeers = localLinks.filter { local != null && it.workId == local && it.bookId != book.id }
                .mapNotNull { dao.getBook(it.bookId)?.title }.distinct().sorted().take(10)
            val peers = byWork[manifest.workId].orEmpty().filter { it.bookId != book.id }.map { it.title }.distinct().sorted().take(10)
            EditionConflict(book.id, book.title, matching.sha256, matching.bytes, matching.format, local, manifest.workId, localPeers, peers)
        }.sortedBy { it.title.lowercase() }
    }

    suspend fun apply(dao: LibraryDao, proposal: EditionConflict): Boolean =
        dao.applyCloudEditionChoice(proposal.bookId, proposal.sha256, proposal.bytes, proposal.format, proposal.localWorkId, proposal.cloudWorkId)
}
