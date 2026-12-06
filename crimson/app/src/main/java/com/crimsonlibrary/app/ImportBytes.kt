package com.crimsonlibrary.app

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Streams the entire selected source through a fixed buffer. Ownership/cleanup stay with caller. */
class ImportLimitExceededException(val maxBytes: Long) :
    IllegalArgumentException("File exceeds the local import limit of $maxBytes bytes")

object ImportBytes {
    data class Result(val size: Long, val sha256: String)
    fun copy(input: InputStream, output: OutputStream, maxBytes: Long): Result {
        require(maxBytes > 0)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var size = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            if (count.toLong() > maxBytes - size) throw ImportLimitExceededException(maxBytes)
            size += count
            digest.update(buffer, 0, count)
            output.write(buffer, 0, count)
        }
        require(size > 0) { "File is empty" }
        return Result(size, digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) })
    }
}
