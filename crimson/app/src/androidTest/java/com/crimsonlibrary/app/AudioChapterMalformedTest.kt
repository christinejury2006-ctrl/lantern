package com.crimsonlibrary.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.DataOutputStream

@androidx.media3.common.util.UnstableApi
@RunWith(AndroidJUnit4::class)
class AudioChapterMalformedTest {
    @Test fun absentAndMalformedMetadataDoNotInventChapters() {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "chapter-malformed.bin")
        try {
            file.writeText("not chapter metadata"); assertTrue(AudioChapters.read(file).isEmpty())
            file.writeBytes(byteArrayOf(73,68,51,3,0,0,127,127,127,127)); assertTrue(AudioChapters.read(file).isEmpty())
            DataOutputStream(file.outputStream()).use { out -> out.writeInt(24); out.writeBytes("moov"); out.writeInt(16); out.writeBytes("udta"); out.writeInt(0x7fffffff); out.writeBytes("chpl") }
            assertTrue(AudioChapters.read(file).isEmpty())
        } finally { file.delete() }
    }
    @Test fun flacCommentsSortAndRejectBadOrDuplicateEntries() {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "chapter-comments.flac")
        val data = java.io.ByteArrayOutputStream()
        DataOutputStream(data).use { out ->
            fun le(v: Int) { repeat(4) { out.writeByte(v shr (it * 8)) } }
            fun text(s: String) { val b = s.toByteArray(Charsets.UTF_8); le(b.size); out.write(b) }
            text("fixture")
            val comments = listOf("CHAPTER002=00:00:04.000", "CHAPTER002NAME=Second", "CHAPTER001=00:00:00.000", "CHAPTER001NAME=First", "CHAPTER003=00:90:00.000", "CHAPTER004=00:00:05.000", "CHAPTER004=00:00:06.000", "CHAPTER005=00:00:04.000")
            le(comments.size); comments.forEach(::text)
        }
        try {
            DataOutputStream(file.outputStream()).use { out ->
                out.writeBytes("fLaC"); out.writeByte(0x84); val n = data.size(); out.writeByte(n shr 16); out.writeByte(n shr 8); out.writeByte(n); out.write(data.toByteArray())
            }
            assertEquals(listOf(AudioChapters.Chapter(0,"First"), AudioChapters.Chapter(4000,"Second")), AudioChapters.read(file))
        } finally { file.delete() }
    }
}
