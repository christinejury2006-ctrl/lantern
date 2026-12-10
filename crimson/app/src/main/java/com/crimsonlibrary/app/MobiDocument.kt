package com.crimsonlibrary.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset

/** Limited, bounded KF7/PalmDOC reader. KF8, encryption and HUFF/CDIC are explicitly rejected. */
object MobiDocument {
    private const val MAX_FILE = 64 * 1024 * 1024
    private const val MAX_TEXT = 16 * 1024 * 1024
    private const val MAX_RECORD = 256 * 1024
    private fun u16(b: ByteArray, p: Int): Int { require(p >= 0 && p + 2 <= b.size) { "Truncated MOBI header" }; return ((b[p].toInt() and 255) shl 8) or (b[p+1].toInt() and 255) }
    private fun u32(b: ByteArray, p: Int): Long = (u16(b,p).toLong() shl 16) or u16(b,p+2).toLong()
    private fun number(b: ByteArray, p: Int, limit: Int): Int { val v = u32(b,p); require(v <= limit) { "MOBI header value exceeds limit" }; return v.toInt() }
    private fun trailerSize(b: ByteArray, flags: Int): Int {
        var end = b.size
        for (bit in 15 downTo 1) if (flags and (1 shl bit) != 0) {
            var value = 0; var shift = 0; var count = 0; var stop = false
            while (count < 4 && end > 0) { val v = b[--end].toInt() and 255; value = value or ((v and 127) shl shift); shift += 7; count++; if (v and 128 != 0) { stop = true; break } }
            require(stop && value >= count && value - count <= end) { "Invalid MOBI trailer" }
            end -= value - count
        }
        if (flags and 1 != 0) { require(end > 0); val size = (b[end-1].toInt() and 3) + 1; require(size <= end); end -= size }
        return b.size - end
    }
    private fun decompress(data: ByteArray, length: Int): ByteArray {
        val out = ByteArray(MAX_RECORD); var count = 0; var i = 0
        fun add(value: Int) { require(count < out.size) { "MOBI text record exceeds limit" }; out[count++] = value.toByte() }
        while (i < length) {
            val v = data[i++].toInt() and 255
            when {
                v == 0 -> add(0)
                v in 1..8 -> { require(i + v <= length) { "Truncated MOBI literal" }; repeat(v) { add(data[i++].toInt() and 255) } }
                v < 0x80 -> add(v)
                v < 0xc0 -> {
                    require(i < length) { "Truncated MOBI back-reference" }
                    val word = (v shl 8) or (data[i++].toInt() and 255); val distance = (word shr 3) and 0x7ff; val n = (word and 7) + 3
                    require(distance in 1..count) { "Invalid MOBI back-reference" }; repeat(n) { add(out[count-distance].toInt() and 255) }
                }
                else -> { add(32); add(v xor 0x80) }
            }
        }
        return out.copyOf(count)
    }
    fun read(file: File): MobiBookDocument.Document {
        require(file.length() in 80..MAX_FILE.toLong()) { "MOBI file exceeds supported size or is truncated" }
        val data = file.readBytes(); require(data.size.toLong() == file.length()) { "MOBI file changed while reading" }
        require(String(data,60,8,Charsets.ISO_8859_1) == "BOOKMOBI") { "Not a supported MOBI document" }
        val count = u16(data,76); require(count in 2..8192 && 78 + count * 8 <= data.size) { "Invalid MOBI record table" }
        val offsets = IntArray(count + 1); repeat(count) { offsets[it] = number(data,78 + it * 8,data.size); require(offsets[it] >= 78 + count * 8 && (it == 0 || offsets[it] >= offsets[it-1])) { "Invalid MOBI record offsets" } }; offsets[count] = data.size
        fun record(i: Int): ByteArray { require(i in 0 until count); return data.copyOfRange(offsets[i],offsets[i+1]) }
        val h = record(0); require(h.size >= 132 && String(h,16,4,Charsets.US_ASCII) == "MOBI") { "MOBI header missing" }
        val compression = u16(h,0); val textLength = number(h,4,MAX_TEXT); val textCount = u16(h,8)
        require(u16(h,12) == 0) { "Encrypted or DRM-protected MOBI is not supported" }
        require(compression in listOf(1,2)) { "MOBI compression is not supported (HUFF/CDIC)" }
        val hlen = number(h,20,h.size-16); require(hlen >= 116 && 16 + hlen <= h.size) { "Invalid MOBI header length" }
        val version = number(h,36,1000); require(version in 1..7) { "KF8/AZW3 is not yet supported" }
        val encoding = when (u32(h,28)) { 1252L -> Charset.forName("windows-1252"); 65001L -> Charsets.UTF_8; else -> throw IllegalArgumentException("Unsupported MOBI character encoding") }
        require(textCount in 1 until count && textLength > 0) { "MOBI text is missing" }
        val extra = if (hlen >= 228 && h.size >= 244) u16(h,242) else 0
        val text = ByteArrayOutputStream()
        for (i in 1..textCount) {
            val rec = record(i); val n = rec.size - trailerSize(rec,extra)
            val out = if (compression == 1) rec.copyOf(n) else decompress(rec,n)
            require(text.size().toLong() + out.size <= MAX_TEXT) { "MOBI text exceeds limit" }; text.write(out)
        }
        val raw = text.toByteArray(); require(raw.size >= textLength) { "MOBI text is truncated" }
        val markup = String(raw,0,textLength,encoding)
        val parsed = Jsoup.parse(markup)
        parsed.select("script,style,iframe,object,embed,form").remove()
        val imageStart = u32(h,108).takeIf { it < count }?.toInt()
        val images = mutableMapOf<String,ByteArray>(); var imageBytes = 0L
        parsed.select("img[recindex]").forEach { img ->
            val recIndex = img.attr("recindex").toIntOrNull()
            if (recIndex != null && recIndex > 0 && imageStart != null) {
                val index = imageStart.toLong() + recIndex - 1
                if (index in 0 until count.toLong()) {
                    val size = offsets[index.toInt()+1] - offsets[index.toInt()]
                    if (size in 1..(8*1024*1024) && imageBytes + size <= 32L*1024*1024) {
                        val bytes = record(index.toInt()); val valid = bytes.size >= 3 && ((bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte()) || (bytes.size >= 8 && bytes[0] == 0x89.toByte() && String(bytes,1,3,Charsets.US_ASCII) == "PNG") || String(bytes,0,3,Charsets.US_ASCII) == "GIF")
                        if (valid) { val id = "mobi-$index"; images[id] = bytes; imageBytes += size; img.attr("data-crimson-image",id) }
                    }
                }
            }
        }
        val paragraphs = mutableListOf<MobiBookDocument.Paragraph>()
        val anchors = mutableMapOf<String, Int>()
        fun paragraph(element: Element) {
            val runs = mutableListOf<MobiBookDocument.Run>()
            fun visit(node: Node, bold: Boolean, italic: Boolean, underline: Boolean, href: String?, depth: Int) {
                require(depth <= 128) { "MOBI markup is too deeply nested" }
                if (node is TextNode) { val value = node.wholeText; if (value.isNotEmpty()) runs += MobiBookDocument.Run(value,bold,italic,underline,link=href); return }
                if (node !is Element) return
                val tag = node.normalName(); if (tag == "br") { runs += MobiBookDocument.Run("\n",bold,italic,underline,link=href); return }
                val link = if (tag == "a") node.attr("href").takeIf {
                    (it.startsWith("#") && it.length in 2..257 && it.drop(1).none { c -> c.isISOControl() }) || SafeExternalLink.isAllowed(it)
                } else href
                node.childNodes().forEach { visit(it, bold || tag in listOf("b","strong"), italic || tag in listOf("i","em"), underline || tag == "u", link, depth + 1) }
            }
            visit(element,false,false,false,null,0)
            val str = runs.joinToString("") { it.text }.trim()
            val refs = element.select("img[data-crimson-image]").map { it.attr("data-crimson-image") } + listOfNotNull(element.takeIf { it.normalName() == "img" }?.attr("data-crimson-image")?.takeIf { it.isNotEmpty() })
            if (str.isBlank() && refs.isEmpty()) return
            require(paragraphs.size < 50000) { "MOBI contains too many paragraphs" }
            val tag = element.normalName(); val heading = if (tag.matches(Regex("h[1-6]"))) tag.substring(1).toInt() else 0
            val paragraphIndex = paragraphs.size
            (listOf(element) + element.select("[id], a[name]")).forEach { target ->
                listOf(target.id(), if (target.normalName() == "a") target.attr("name") else "").forEach { name ->
                    if (name.isNotBlank() && name.length <= 256) anchors.putIfAbsent(name, paragraphIndex)
                }
            }
            paragraphs += MobiBookDocument.Paragraph(str,heading,if (tag == "li") 0 else null,if (tag == "li") "•" else null,runs,images=refs)
        }
        fun walk(node: Element, depth: Int) {
            require(depth <= 128) { "MOBI markup is too deeply nested" }
            node.children().forEach { child ->
                if (child.normalName() in setOf("p","h1","h2","h3","h4","h5","h6","li","pre","blockquote","img")) paragraph(child)
                else if (child.children().isEmpty()) { if (child.text().isNotBlank()) paragraph(child) } else walk(child, depth + 1)
            }
        }
        walk(parsed.body(), 0); if (paragraphs.isEmpty() && parsed.body().text().isNotBlank()) paragraph(parsed.body())
        require(paragraphs.isNotEmpty()) { "MOBI has no readable content" }
        val titleOffset = number(h,84,h.size); val titleLength = number(h,88,5000)
        val title = if (titleOffset.toLong()+titleLength <= h.size) String(h,titleOffset,titleLength,encoding).trim().take(500).takeIf { it.isNotEmpty() } else null
        var author: String? = null
        val exth = 16 + hlen
        if ((u32(h,128) and 0x40L) != 0L) {
            require(exth + 12 <= h.size && String(h,exth,4,Charsets.US_ASCII) == "EXTH") { "Invalid MOBI metadata" }
            val length = number(h,exth+4,h.size-exth); require(length >= 12) { "Invalid MOBI metadata length" }
            val end = exth + length; val fields = number(h,exth+8,4096); var cursor = exth+12
            repeat(fields) {
                require(cursor + 8 <= end) { "Truncated MOBI metadata" }
                val type = u32(h,cursor); val size = number(h,cursor+4,end-cursor)
                require(size >= 8 && cursor + size <= end) { "Invalid MOBI metadata field" }
                if (type == 100L && author == null) author = String(h,cursor+8,size-8,encoding).trim().take(500).takeIf { it.isNotEmpty() }
                cursor += size
            }
        }
        return MobiBookDocument.Document(paragraphs,title,author,images=images,anchors=anchors)
    }
}
