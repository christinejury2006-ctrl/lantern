package com.crimsonlibrary.app

import org.jsoup.Jsoup
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** A retained ZIP is authoritative. Extract only validated regular files into a disposable private cache. */
object HtmlBundle {
    private const val ARCHIVE_LIMIT = 64L * 1024 * 1024
    private const val TOTAL_LIMIT = 128L * 1024 * 1024
    private const val FILE_LIMIT = 16L * 1024 * 1024
    private const val COUNT_LIMIT = 1024
    data class Info(val entry: String, val title: String?)
    private data class Entry(val name: String, val directory: Boolean, val size: Long, val crc: Long)
    private fun path(name: String, directory: Boolean): String {
        require(name.isNotEmpty() && name.length <= 1024 && !name.startsWith('/') && !name.contains('\\') && !name.contains('\u0000')) { "Unsafe ZIP path" }
        val trimmed = if (directory) name.removeSuffix("/") else name
        require(trimmed.isNotEmpty() && trimmed.split('/').all { it.isNotEmpty() && it != "." && it != ".." && ':' !in it && it.length <= 255 && it.none { c -> c.code < 32 } }) { "Unsafe ZIP path" }
        return trimmed
    }
    // ZipFile does not expose Unix external attributes. Inspect central directory to reject links and special files.
    private fun central(file: File): List<Entry> = RandomAccessFile(file, "r").use { f ->
        require(f.length() in 22..ARCHIVE_LIMIT) { "HTML ZIP exceeds archive limit" }
        val length = f.length(); val tailLength = minOf(length, 65557).toInt(); val tail = ByteArray(tailLength)
        f.seek(length - tailLength); f.readFully(tail)
        fun u16(b: ByteArray, i: Int): Int = (b[i].toInt() and 255) or ((b[i+1].toInt() and 255) shl 8)
        fun u32(b: ByteArray, i: Int): Long = u16(b, i).toLong() or (u16(b, i+2).toLong() shl 16)
        val eocd = (tail.size - 22 downTo 0).firstOrNull { u32(tail, it) == 0x06054b50L && it + 22 + u16(tail, it + 20) == tail.size } ?: error("Invalid ZIP directory")
        require(u16(tail,eocd+4) == 0 && u16(tail,eocd+6) == 0 && u16(tail,eocd+8) == u16(tail,eocd+10)) { "Multi-disk ZIP unsupported" }
        val count = u16(tail,eocd+10); val bytes = u32(tail,eocd+12); val start = u32(tail,eocd+16)
        require(count in 1..COUNT_LIMIT && start + bytes == length - tailLength + eocd && bytes <= ARCHIVE_LIMIT) { "Unsupported ZIP directory" }
        f.seek(start); val entries = ArrayList<Entry>(); val seen = HashSet<String>(); var total = 0L
        repeat(count) {
            val h = ByteArray(46); f.readFully(h); require(u32(h,0) == 0x02014b50L) { "Invalid ZIP entry" }
            val flags = u16(h,8); val method = u16(h,10); val crc = u32(h,16); val compressed = u32(h,20); val size = u32(h,24)
            val nameLen = u16(h,28); val extra = u16(h,30); val comment = u16(h,32); val madeBy = u16(h,4) shr 8
            val external = u32(h,38); val disk = u16(h,34)
            require(flags and 1 == 0 && method in listOf(0,8) && disk == 0 && size != 0xffffffffL && compressed != 0xffffffffL && nameLen in 1..1024) { "Encrypted or unsupported ZIP entry" }
            val raw = ByteArray(nameLen); f.readFully(raw)
            // Non-UTF-8 names are accepted only if ASCII; ambiguity is rejected.
            val name = if (flags and 0x800 != 0) Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString() else {
                require(raw.all { (it.toInt() and 255) < 128 }) { "Non-UTF-8 ZIP filename" }; raw.toString(Charsets.US_ASCII)
            }
            f.skipBytes(extra + comment)
            val directory = name.endsWith('/')
            val mode = (external shr 16).toInt(); val type = mode and 0xf000
            require(madeBy != 3 || type == 0 || type == if (directory) 0x4000 else 0x8000) { "ZIP links and special files are not allowed" }
            val safe = path(name, directory); require(seen.add(safe.lowercase(Locale.ROOT))) { "Duplicate ZIP path" }
            require(size <= FILE_LIMIT && (!directory || size == 0L)) { "ZIP file exceeds limit" }
            total += size; require(total <= TOTAL_LIMIT) { "ZIP extracted size exceeds limit" }
            entries += Entry(name, directory, size, crc)
        }
        require(f.filePointer == start + bytes) { "Invalid ZIP directory size" }
        // A file must never also be an ancestor directory.
        val files = entries.filterNot { it.directory }.map { it.name.lowercase(Locale.ROOT) }.toSet()
        entries.forEach { e -> val parts = e.name.removeSuffix("/").lowercase(Locale.ROOT).split('/'); for (i in 1 until parts.size) require(parts.take(i).joinToString("/") !in files) { "Conflicting ZIP paths" } }
        entries
    }
    fun inspect(file: File): Info {
        val entries = central(file)
        val html = entries.filter { !it.directory && (it.name.endsWith(".html", true) || it.name.endsWith(".htm", true)) }
        require(html.isNotEmpty()) { "ZIP has no HTML document" }
        val index = html.filter { it.name.substringAfterLast('/').equals("index.html", true) || it.name.substringAfterLast('/').equals("index.htm", true) }
        val chosen = when { html.size == 1 -> html.single(); index.size == 1 -> index.single(); else -> throw IllegalArgumentException("ZIP has multiple HTML documents; provide one unambiguous index.html") }
        ZipFile(file).use { zip ->
            require(zip.size() == entries.size) { "ZIP directory mismatch" }
            // Read every entry, enforcing size and CRC during validation, including resources.
            var title: String? = null
            entries.filterNot { it.directory }.forEach { e ->
                val ze = zip.getEntry(e.name) ?: error("ZIP entry missing")
                require(ze.size == e.size && ze.crc == e.crc) { "ZIP entry mismatch" }
                val crc = CRC32(); var read = 0L; val htmlBytes = if (e == chosen) java.io.ByteArrayOutputStream() else null
                zip.getInputStream(ze).use { input -> val buf = ByteArray(8192); while (true) { val n = input.read(buf); if (n < 0) break; if (n == 0) continue; read += n; require(read <= e.size && read <= FILE_LIMIT) { "ZIP entry exceeds declared size" }; crc.update(buf,0,n); htmlBytes?.write(buf,0,n) } }
                require(read == e.size && crc.value == e.crc) { "Corrupt ZIP entry" }
                if (htmlBytes != null) title = Jsoup.parse(htmlBytes.toString("UTF-8")).title().trim().take(500).takeIf { it.isNotEmpty() }
            }
            return Info(chosen.name, title)
        }
    }
    fun extract(file: File, target: File): Info {
        val info = inspect(file); val entries = central(file)
        check(!target.exists()) { "Extraction destination already exists" }; check(target.mkdirs())
        try {
            ZipFile(file).use { zip -> entries.forEach { e ->
                val dest = File(target, path(e.name, e.directory)); require(dest.canonicalPath.startsWith(target.canonicalPath + File.separator))
                if (e.directory) { check(dest.isDirectory || dest.mkdirs()) } else {
                    check(dest.parentFile!!.isDirectory || dest.parentFile!!.mkdirs())
                    val crc = CRC32(); var total = 0L
                    zip.getInputStream(zip.getEntry(e.name)).use { input -> dest.outputStream().use { output ->
                        val b = ByteArray(8192); while (true) { val n = input.read(b); if (n < 0) break; if (n == 0) continue; total += n; require(total <= e.size && total <= FILE_LIMIT); crc.update(b,0,n); output.write(b,0,n) }
                    } }
                    require(total == e.size && crc.value == e.crc) { "Corrupt ZIP entry" }
                }
            } }
            return info
        } catch (e: Exception) { target.deleteRecursively(); throw e }
    }
}
