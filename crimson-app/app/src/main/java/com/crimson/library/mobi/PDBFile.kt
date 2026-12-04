package com.crimson.library.mobi

import android.os.ParcelFileDescriptor
import com.crimson.library.mobi.utils.readString
import com.crimson.library.mobi.utils.readUInt16
import com.crimson.library.mobi.utils.readUInt32
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

class PDBFile(private val pfd: ParcelFileDescriptor) {
    private val fc: FileChannel = FileInputStream(pfd.fileDescriptor).channel
    private val offsets: IntArray
    val name: String
    val type: String
    val creator: String
    val recordCount: Int
    private val fileSize: Long = fc.size()

    init {
        require(fileSize in 78L..(512L * 1024L * 1024L)) { "Invalid or oversized Palm database." }
        val header = ByteBuffer.allocate(78)
        readFully(header, 0L)
        header.flip()
        name = header.readString(0, 32)
        type = header.readString(60, 4)
        creator = header.readString(64, 4)
        recordCount = header.readUInt16(76)
        require(recordCount in 1..100_000) { "Invalid Palm database record count." }
        val tableBytes = recordCount.toLong() * 8L
        val firstRecordMinimum = 78L + tableBytes
        require(firstRecordMinimum <= fileSize) { "Truncated Palm database record table." }
        val table = ByteBuffer.allocate(tableBytes.toInt())
        readFully(table, 78L)
        table.flip()
        offsets = IntArray(recordCount) { index ->
            val offset = table.readUInt32(index * 8)
            require(offset.toLong() >= firstRecordMinimum && offset.toLong() < fileSize) {
                "Palm database contains an invalid record offset."
            }
            offset
        }
        for (index in 1 until offsets.size) {
            require(offsets[index] > offsets[index - 1]) { "Palm database record offsets are not ordered." }
        }
    }

    fun getRecordData(index: Int): ByteBuffer {
        if (index < 0 || index >= recordCount) {
            throw IndexOutOfBoundsException("Record index out of bounds")
        }
        val start = offsets[index].toLong()
        val end = offsets.getOrNull(index + 1)?.toLong() ?: fileSize
        val length = end - start
        require(length in 1L..(64L * 1024L * 1024L)) { "Palm database record has an invalid size." }
        val buffer = ByteBuffer.allocate(length.toInt())
        readFully(buffer, start)
        buffer.flip()
        return buffer
    }

    private fun readFully(buffer: ByteBuffer, start: Long) {
        var position = start
        while (buffer.hasRemaining()) {
            val count = fc.read(buffer, position)
            if (count < 0) throw IllegalArgumentException("Unexpected end of Palm database.")
            if (count == 0) continue
            position += count
        }
    }

    fun close() {
        fc.close()
        pfd.close()
    }
}
