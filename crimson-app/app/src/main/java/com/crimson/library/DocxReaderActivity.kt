package com.crimson.library

import android.content.Intent
import android.os.Bundle
import android.util.Base64
import android.util.Xml
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipFile

class DocxReaderActivity : ComponentActivity() {
    companion object {
        const val EXTRA_EDITION_ID = "docx_edition_id"
        const val EXTRA_FILE_PATH = "docx_file_path"
        const val EXTRA_TITLE = "docx_title"
        private const val WORD_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
        private const val MAX_TOTAL_IMAGE_BYTES = 24 * 1024 * 1024
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val editionId = intent.getStringExtra(EXTRA_EDITION_ID) ?: run { finish(); return }
        val path = intent.getStringExtra(EXTRA_FILE_PATH) ?: run { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Word document"
        val source = File(path)
        if (!source.isFile || source.length() <= 0L) {
            android.widget.Toast.makeText(this, "The imported DOCX file is missing or empty.", android.widget.Toast.LENGTH_LONG).show()
            finish()
            return
        }
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val html = renderDocx(source)
                    val directory = File(cacheDir, "docx-reader").apply { mkdirs() }
                    val output = File(directory, "$editionId.html")
                    val temporary = File(directory, "$editionId.html.tmp")
                    temporary.writeText(html, Charsets.UTF_8)
                    check(temporary.renameTo(output)) { "Could not prepare the document for reading." }
                    output
                }
            }
            result.onSuccess { output ->
                startActivity(Intent(this@DocxReaderActivity, HtmlReaderActivity::class.java)
                    .putExtra(HtmlReaderActivity.EXTRA_EDITION_ID, editionId)
                    .putExtra(HtmlReaderActivity.EXTRA_FILE_PATH, output.absolutePath)
                    .putExtra(HtmlReaderActivity.EXTRA_TITLE, title))
                finish()
            }.onFailure { error ->
                android.widget.Toast.makeText(this@DocxReaderActivity, error.message ?: "Could not open this DOCX document.", android.widget.Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun renderDocx(file: File): String {
        require(file.length() <= 100L * 1024L * 1024L) { "This Word document is larger than Crimson can safely open." }
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().toList()
            require(entries.size <= 20_000) { "This Word document contains too many internal files." }
            require(entries.sumOf { it.size.coerceAtLeast(0L) } <= 128L * 1024L * 1024L) {
                "This Word document expands beyond Crimson's safe reading limit."
            }
            val document = zip.getEntry("word/document.xml")
                ?: error("This file does not contain a valid Word document body.")
            require(document.size in 1..(32L * 1024L * 1024L)) { "The Word document body is empty or too large." }
            val imageData = readEmbeddedImages(zip)
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                setInput(zip.getInputStream(document), "UTF-8")
            }
            val body = StringBuilder()
            var event = parser.eventType
            var inParagraph = false
            var paragraphOpened = false
            var inTable = false
            var inRow = false
            var inCell = false
            var paragraphTag = "p"
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "p" -> {
                            inParagraph = true
                            paragraphOpened = false
                            paragraphTag = "p"
                        }
                        "pStyle" -> {
                            val style = parser.getAttributeValue(WORD_NS, "val").orEmpty()
                            val heading = Regex("(?i)^heading\\s*([1-6])$").matchEntire(style)
                            paragraphTag = when {
                                style.equals("Title", true) -> "h1"
                                style.equals("Subtitle", true) -> "h2"
                                heading != null -> "h${heading.groupValues[1]}"
                                else -> "p"
                            }
                            openParagraphIfNeeded(body, inParagraph, paragraphOpened, paragraphTag).also {
                                if (inParagraph && !paragraphOpened) paragraphOpened = true
                            }
                        }
                        "jc" -> if (inParagraph) {
                            val alignment = parser.getAttributeValue(WORD_NS, "val")
                            val css = when (alignment) {
                                "center" -> "center"
                                "right", "end" -> "right"
                                "both", "distribute" -> "justify"
                                else -> null
                            }
                            if (css != null) {
                                openParagraphIfNeeded(body, inParagraph, paragraphOpened, paragraphTag)
                                paragraphOpened = true
                                body.insert(body.lastIndexOf(">"), " style='text-align:$css'")
                            }
                        }
                        "tbl" -> { inTable = true; body.append("<table>") }
                        "tr" -> if (inTable) { inRow = true; body.append("<tr>") }
                        "tc" -> if (inRow) { inCell = true; body.append("<td>") }
                        "r" -> if (inParagraph && !paragraphOpened) {
                            openParagraphIfNeeded(body, true, false, paragraphTag)
                            paragraphOpened = true
                        }
                        "b" -> if (isEnabled(parser)) body.append("<strong>")
                        "i" -> if (isEnabled(parser)) body.append("<em>")
                        "u" -> if (parser.getAttributeValue(WORD_NS, "val") != "none") body.append("<span style='text-decoration:underline'>")
                        "br" -> body.append("<br>")
                        "tab" -> body.append("&nbsp;&nbsp;&nbsp;&nbsp;")
                        "t" -> {
                            if (inParagraph && !paragraphOpened) {
                                openParagraphIfNeeded(body, true, false, paragraphTag)
                                paragraphOpened = true
                            }
                            body.append(escapeHtml(parser.nextText()))
                        }
                        "blip" -> {
                            val id = parser.getAttributeValue(REL_NS, "embed")
                            val data = imageData[id]
                            if (data != null) body.append("<img src='").append(data).append("' alt='Document image'>")
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "b" -> if (isEnabled(parser)) body.append("</strong>")
                        "i" -> if (isEnabled(parser)) body.append("</em>")
                        "u" -> if (parser.getAttributeValue(WORD_NS, "val") != "none") body.append("</span>")
                        "p" -> {
                            if (inParagraph) {
                                if (!paragraphOpened) openParagraphIfNeeded(body, true, false, paragraphTag)
                                body.append("</").append(paragraphTag).append(">")
                            }
                            inParagraph = false
                            paragraphOpened = false
                        }
                        "tc" -> if (inCell) { body.append("</td>"); inCell = false }
                        "tr" -> if (inRow) { body.append("</tr>"); inRow = false }
                        "tbl" -> if (inTable) { body.append("</table>"); inTable = false }
                    }
                }
                event = parser.next()
            }
            val rendered = body.toString()
            if (rendered.isBlank()) error("This DOCX document contains no readable text.")
            return """
                <!doctype html><html><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <style>
                body{font-family:Georgia,serif;color:#29212b;background:#f2e5cd;line-height:1.8;
                     padding:22px 20px 48px;font-size:18px}
                p{margin:0 0 1.05em;text-indent:0}
                h1{font-size:2em;line-height:1.2;margin:1.3em 0 .65em;color:#64283f}
                h2{font-size:1.55em;line-height:1.3;margin:1.2em 0 .6em;color:#64283f}
                h3,h4,h5,h6{line-height:1.35;margin:1.1em 0 .55em;color:#64283f}
                table{border-collapse:collapse;width:100%;margin:1em 0}
                td{border:1px solid #b9a88d;padding:8px;vertical-align:top}
                strong{font-weight:700} em{font-style:italic}
                img{max-width:100%;height:auto;display:block;margin:1em auto}
                </style></head><body>$rendered</body></html>
            """.trimIndent()
        }
    }

    private fun openParagraphIfNeeded(body: StringBuilder, inParagraph: Boolean, opened: Boolean, tag: String) {
        if (inParagraph && !opened) body.append("<").append(tag).append(">")
    }

    private fun isEnabled(parser: XmlPullParser): Boolean {
        val value = parser.getAttributeValue(WORD_NS, "val")
        return value != "0" && value != "false" && value != "off"
    }

    private fun readEmbeddedImages(zip: ZipFile): Map<String, String> {
        val rels = zip.getEntry("word/_rels/document.xml.rels") ?: return emptyMap()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(zip.getInputStream(rels), "UTF-8")
        }
        val relationships = linkedMapOf<String, String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val type = parser.getAttributeValue(null, "Type").orEmpty()
                val target = parser.getAttributeValue(null, "Target").orEmpty()
                if (!id.isNullOrBlank() && type.endsWith("/image") && target.isNotBlank()) {
                    val normalized = java.net.URI("file:///word/").resolve(target).normalize().path.removePrefix("/")
                    if (normalized.startsWith("word/media/") && !normalized.contains("/../")) {
                        relationships[id] = normalized
                    }
                }
            }
            event = parser.next()
        }
        var total = 0L
        val result = linkedMapOf<String, String>()
        for ((id, path) in relationships) {
            val entry = zip.getEntry(path) ?: continue
            if (entry.size !in 1..MAX_IMAGE_BYTES.toLong()) continue
            total += entry.size
            if (total > MAX_TOTAL_IMAGE_BYTES) break
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.size > MAX_IMAGE_BYTES) continue
            val mime = when (path.substringAfterLast('.', "").lowercase()) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "bmp" -> "image/bmp"
                else -> continue
            }
            result[id] = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
        return result
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
