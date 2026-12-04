package com.crimsonlibrary.app

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** Bounded plain-text decoding with BOM-aware UTF-16/UTF-8 and strict UTF-8 fallback. */
object TextDocument {
    const val MAX_BYTES = 32L * 1024 * 1024

    fun read(file: File): String {
        require(file.isFile && file.length() <= MAX_BYTES) { "Text file is missing or exceeds the 32 MiB reader limit" }
        val bytes = file.readBytes()
        require(bytes.isNotEmpty()) { "Text file is empty" }
        val decoded = when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                decode(bytes, 3, StandardCharsets.UTF_8)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                decode(bytes, 2, StandardCharsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                decode(bytes, 2, StandardCharsets.UTF_16BE)
            else -> try {
                decode(bytes, 0, StandardCharsets.UTF_8)
            } catch (_: CharacterCodingException) {
                // A common legacy Windows text encoding. Never silently replace malformed UTF-8.
                decode(bytes, 0, java.nio.charset.Charset.forName("windows-1252"))
            }
        }
        return decoded.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
    }

    private fun decode(bytes: ByteArray, offset: Int, charset: java.nio.charset.Charset): String =
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
            .toString()
}
