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
}
