package com.crimson.library

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.content.Intent
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.app.AlertDialog
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.room.Room
import com.crimson.library.data.BookmarkEntity
import com.crimson.library.data.LibraryDatabase
import com.crimson.library.data.ReadingPositionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

class HtmlReaderActivity : ComponentActivity() {
    companion object {
        const val EXTRA_EDITION_ID = "html_edition_id"
        const val EXTRA_FILE_PATH = "html_file_path"
        const val EXTRA_TITLE = "html_title"
        private const val READER_PREFS = "crimson-reader-settings"
    }

    private val database by lazy {
        Room.databaseBuilder(applicationContext, LibraryDatabase::class.java, "crimson-library.db")
            .addMigrations(
                LibraryDatabase.MIGRATION_1_2,
                LibraryDatabase.MIGRATION_2_3,
                LibraryDatabase.MIGRATION_3_4,
                LibraryDatabase.MIGRATION_4_5,
                LibraryDatabase.MIGRATION_5_6,
                LibraryDatabase.MIGRATION_6_7,
                LibraryDatabase.MIGRATION_7_8
            ).build()
    }
    private var webView: WebView? = null
    private var editionId: String = ""
    private var saveJob: Job? = null
    private var lastScrollY = 0
    private var lastProgress = 0f
    private val readerSettings by lazy { getSharedPreferences(READER_PREFS, MODE_PRIVATE) }
    private var sourceFile: File? = null
    private var documentTitle: String = "HTML document"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editionId = intent.getStringExtra(EXTRA_EDITION_ID) ?: run { finish(); return }
        val path = intent.getStringExtra(EXTRA_FILE_PATH) ?: run { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "HTML document"
        documentTitle = title
        val file = File(path)
        sourceFile = file
        if (!file.isFile || file.length() <= 0L) {
            android.widget.Toast.makeText(this, "The imported HTML file is missing or empty.", android.widget.Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val view = object : WebView(this) {
            override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
                super.onScrollChanged(l, t, oldl, oldt)
                lastScrollY = t.coerceAtLeast(0)
                val range = (computeVerticalScrollRange() - height).coerceAtLeast(1)
                lastProgress = (lastScrollY.toFloat() / range).coerceIn(0f, 1f)
                scheduleSave()
            }
        }
        webView = view
        view.setBackgroundColor(android.graphics.Color.rgb(242, 229, 205))
        view.settings.javaScriptEnabled = false
        view.settings.domStorageEnabled = false
        view.settings.allowFileAccess = true
        view.settings.allowFileAccessFromFileURLs = true
        view.settings.allowUniversalAccessFromFileURLs = false
        view.settings.allowContentAccess = false
        val allowedRoot = file.parentFile?.canonicalFile ?: file.canonicalFile
        view.settings.setSupportZoom(true)
        view.settings.builtInZoomControls = true
        view.settings.displayZoomControls = false
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return true
                if (uri.scheme == "about") return false
                if (uri.scheme != "file") return true
                return !isInsideAllowedRoot(uri.path, allowedRoot)
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val scheme = request?.url?.scheme?.lowercase()
                val uri = request?.url
                if (scheme == "http" || scheme == "https" || scheme == "javascript" ||
                    (scheme == "file" && !isInsideAllowedRoot(uri?.path, allowedRoot)) ||
                    (scheme != "file" && scheme != "about")) {
                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                view?.setBackgroundColor(android.graphics.Color.rgb(242, 229, 205))
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                lifecycleScope.launch {
                    val saved = withContext(Dispatchers.IO) { database.libraryDao().getPosition(editionId) }
                    val y = saved?.locator?.removePrefix("html:")?.toIntOrNull() ?: 0
                    view?.post { view.scrollTo(0, y.coerceAtLeast(0)) }
                }
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val saved = database.libraryDao().getPosition(editionId)
            lastScrollY = saved?.locator?.removePrefix("html:")?.toIntOrNull() ?: 0
            lastProgress = saved?.progress ?: 0f
        }
        loadStyledDocument(view, file)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(39, 23, 42))
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(12, 8, 12, 8)
            setBackgroundColor(Color.rgb(23, 19, 35))
        }
        fun action(label: String, onClick: () -> Unit) {
            toolbar.addView(TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.rgb(214, 154, 168))
                setPadding(10, 12, 10, 12)
                setOnClickListener { onClick() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        action("LIBRARY") { finish() }
        action("Aa") { showAppearance(view) }
        action("JOURNAL") { openJournal(lastScrollY) }
        action("＋ MARK") {
            val y = lastScrollY
            val percent = (lastProgress * 100).toInt()
            lifecycleScope.launch(Dispatchers.IO) {
                database.libraryDao().insertBookmark(
                    BookmarkEntity(UUID.randomUUID().toString(), editionId, "html:$y", "Position $percent%", System.currentTimeMillis())
                )
            }
            android.widget.Toast.makeText(this, "Bookmark saved", android.widget.Toast.LENGTH_SHORT).show()
        }
        action("MARKS") {
            lifecycleScope.launch {
                val marks = withContext(Dispatchers.IO) {
                    database.libraryDao().observeBookmarks(editionId).let { flow ->
                        flow.first()
                    }
                }
                if (marks.isEmpty()) {
                    AlertDialog.Builder(this@HtmlReaderActivity).setTitle("Your bookmarks")
                        .setMessage("No bookmarks in this edition yet.")
                        .setPositiveButton("Close", null).show()
                } else {
                    AlertDialog.Builder(this@HtmlReaderActivity)
                        .setTitle("Your bookmarks")
                        .setItems(marks.map { it.label }.toTypedArray()) { _, which ->
                            val y = marks[which].locator.removePrefix("html:").toIntOrNull() ?: 0
                            view.post { view.scrollTo(0, y.coerceAtLeast(0)) }
                        }.setNegativeButton("Close", null).show()
                }
            }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        this.title = title
    }



    private fun openJournal(scrollY: Int) {
        startActivity(Intent(this, ReadingJournalActivity::class.java).apply {
            putExtra(ReadingJournalActivity.EXTRA_EDITION_ID, editionId)
            putExtra(ReadingJournalActivity.EXTRA_TITLE, documentTitle)
            putExtra(ReadingJournalActivity.EXTRA_LOCATOR, "html:$scrollY")
            putExtra(ReadingJournalActivity.EXTRA_LOCATION_LABEL, "Around ${(lastProgress * 100).toInt()}%")
        })
    }

    private fun loadStyledDocument(view: WebView, file: File) {
        lifecycleScope.launch {
            val source = withContext(Dispatchers.IO) {
                require(file.length() <= 64L * 1024L * 1024L) { "This document is too large for the HTML reader." }
                file.readText(Charsets.UTF_8)
            }
            val theme = readerSettings.getString("theme", "Sepia") ?: "Sepia"
            val fontSize = readerSettings.getInt("fontSize", 18).coerceIn(14, 30)
            val spacing = readerSettings.getFloat("spacing", 1.65f).coerceIn(1.2f, 2.2f)
            val colors = when (theme) {
                "Dark" -> Triple("#171323", "#F2E5CD", "#D69AA8")
                "Light" -> Triple("#FAF8F3", "#29212B", "#64283F")
                else -> Triple("#F2E5CD", "#29212B", "#64283F")
            }
            val css = """
                <style id="crimson-reader-appearance">
                html,body{background:${colors.first}!important;color:${colors.second}!important;
                font-size:${fontSize}px!important;line-height:${spacing}!important}
                body{padding:22px 20px 48px!important}
                p,li,blockquote{line-height:${spacing}!important}
                h1,h2,h3,h4,h5,h6,a{color:${colors.third}!important}
                img,video{max-width:100%!important;height:auto}
                </style>
            """.trimIndent()
            val closingHead = Regex("(?i)</head\\s*>")
            val styled = if (closingHead.containsMatchIn(source)) {
                source.replaceFirst(closingHead, "$css</head>")
            } else {
                "<!doctype html><html><head><meta charset=\"utf-8\">$css</head><body>$source</body></html>"
            }
            view.loadDataWithBaseURL(file.parentFile?.toURI()?.toString(), styled, "text/html", "UTF-8", null)
        }
    }

    private fun showAppearance(view: WebView) {
        val themes = arrayOf("Warm parchment", "Light", "Dark")
        val current = readerSettings.getString("theme", "Sepia") ?: "Sepia"
        val selected = when (current) { "Light" -> 1; "Dark" -> 2; else -> 0 }
        AlertDialog.Builder(this)
            .setTitle("Reading appearance")
            .setSingleChoiceItems(themes, selected) { dialog, which ->
                val theme = when (which) { 1 -> "Light"; 2 -> "Dark"; else -> "Sepia" }
                readerSettings.edit().putString("theme", theme).apply()
                dialog.dismiss()
                sourceFile?.let { loadStyledDocument(view, it) }
            }
            .setNeutralButton("Smaller text") { _, _ ->
                readerSettings.edit().putInt("fontSize", (readerSettings.getInt("fontSize", 18) - 2).coerceAtLeast(14)).apply()
                sourceFile?.let { loadStyledDocument(view, it) }
            }
            .setPositiveButton("Larger text") { _, _ ->
                readerSettings.edit().putInt("fontSize", (readerSettings.getInt("fontSize", 18) + 2).coerceAtMost(30)).apply()
                sourceFile?.let { loadStyledDocument(view, it) }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun isInsideAllowedRoot(path: String?, root: File): Boolean {
        if (path.isNullOrBlank()) return false
        return runCatching {
            val candidate = File(path).canonicalFile
            candidate.path == root.path || candidate.path.startsWith(root.path + File.separator)
        }.getOrDefault(false)
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = lifecycleScope.launch {
            delay(450L)
            persistPosition()
        }
    }

    private suspend fun persistPosition() {
        val y = lastScrollY
        val progress = lastProgress
        withContext(Dispatchers.IO) {
            database.libraryDao().savePosition(
                ReadingPositionEntity(
                    id = editionId,
                    editionId = editionId,
                    locator = "html:$y",
                    progress = progress,
                    updatedAt = System.currentTimeMillis(),
                    revision = 1L
                )
            )
        }
    }

    override fun onDestroy() {
        saveJob?.cancel()
        val y = lastScrollY
        val progress = lastProgress
        if (editionId.isNotBlank()) {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    database.libraryDao().savePosition(
                        ReadingPositionEntity(editionId, editionId, "html:$y", progress, System.currentTimeMillis(), 1L)
                    )
                }
            }
        }
        webView?.apply {
            stopLoading()
            webChromeClient = null
            webViewClient = WebViewClient()
            destroy()
        }
        webView = null
        super.onDestroy()
    }
}
