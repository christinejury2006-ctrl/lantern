package com.crimsonlibrary.app.storage

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioCacheLookupTest {
    @get:Rule val temp = TemporaryFolder()
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun cachedAudioRequiresExactBookDigestAndSize() {
        val bytes = "audio test bytes".toByteArray()
        val sha = hash(bytes)
        val key = hash("book-1".toByteArray())
        val directory = File(temp.root, "cloud-payloads").apply { mkdirs() }
        val payload = File(directory, "$key.$sha.payload").apply { writeBytes(bytes) }
        assertEquals(payload.canonicalFile, cachedAudioFile(temp.root, "book-1", sha, bytes.size.toLong()))
        assertNull(cachedAudioFile(temp.root, "book-2", sha, bytes.size.toLong()))
        assertNull(cachedAudioFile(temp.root, "book-1", sha, bytes.size.toLong() + 1))
        payload.writeBytes("wrong test bytes".toByteArray())
        assertNull(cachedAudioFile(temp.root, "book-1", sha, bytes.size.toLong()))
        assertTrue(payload.exists())
    }
}
