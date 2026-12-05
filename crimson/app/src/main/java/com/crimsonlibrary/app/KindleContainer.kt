package com.crimsonlibrary.app

import java.io.File
import java.io.RandomAccessFile

/** Bounded Palm database header inspection, not a KF8 decoder or a readability guarantee. */
object KindleContainer {
    enum class Generation { LEGACY, KF8, UNKNOWN }
    data class Capabilities(val generation: Generation, val version: Int, val compression: Int, val encrypted: Boolean)
    private const val MAX_FILE = 64L * 1024 * 1024
    fun inspect(file: File): Capabilities = RandomAccessFile(file, "r").use { input ->
        val length = input.length()
        require(length in 80..MAX_FILE) { "Kindle file exceeds supported size or is truncated" }
        input.seek(60)
        val signature = ByteArray(8); input.readFully(signature)
        require(signature.contentEquals("BOOKMOBI".toByteArray(Charsets.US_ASCII))) { "Not a Kindle MOBI container" }
        input.seek(76)
        val count = input.readUnsignedShort()
        val tableEnd = 78L + count.toLong() * 8
        require(count in 2..8192 && tableEnd <= length) { "Invalid Kindle record table" }
        val offsets = LongArray(count)
        input.seek(78)
        for (i in offsets.indices) {
            offsets[i] = input.readInt().toLong() and 0xffffffffL
            input.skipBytes(4)
            require(offsets[i] >= tableEnd && offsets[i] <= length && (i == 0 || offsets[i] >= offsets[i - 1])) { "Invalid Kindle record offsets" }
        }
        val headerLength = offsets[1] - offsets[0]
        require(headerLength >= 132) { "Truncated Kindle MOBI header" }
        input.seek(offsets[0])
        val compression = input.readUnsignedShort()
        input.seek(offsets[0] + 12)
        val encrypted = input.readUnsignedShort() != 0
        input.seek(offsets[0] + 16)
        val mobi = ByteArray(4); input.readFully(mobi)
        require(mobi.contentEquals("MOBI".toByteArray(Charsets.US_ASCII))) { "Kindle MOBI header missing" }
        val mobiLength = input.readInt().toLong() and 0xffffffffL
        require(mobiLength >= 116 && mobiLength <= headerLength - 16) { "Invalid Kindle MOBI header length" }
        input.seek(offsets[0] + 36)
        val version = input.readInt().toLong() and 0xffffffffL
        require(version <= Int.MAX_VALUE) { "Invalid Kindle version" }
        Capabilities(when (version) { in 1L..7L -> Generation.LEGACY; 8L -> Generation.KF8; else -> Generation.UNKNOWN }, version.toInt(), compression, encrypted)
    }
}
