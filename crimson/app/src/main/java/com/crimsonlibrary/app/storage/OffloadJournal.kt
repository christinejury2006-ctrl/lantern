package com.crimsonlibrary.app.storage

import java.io.File
import java.util.UUID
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

    /** Clear only markers whose original still exists with the exact recorded digest.
     * Missing, malformed or changed originals and their markers are never modified. */
    fun recoverRetained(filesDir: File): Int {
        val directory = File(filesDir, "offload-journal")
        if (!directory.isDirectory) return 0
        val root = File(filesDir, "originals").canonicalFile
        return directory.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".json") }.count { marker ->
            try {
                require(marker.length() in 1L..16_384L)
                val json = JSONObject(marker.readText(Charsets.UTF_8))
                require(json.getInt("version") == 1 && json.getString("bookId").isNotBlank() && json.getString("remoteObjectId").isNotBlank())
                val name = json.getString("relativePath")
                val expected = json.getString("sha256")
                require(name.isNotBlank() && File(name).name == name && name !in setOf(".", "..") && expected.matches(Regex("(?i)^[a-f0-9]{64}$")))
                val original = File(root, name).canonicalFile
                require(original.parentFile == root && original.isFile)
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                original.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) { val n = input.read(buffer); if (n < 0) break; if (n > 0) digest.update(buffer, 0, n) }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                actual.equals(expected, true) && marker.delete()
            } catch (_: Exception) { false }
        }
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
