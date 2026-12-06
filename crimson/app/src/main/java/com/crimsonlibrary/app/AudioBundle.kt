package com.crimsonlibrary.app

import android.content.Context
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** ZIP audio tracks remain inside their verified original; extracted tracks are a disposable cache. */
object AudioBundle {
    private const val MAX_ARCHIVE = 512L * 1024 * 1024
    private const val MAX_TOTAL = 768L * 1024 * 1024
    private const val MAX_TRACK = 256L * 1024 * 1024
    private const val MAX_TRACKS = 200
    private val extensions = setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "wav")
    data class Track(val title: String, val file: File)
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
    fun listNames(file: File): List<String> = ZipFile(file).use { zip ->
        zip.entries().asSequence().filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions }
            .map { it.name }.sortedWith(natural).map { it.substringAfterLast('/').substringBeforeLast('.').take(200) }.toList()
    }
    fun isAudioZip(file: File): Boolean = ZipFile(file).use { zip ->
        zip.entries().asSequence().any { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions }
    }
    /** Returns paths in a fresh directory; archive names never become filesystem paths. */
    fun extract(file: File, dest: File): List<Track> {
        require(file.length() in 1..MAX_ARCHIVE) { "Audiobook ZIP exceeds 512 MB" }
        check(!dest.exists() && dest.mkdirs()) { "Could not create audiobook cache" }
        try {
            return ZipFile(file).use { zip ->
                require(zip.size() in 1..MAX_TRACKS + 50) { "Too many ZIP entries" }
                val seen = mutableSetOf<String>(); var total = 0L
                val entries = zip.entries().asSequence().toList().onEach { entry ->
                    val name = entry.name; val parts = name.removeSuffix("/").split('/')
                    require(name.isNotBlank() && name.length <= 1024 && !name.startsWith('/') && !name.contains('\\') && parts.all { it.isNotEmpty() && it != "." && it != ".." && ':' !in it && it.none { c -> c.code < 32 } }) { "Unsafe audiobook ZIP path" }
                    require(seen.add(name.removeSuffix("/").lowercase(Locale.ROOT))) { "Duplicate audiobook ZIP path" }
                    require(entry.size >= 0 && entry.size <= MAX_TRACK && entry.method in listOf(0,8)) { "Invalid or oversized audiobook ZIP entry" }
                    total += entry.size; require(total <= MAX_TOTAL) { "Audiobook ZIP expands beyond limit" }
                }.filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions }
                    .sortedWith { a, b -> natural.compare(a.name, b.name) }
                require(entries.size in 1..MAX_TRACKS) { "Audiobook ZIP must contain 1–200 audio tracks" }
                entries.mapIndexed { index, entry ->
                    val ext = entry.name.substringAfterLast('.').lowercase(Locale.ROOT)
                    val output = File(dest, "%04d.%s".format(Locale.ROOT, index, ext))
                    val crc = CRC32(); var size = 0L
                    zip.getInputStream(entry).use { input -> output.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) { val n = input.read(buffer); if (n < 0) break; if (n == 0) continue; size += n; require(size <= entry.size && size <= MAX_TRACK) { "Track exceeds limit" }; crc.update(buffer, 0, n); out.write(buffer,0,n) }
                    } }
                    require(size == entry.size && crc.value == entry.crc) { "Corrupt audiobook ZIP track" }
                    AudioMetadata.validate(output)
                    val fallback = entry.name.substringAfterLast('/').substringBeforeLast('.').take(200)
                    val name = runCatching { AudioMetadata.title(output) }.getOrNull() ?: fallback
                    Track(name, output)
                }
            }
        } catch (e: Exception) { dest.deleteRecursively(); throw e }
    }
    fun prepare(context: Context, source: File, id: String): List<Track> {
        require(id.matches(Regex("[0-9a-fA-F-]{36}")))
        val root = File(context.cacheDir, "audiobooks").apply { mkdirs() }
        return extract(source, File(root, "$id-${UUID.randomUUID()}"))
    }
    fun validate(context: Context, file: File, id: String) {
        val tracks = prepare(context, file, id)
        tracks.firstOrNull()?.file?.parentFile?.deleteRecursively()
    }
}
