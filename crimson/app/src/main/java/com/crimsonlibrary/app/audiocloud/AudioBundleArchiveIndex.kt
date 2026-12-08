package com.crimsonlibrary.app.audiocloud

import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipFile

/**
 * Portable track identity for a verified audiobook ZIP. This only indexes source bytes;
 * it does not upload, extract, play, or attest that audio codecs are supported.
 * Entry ordering intentionally matches AudioBundle.extract, so indices refer to the
 * same tracks as local playback. Archive paths are identities, never output paths.
 */
internal object AudioBundleArchiveIndex {
    private const val MAX_ARCHIVE = 512L * 1024 * 1024
    private const val MAX_TOTAL = 768L * 1024 * 1024
    private const val MAX_TRACK = 256L * 1024 * 1024
    private const val MAX_TRACKS = 200
    private val extensions = setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "wav")
    private val validDigest = Regex("(?i)^[a-f0-9]{64}$")

    data class Track(val index: Int, val entryName: String, val sizeBytes: Long, val sha256: String)
    data class Index(val archiveSha256: String, val archiveSizeBytes: Long, val tracks: List<Track>)

    /** Source must match the trusted catalogue digest both before and after indexing. */
    fun build(archive: File, expectedArchiveSha256: String): Index {
        require(expectedArchiveSha256.matches(validDigest)) { "A trusted archive SHA-256 is required." }
        require(archive.isFile && archive.length() in 1..MAX_ARCHIVE) { "Invalid audiobook archive size." }
        val size = archive.length()
        require(hashFile(archive).equals(expectedArchiveSha256, ignoreCase = true)) { "Audiobook archive checksum mismatch." }
        val tracks = ZipFile(archive).use { zip ->
            require(zip.size() in 1..MAX_TRACKS + 50) { "Too many audiobook ZIP entries." }
            var total = 0L
            val seen = mutableSetOf<String>()
            val entries = zip.entries().asSequence().toList().onEach { entry ->
                val name = entry.name
                val parts = name.removeSuffix("/").split('/')
                require(name.isNotBlank() && name.length <= 1024 && !name.startsWith('/') && !name.contains('\\') &&
                    parts.all { it.isNotEmpty() && it != "." && it != ".." && ':' !in it && it.none { c -> c.code < 32 } }) {
                    "Unsafe audiobook ZIP entry."
                }
                require(seen.add(name.removeSuffix("/").lowercase(Locale.ROOT))) { "Duplicate audiobook ZIP entry." }
                require(entry.size in 0..MAX_TRACK && entry.method in listOf(0, 8)) { "Invalid audiobook ZIP entry size or method." }
                total += entry.size
                require(total <= MAX_TOTAL) { "Audiobook ZIP expands beyond its limit." }
            }.filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions }
                .sortedWith { a, b -> natural.compare(a.name, b.name) }
            require(entries.size in 1..MAX_TRACKS) { "Audiobook ZIP must contain 1–200 audio tracks." }
            entries.mapIndexed { index, entry ->
                val digest = MessageDigest.getInstance("SHA-256")
                val crc = CRC32()
                var count = 0L
                zip.getInputStream(entry).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        require(n.toLong() <= entry.size - count) { "Audiobook track exceeds its declared size." }
                        count += n
                        digest.update(buffer, 0, n)
                        crc.update(buffer, 0, n)
                    }
                }
                require(count == entry.size && crc.value == entry.crc) { "Audiobook track is truncated or corrupt." }
                Track(index, entry.name, count, digest.digest().hex())
            }
        }
        require(archive.length() == size && hashFile(archive).equals(expectedArchiveSha256, ignoreCase = true)) {
            "Audiobook archive changed while indexing."
        }
        return Index(expectedArchiveSha256.lowercase(Locale.ROOT), size, tracks)
    }

    private fun hashFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var count = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (n == 0) continue
                require(n.toLong() <= MAX_ARCHIVE - count) { "Audiobook archive exceeds its limit." }
                count += n
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().hex()
    }

    private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

    // Kept equivalent to AudioBundle's track comparator until both paths can share a
    // reviewed implementation; archive order and extracted-file names are not stable IDs.
    private val natural = Comparator<String> { a, b ->
        val parts = Regex("\\d+|\\D+")
        val x = parts.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
        val y = parts.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
        var result = 0
        for (i in 0 until minOf(x.size, y.size)) {
            val l = x[i]; val r = y[i]
            result = if (l.first().isDigit() && r.first().isDigit()) {
                val nl = l.trimStart('0').ifEmpty { "0" }; val nr = r.trimStart('0').ifEmpty { "0" }
                (nl.length.compareTo(nr.length)).takeIf { it != 0 } ?: nl.compareTo(nr).takeIf { it != 0 } ?: l.length.compareTo(r.length)
            } else l.compareTo(r)
            if (result != 0) break
        }
        if (result != 0) result else a.compareTo(b, ignoreCase = true)
    }
}
