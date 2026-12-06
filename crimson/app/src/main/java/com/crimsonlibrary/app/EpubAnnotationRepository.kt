package com.crimsonlibrary.app

/** Room-backed, exact-file annotation repository. */
internal class EpubAnnotationRepository(private val dao: LibraryDao) {
    suspend fun read(fileAssetId: String): List<EpubHighlightRecord> {
        require(fileAssetId.isNotBlank()) { "A file asset ID is required." }
        return dao.epubAnnotations(fileAssetId).map { row ->
            EpubHighlightRecord(
                id = row.id,
                fileAssetId = row.fileAssetId,
                locatorJson = row.locatorJson,
                quote = row.quote,
                tintArgb = row.tintArgb,
                anchorVersion = row.anchorVersion
            )
        }
    }

    suspend fun upsert(fileAssetId: String, record: EpubHighlightRecord) {
        require(fileAssetId.isNotBlank() && record.fileAssetId == fileAssetId) {
            "Annotation belongs to another file."
        }
        require(record.id.isNotBlank() && record.quote.isNotBlank() && record.locatorJson.isNotBlank()) {
            "A highlight needs an ID, locator and selected text."
        }
        val existing = dao.epubAnnotations(fileAssetId).firstOrNull { it.id == record.id }
        dao.upsertEpubAnnotation(
            EpubAnnotation(
                id = record.id,
                fileAssetId = fileAssetId,
                locatorJson = record.locatorJson,
                quote = record.quote,
                tintArgb = record.tintArgb,
                anchorVersion = record.anchorVersion,
                createdAt = existing?.let { dao.epubAnnotations(fileAssetId).first { row -> row.id == record.id }.createdAt }
                    ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun remove(fileAssetId: String, annotationId: String): Int =
        dao.deleteEpubAnnotation(annotationId, fileAssetId)
}
