package com.crimsonlibrary.app.storage

import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** Records intent before local deletion; recovery never deletes an original. */
internal object OffloadJournal {
    fun begin(filesDir: File, bookId: String, relativePath: String, sha256: String, remoteObjectId: String): File {
        require(bookId.isNotBlank() && bookId.length <= 128 && remoteObjectId.isNotBlank())
        require(relativePath.isNotBlank() && File(relativePath).name == relativePath && relativePath !in setOf(".", ".."))
        require(sha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        val dir = File(filesDir, "offload-journal")
        check(dir.isDirectory || dir.mkdirs()) { "Could not create the offload journal." }
        val marker = File(dir, UUID.randomUUID().toString() + ".json")
        check(marker.createNewFile())
        try {
            val json = JSONObject().put("version", 1).put("bookId", bookId).put("relativePath", relativePath)
                .put("sha256", sha256).put("remoteObjectId", remoteObjectId).toString()
            marker.outputStream().use { it.write(json.toByteArray(Charsets.UTF_8)); it.fd.sync() }
            return marker
        } catch (failure: Exception) {
            marker.delete()
            throw failure
        }
    }

    data class RetainedOffload(
        val bookId: String,
        val relativePath: String,
        val sha256: String,
        val remoteObjectId: String
    )

    /**
     * Recover a retained original only after the catalogue has been reconciled with it.
     * A crash can occur after the DB path is marked cloud-only but before the file is
     * deleted. In that case the original must be reattached, not orphaned.
     */
    suspend fun recoverRetained(
        filesDir: File,
        reconcileCatalogue: suspend (RetainedOffload) -> Boolean = { true }
    ): Int {
        val directory = File(filesDir, "offload-journal")
        if (!directory.isDirectory) return 0
        val root = File(filesDir, "originals").canonicalFile
        var recovered = 0
        for (marker in directory.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".json") }) {
            try {
                require(marker.length() in 1L..16_384L)
                val json = JSONObject(marker.readText(Charsets.UTF_8))
                require(json.getInt("version") == 1)
                val id = json.getString("bookId")
                val remote = json.getString("remoteObjectId")
                val name = json.getString("relativePath")
                val expected = json.getString("sha256")
                require(id.isNotBlank() && remote.isNotBlank())
                require(name.isNotBlank() && File(name).name == name && name !in setOf(".", ".."))
                require(expected.matches(Regex("(?i)^[a-f0-9]{64}$")))
                val original = File(root, name).canonicalFile
                require(original.parentFile == root && original.isFile)
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                original.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n > 0) digest.update(buffer, 0, n)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                if (!actual.equals(expected, true)) continue
                val entry = RetainedOffload(id, name, expected, remote)
                if (reconcileCatalogue(entry) && (marker.delete() || !marker.exists())) recovered++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep malformed, changed, or unreconciled markers for explicit review.
            }
        }
        return recovered
    }

    /** Finish cleanup after a crash that happened after the catalogue became cloud-only and the original was deleted. */
    suspend fun recoverCompleted(
        filesDir: File,
        finalizeCloudOnly: suspend (RetainedOffload) -> Boolean
    ): Int {
        val directory = File(filesDir, "offload-journal")
        if (!directory.isDirectory) return 0
        val root = File(filesDir, "originals").canonicalFile
        var recovered = 0
        for (marker in directory.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".json") }) {
            try {
                require(marker.length() in 1L..16_384L)
                val json = JSONObject(marker.readText(Charsets.UTF_8))
                require(json.getInt("version") == 1)
                val entry = RetainedOffload(
                    json.getString("bookId"), json.getString("relativePath"),
                    json.getString("sha256"), json.getString("remoteObjectId")
                )
                require(entry.bookId.isNotBlank() && entry.remoteObjectId.isNotBlank())
                require(entry.relativePath.isNotBlank() && File(entry.relativePath).name == entry.relativePath &&
                    entry.relativePath !in setOf(".", ".."))
                require(entry.sha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
                val original = File(root, entry.relativePath).canonicalFile
                require(original.parentFile == root)
                if (original.exists()) continue
                if (finalizeCloudOnly(entry) && (marker.delete() || !marker.exists())) recovered++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep malformed or unverified operations for explicit review.
            }
        }
        return recovered
    }

    /** Report interrupted operations; leave every marker and payload intact for review. */
    fun inspect(filesDir: File): List<String> {
        val directory = File(filesDir, "offload-journal")
        if (!directory.isDirectory) return emptyList()
        return directory.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".json") }.map { marker ->
            try {
                require(marker.length() in 1L..16_384L)
                val json = JSONObject(marker.readText(Charsets.UTF_8))
                require(json.getInt("version") == 1)
                val id = json.getString("bookId")
                val name = json.getString("relativePath")
                require(id.isNotBlank() && name.isNotBlank() && File(name).name == name && name !in setOf(".", ".."))
                val root = File(filesDir, "originals").canonicalFile
                val file = File(root, name).canonicalFile
                require(file.parentFile == root)
                if (file.exists()) "Interrupted offload for $id: local original retained."
                else "Interrupted offload for $id: local original is absent; verify its cloud backup before relying on it."
            } catch (_: Exception) {
                "An interrupted offload journal could not be read; it was retained for review."
            }
        }
    }
}
