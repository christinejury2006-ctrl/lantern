package com.crimson.library

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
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
    }

    private val database by lazy {
        Room.databaseBuilder(applicationContext, LibraryDatabase::class.java, "crimson-library.db")
            .addMigrations(
                LibraryDatabase.MIGRATION_1_2,
                LibraryDatabase.MIGRATION_2_3,
                LibraryDatabase.MIGRATION_3_4,
                LibraryDatabase.MIGRATION_4_5,
                LibraryDatabase.MIGRATION_5_6,
                LibraryDatabase.MIGRATION_6_7
            ).build()
    }
    private var webView: WebView? = null
    private var editionId: String = ""
    private var saveJob: Job? = null
    private var lastScrollY = 0
    private var lastProgress = 0f

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editionId = intent.getStringExtra(EXTRA_EDITION_ID) ?: run { finish(); return }
        val path = intent.getStringExtra(EXTRA_FILE_PATH) ?: run { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "HTML document"
        val file = File(path)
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
        view.settings.allowContentAccess = false
        view.settings.setSupportZoom(true)
        view.settings.builtInZoomControls = true
        view.settings.displayZoomControls = false
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return true
                return uri.scheme != "file" && uri.scheme != "about"
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val scheme = request?.url?.scheme?.lowercase()
                if (scheme == "http" || scheme == "https" || scheme == "javascript") {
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
        view.loadUrl(android.net.Uri.fromFile(file).toString())

        setContentView(view)
        this.title = title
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
