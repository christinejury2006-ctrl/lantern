package com.crimsonlibrary.app

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Properties

/** Completed copies only. Interrupted copies without a journal remain private and need user review. */
data class PendingImport(val id: String, val title: String, val format: String, val size: Long, val sha256: String, val sourceVerified: Boolean = false)
object ImportJournal {
    private val idPattern = Regex("[0-9a-fA-F-]{36}")
    fun path(root: File, id: String): File { require(idPattern.matches(id)); return File(root, ".$id.pending") }
    fun write(root: File, pending: PendingImport) {
        val destination = path(root, pending.id)
        val temp = File(root, ".${pending.id}.journal-tmp")
        val fields = Properties().apply {
            setProperty("id", pending.id); setProperty("title", pending.title)
            setProperty("format", pending.format); setProperty("size", pending.size.toString())
            setProperty("sha256", pending.sha256); setProperty("sourceVerified", pending.sourceVerified.toString())
        }
        FileOutputStream(temp).use { fields.store(it, "Crimson import recovery v1"); it.fd.sync() }
        check(temp.renameTo(destination)) { "Could not persist import journal" }
    }
    fun read(file: File): PendingImport {
        val p = Properties().apply { FileInputStream(file).use { load(it) } }
        val id = requireNotNull(p.getProperty("id")); require(idPattern.matches(id))
        require(file.name == ".$id.pending")
        val format = requireNotNull(p.getProperty("format")); require(format in listOf("TXT", "HTML", "PDF", "EPUB", "AUDIO", "DOCX", "HTML_BUNDLE", "MOBI", "AUDIO_BUNDLE"))
        val hash = requireNotNull(p.getProperty("sha256")); require(hash.matches(Regex("[0-9a-f]{64}")))
        val size = requireNotNull(p.getProperty("size")).toLong(); require(size in 1..(512L * 1024 * 1024))
        return PendingImport(id, requireNotNull(p.getProperty("title")), format, size, hash, p.getProperty("sourceVerified") == "true")
    }
    fun matches(file: File, expected: PendingImport): Boolean {
        if (!file.isFile || file.length() != expected.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; if (n > 0) digest.update(buffer, 0, n) }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return hash == expected.sha256
    }
}
