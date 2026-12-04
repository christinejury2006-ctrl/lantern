package com.crimson.library

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MobiReaderActivity : ComponentActivity() {
    companion object {
        const val EXTRA_EDITION_ID = "mobi_edition_id"
        const val EXTRA_FILE_PATH = "mobi_file_path"
        const val EXTRA_TITLE = "mobi_title"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val editionId = intent.getStringExtra(EXTRA_EDITION_ID) ?: run { finish(); return }
        val path = intent.getStringExtra(EXTRA_FILE_PATH) ?: run { finish(); return }
        val fallbackTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Kindle book"
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val directory = File(cacheDir, "mobi-reader").apply { mkdirs() }
                    val output = File(directory, "$editionId.html")
                    if (output.isFile && output.length() > 0L) {
                        fallbackTitle to output
                    } else {
                        val extracted = MobiDocumentExtractor.extract(File(path))
                        val temporary = File(directory, "$editionId.html.tmp")
                        temporary.writeText(extracted.html, Charsets.UTF_8)
                        check(temporary.renameTo(output)) { "Could not prepare this Kindle book for reading." }
                        extracted.title to output
                    }
                }
            }
            result.onSuccess { (title, output) ->
                startActivity(
                    android.content.Intent(this@MobiReaderActivity, HtmlReaderActivity::class.java)
                        .putExtra(HtmlReaderActivity.EXTRA_EDITION_ID, editionId)
                        .putExtra(HtmlReaderActivity.EXTRA_FILE_PATH, output.absolutePath)
                        .putExtra(HtmlReaderActivity.EXTRA_TITLE, title.ifBlank { fallbackTitle })
                )
                finish()
            }.onFailure { error ->
                android.widget.Toast.makeText(
                    this@MobiReaderActivity,
                    error.message ?: "Crimson could not read this Kindle book.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                finish()
            }
        }
    }
}
