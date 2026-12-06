package com.crimsonlibrary.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Transitional private, file-scoped annotation storage.
 *
 * This deliberately avoids a Room migration while PR #7 and PR #9 have competing schema
 * histories. The filename is derived from the opaque BookFile ID, never from a title/path.
 * The repository can later be replaced by a Room-backed implementation without changing the
 * reader-facing record contract.
 */
internal class EpubAnnotationFileStore(context: Context) {
    private val root = File(context.filesDir, "annotations/epub").apply { mkdirs() }

    private fun fileFor(fileAssetId: String): File {
        require(fileAssetId.isNotBlank()) { "A file asset ID is required." }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(fileAssetId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(root, "$digest.json")
    }

    @Synchronized
    fun read(fileAssetId: String): List<EpubHighlightRecord> {
        val file = fileFor(fileAssetId)
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText(Charsets.UTF_8))
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(
                    EpubHighlightRecord(
                        id = item.getString("id"),
                        fileAssetId = item.getString("fileAssetId"),
                        locatorJson = item.getString("locatorJson"),
                        quote = item.getString("quote"),
                        tintArgb = item.getInt("tintArgb"),
                        anchorVersion = item.getInt("anchorVersion")
                    )
                )
            }
        }
    }

    @Synchronized
    fun upsert(fileAssetId: String, record: EpubHighlightRecord) {
        require(record.fileAssetId == fileAssetId) { "Annotation belongs to another file." }
        require(record.id.isNotBlank()) { "Annotation ID is required." }
        val records = read(fileAssetId).filterNot { it.id == record.id } + record
        writeAtomically(fileFor(fileAssetId), records)
    }

    @Synchronized
    fun remove(fileAssetId: String, annotationId: String) {
        val records = read(fileAssetId).filterNot { it.id == annotationId }
        writeAtomically(fileFor(fileAssetId), records)
    }

    private fun writeAtomically(destination: File, records: List<EpubHighlightRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject()
                    .put("id", record.id)
                    .put("fileAssetId", record.fileAssetId)
                    .put("locatorJson", record.locatorJson)
                    .put("quote", record.quote)
                    .put("tintArgb", record.tintArgb)
                    .put("anchorVersion", record.anchorVersion)
            )
        }
        val temporary = File(root, ".${destination.name}.${System.nanoTime()}.tmp")
        try {
            temporary.writeText(array.toString(), Charsets.UTF_8)
            FileOutputStreamSync.sync(temporary)
            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                // Both paths are in the same private directory. Android's same-filesystem
                // rename is the fallback when the provider does not expose ATOMIC_MOVE.
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private object FileOutputStreamSync {
        fun sync(file: File) {
            java.io.FileOutputStream(file, true).use { it.fd.sync() }
        }
    }
}
