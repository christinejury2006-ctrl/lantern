package com.crimson.library

import android.content.Intent
import android.os.Bundle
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
            require(entries.sumOf { it.size.coerceAtLeast(0L) } <= 128L * 1024L * 1024L) { "This Word document expands beyond Crimson's safe reading limit." }
            val document = zip.getEntry("word/document.xml")
                ?: error("This file does not contain a valid Word document body.")
            require(document.size in 1..(32L * 1024L * 1024L)) { "The Word document body is empty or too large." }
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                setInput(zip.getInputStream(document), "UTF-8")
            }
            val body = StringBuilder()
            var event = parser.eventType
            var inParagraph = false
            var inTable = false
            var inRow = false
            var inCell = false
            var paragraphStyle: String? = null
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "p" -> {
                            inParagraph = true
                            paragraphStyle = null
                            body.append("<p>")
                        }
                        "pStyle" -> paragraphStyle = parser.getAttributeValue(
                            "http://schemas.openxmlformats.org/wordprocessingml/2006/main", "val"
                        )
                        "tbl" -> { inTable = true; body.append("<table>") }
                        "tr" -> if (inTable) { inRow = true; body.append("<tr>") }
                        "tc" -> if (inRow) { inCell = true; body.append("<td>") }
                        "b" -> body.append("<strong>")
                        "i" -> body.append("<em>")
                        "u" -> body.append("<span style='text-decoration:underline'>")
                        "br" -> body.append("<br>")
                        "tab" -> body.append("&nbsp;&nbsp;&nbsp;&nbsp;")
                        "t" -> body.append(escapeHtml(parser.nextText()))
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "b" -> body.append("</strong>")
                        "i" -> body.append("</em>")
                        "u" -> body.append("</span>")
                        "p" -> {
                            if (inParagraph) body.append("</p>")
                            inParagraph = false
                            paragraphStyle = null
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
                table{border-collapse:collapse;width:100%;margin:1em 0}
                td{border:1px solid #b9a88d;padding:8px;vertical-align:top}
                strong{font-weight:700} em{font-style:italic}
                img{max-width:100%;height:auto}
                </style></head><body>$rendered</body></html>
            """.trimIndent()
        }
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
