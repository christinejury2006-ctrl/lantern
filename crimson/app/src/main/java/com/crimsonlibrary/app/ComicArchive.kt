package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipFile

data class ComicPageEntry(val name: String, val sizeBytes: Long)

object ComicArchive {
    const val CBZ = "COMIC_CBZ"
    const val CBR = "COMIC_CBR"
    private const val MAX_ENTRIES = 50000
    private const val MAX_PAGES = 20000
    private const val MAX_PAGE_BYTES = 96L * 1024L * 1024L
    private const val MAX_TOTAL_PAGE_BYTES = 2L * 1024L * 1024L * 1024L
    private const val MAX_PIXELS = 120_000_000L
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    fun isRarSignature(bytes: ByteArray): Boolean =
        bytes.size >= 7 && bytes[0] == 0x52.toByte() && bytes[1] == 0x61.toByte() &&
            bytes[2] == 0x72.toByte() && bytes[3] == 0x21.toByte() &&
            bytes[4] == 0x1A.toByte() && bytes[5] == 0x07.toByte() &&
            (bytes[6] == 0x00.toByte() || (bytes.size >= 8 && bytes[6] == 0x01.toByte() && bytes[7] == 0x00.toByte()))

    private fun safeName(raw: String): String? {
        val name = raw.replace('\\', '/')
        if (name.startsWith('/') || name.split('/').any { it == ".." }) return null
        return name
    }

    private fun isPage(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in imageExtensions

    private fun naturalCompare(left: String, right: String): Int {
        val a = Regex("\\d+|\\D+").findAll(left.lowercase()).map { it.value }.toList()
        val b = Regex("\\d+|\\D+").findAll(right.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(a.size, b.size)) {
            val x = a[i]; val y = b[i]
            val result = if (x.firstOrNull()?.isDigit() == true && y.firstOrNull()?.isDigit() == true) {
                val nx = x.trimStart('0').ifEmpty { "0" }
                val ny = y.trimStart('0').ifEmpty { "0" }
                if (nx.length != ny.length) nx.length.compareTo(ny.length) else nx.compareTo(ny)
            } else x.compareTo(y)
            if (result != 0) return result
        }
        return a.size.compareTo(b.size).takeIf { it != 0 } ?: left.compareTo(right, ignoreCase = true)
    }

    fun pages(file: File, format: String): List<ComicPageEntry> {
        val result = when (format) {
            CBZ -> ZipFile(file).use { zip ->
                require(zip.size() <= MAX_ENTRIES) { "Comic archive has too many entries" }
                val found = ArrayList<ComicPageEntry>()
                var total = 0L
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val safe = safeName(entry.name) ?: continue
                    if (!isPage(safe)) continue
                    require(entry.size in 1..MAX_PAGE_BYTES) { "Comic page has an unknown or excessive size: $safe" }
                    total = Math.addExact(total, entry.size)
                    require(total <= MAX_TOTAL_PAGE_BYTES) { "Comic pages exceed the 2 GiB safety limit" }
                    found += ComicPageEntry(safe, entry.size)
                    require(found.size <= MAX_PAGES) { "Comic archive has too many pages" }
                }
                found
            }
            CBR -> Archive(file).use { archive ->
                require(!archive.isEncrypted) { "Password-protected comic archives are not supported" }
                val found = ArrayList<ComicPageEntry>()
                var total = 0L
                while (true) {
                    val header = archive.nextFileHeader() ?: break
                    if (header.isDirectory) continue
                    val safe = safeName(header.fileName) ?: continue
                    if (!isPage(safe)) continue
                    require(!header.isEncrypted) { "Password-protected comic pages are not supported" }
                    require(!header.isSplitBefore && !header.isSplitAfter) { "Multi-volume comic archives are not supported yet" }
                    val size = header.fullUnpackSize
                    require(size in 1..MAX_PAGE_BYTES) { "Comic page has an unknown or excessive size: $safe" }
                    total = Math.addExact(total, size)
                    require(total <= MAX_TOTAL_PAGE_BYTES) { "Comic pages exceed the 2 GiB safety limit" }
                    found += ComicPageEntry(safe, size)
                    require(found.size <= MAX_PAGES) { "Comic archive has too many pages" }
                }
                found
            }
            else -> error("Unsupported comic archive")
        }
        require(result.isNotEmpty()) { "Comic archive contains no supported image pages" }
        return result.sortedWith { a, b -> naturalCompare(a.name, b.name) }
    }

    fun validate(file: File, format: String) { pages(file, format) }

    fun decodePage(file: File, format: String, page: ComicPageEntry, cacheDir: File, maxDimension: Int = 2400): Bitmap {
        val temp = File.createTempFile("crimson-comic-", ".page", cacheDir)
        try {
            when (format) {
                CBZ -> ZipFile(file).use { zip ->
                    val entry = zip.getEntry(page.name) ?: error("Comic page is missing")
                    require(entry.size == page.sizeBytes) { "Comic page changed during reading" }
                    zip.getInputStream(entry).use { copyBounded(it, temp, MAX_PAGE_BYTES) }
                }
                CBR -> Archive(file).use { archive ->
                    require(!archive.isEncrypted) { "Password-protected comic archives are not supported" }
                    var target: FileHeader? = null
                    while (true) {
                        val header = archive.nextFileHeader() ?: break
                        if (header.isDirectory || safeName(header.fileName) != page.name) continue
                        require(!header.isEncrypted && !header.isSplitBefore && !header.isSplitAfter) {
                            "Encrypted or multi-volume comic pages are not supported"
                        }
                        require(header.fullUnpackSize == page.sizeBytes) { "Comic page changed during reading" }
                        target = header
                        break
                    }
                    val selected = target ?: error("Comic page could not be extracted")
                    if (selected.isSolid) {
                        // Solid RAR entries depend on earlier entries. Replay them to a discard
                        // sink so the decoder reaches the correct dictionary state without
                        // unpacking the entire book to storage.
                        Archive(file).use { replay ->
                            var total = 0L
                            while (true) {
                                val header = replay.nextFileHeader() ?: break
                                if (header.isDirectory) continue
                                if (safeName(header.fileName) == page.name) {
                                    require(!header.isEncrypted && !header.isSplitBefore && !header.isSplitAfter)
                                    replay.getInputStream(header).use { copyBounded(it, temp, MAX_PAGE_BYTES) }
                                    break
                                }
                                require(!header.isEncrypted) { "Encrypted entries in solid comic archives are not supported" }
                                total = Math.addExact(total, header.fullUnpackSize)
                                require(total <= MAX_TOTAL_PAGE_BYTES) { "Solid comic archive exceeds the 2 GiB replay limit" }
                                replay.extractFile(header, DiscardOutputStream)
                            }
                        }
                    } else {
                        archive.getInputStream(selected).use { copyBounded(it, temp, MAX_PAGE_BYTES) }
                    }
                }
                else -> error("Unsupported comic archive")
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.absolutePath, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Comic page is not a supported image" }
            require(bounds.outWidth.toLong() * bounds.outHeight <= MAX_PIXELS) { "Comic page dimensions are too large" }
            var sample = 1
            while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) sample *= 2
            return BitmapFactory.decodeFile(temp.absolutePath, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }) ?: error("Comic page could not be decoded")
        } finally {
            temp.delete()
        }
    }

    private object DiscardOutputStream : OutputStream() {
        override fun write(value: Int) = Unit
        override fun write(buffer: ByteArray, offset: Int, length: Int) = Unit
    }

    private fun copyBounded(input: InputStream, target: File, limit: Long) {
        target.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                total = Math.addExact(total, read.toLong())
                require(total <= limit) { "Comic page exceeds the extraction limit" }
                output.write(buffer, 0, read)
            }
            output.fd.sync()
        }
    }
}
