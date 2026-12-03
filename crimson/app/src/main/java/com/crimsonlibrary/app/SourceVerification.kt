package com.crimsonlibrary.app

import java.io.InputStream
import java.io.OutputStream

/** Two independent reads can detect changes but cannot prove the provider's source is complete. */
object SourceVerification {
    private object Discard : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }
    fun verify(expectedBefore: Long?, expectedAfter: Long?, copy: ImportBytes.Result,
               secondRead: InputStream, limit: Long): ImportBytes.Result {
        return secondRead.use { input ->
            require(expectedBefore != null && expectedBefore > 0) { "Source size unavailable; cannot verify import" }
            require(expectedAfter == expectedBefore) { "Source size changed or became unavailable" }
            require(copy.size == expectedBefore) { "Copied byte count does not match source size" }
            val second = ImportBytes.copy(input, Discard, limit)
            require(second.size == expectedBefore && second.sha256 == copy.sha256) {
                "Source content changed or was not readable consistently"
            }
            second
        }
    }
}
