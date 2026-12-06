package com.crimsonlibrary.app

import android.content.Context
import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

private class CheckpointHtmlWebView(context: Context, private val onPositionChanged: (Int) -> Unit) : WebView(context) {
    private var suppressCheckpoint = true
    override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
        super.onScrollChanged(left, top, oldLeft, oldTop)
        if (!suppressCheckpoint) onPositionChanged(top.coerceAtLeast(0))
    }
    fun restorePosition(position: Int) {
        suppressCheckpoint = true
        scrollTo(0, position.coerceAtLeast(0))
        post {
            suppressCheckpoint = false
            onPositionChanged(scrollY.coerceAtLeast(0))
        }
    }
}

@Composable
fun HtmlReader(
    book: ShelfItem,
    file: File,
    originalsRoot: File,
    saveError: String?,
    onPosition: (Int) -> Unit,
    onBack: () -> Unit
) {
    var document by remember(book.id) { mutableStateOf<PreparedHtml?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    var scrollPosition by remember(book.id) { mutableIntStateOf(book.position.coerceAtLeast(0)) }
    var ready by remember(book.id) { mutableStateOf(false) }
    var textZoom by remember(book.id) { mutableIntStateOf(100) }
    var darkMode by remember(book.id) { mutableStateOf(false) }
    val resourceRoot = remember(book.id) { File(originalsRoot, ".html-resources/${book.id}") }
    var webView by remember(book.id) { mutableStateOf<CheckpointHtmlWebView?>(null) }

    LaunchedEffect(book.id) {
        try {
            document = withContext(Dispatchers.IO) { HtmlDocument.prepare(file, originalsRoot, resourceRoot) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Unable to open HTML: ${e.message ?: "invalid or unsupported document"}"
        }
    }

    LaunchedEffect(scrollPosition, ready) {
        if (ready) {
            delay(350)
            onPosition(scrollPosition)
        }
    }

    val close = {
        if (ready) onPosition(scrollPosition)
        onBack()
    }
    BackHandler(onBack = close)

    DisposableEffect(book.id) {
        onDispose {
            webView?.apply {
                stopLoading()
                loadUrl("about:blank")
                removeAllViews()
                destroy()
            }
            webView = null
        }
    }

    Column(Modifier.fillMaxSize().testTag("html-reader")) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            TextButton(onClick = close) { Text("← Library") }
            Column(Modifier.weight(1f)) {
                Text(book.title, maxLines = 1, color = Color(0xFFFFE9D7))
                Text("HTML · OFFLINE", color = Color(0xFFE1A0AA), style = MaterialTheme.typography.labelSmall)
            }
        }
        HtmlControls(book, webView, onTheme = { dark ->
            if (dark != darkMode) {
                darkMode = dark
                val prepared = document
                if (prepared != null && webView != null) {
                    scrollPosition = webView?.scrollY ?: scrollPosition
                    ready = false
                    webView?.loadDataWithBaseURL(prepared.baseUrl, HtmlAppearance.decorate(prepared.html, darkMode), "text/html", "UTF-8", null)
                }
            }
        }) { textZoom = it; webView?.settings?.textZoom = it }
        saveError?.let { Text(it, Modifier.padding(horizontal = 14.dp), color = Color(0xFFE1A0AA), style = MaterialTheme.typography.labelSmall) }
        when {
            error != null -> Text(error.orEmpty(), Modifier.padding(20.dp), color = Color(0xFFFFA5A5))
            document == null -> Text("Preparing your document…", Modifier.padding(20.dp))
            else -> {
                val prepared = document!!
                AndroidView(
                    modifier = Modifier.fillMaxSize().testTag("html-reader-webview"),
                    factory = { context ->
                        createOnMainLooper { CheckpointHtmlWebView(context) { y -> scrollPosition = y }.apply {
                            webView = this
                            setBackgroundColor(AndroidColor.rgb(245, 235, 220))
                            settings.javaScriptEnabled = false
                            settings.domStorageEnabled = false
                            settings.allowFileAccess = true
                            settings.allowContentAccess = false
                            settings.allowFileAccessFromFileURLs = false
                            settings.allowUniversalAccessFromFileURLs = false
                            settings.blockNetworkLoads = true
                            settings.loadsImagesAutomatically = true
                            // Avoid shrinking the default desktop viewport to six-pixel text.
                            // Render at the device viewport so native selection targets real glyphs.
                            settings.useWideViewPort = false
                            settings.loadWithOverviewMode = false
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                    val url = request?.url?.toString() ?: return blockedHtmlResource()
                                    return if (HtmlDocument.isAllowedResource(url, resourceRoot)) null else blockedHtmlResource()
                                }
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val url = request?.url?.toString() ?: return true
                                    return !url.startsWith(prepared.baseUrl + "#")
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    (view as? CheckpointHtmlWebView)?.post {
                                        (view as? CheckpointHtmlWebView)?.restorePosition(scrollPosition)
                                        ready = true
                                    }
                                }
                            }
                            loadDataWithBaseURL(prepared.baseUrl, HtmlAppearance.decorate(prepared.html, darkMode), "text/html", "UTF-8", null)
                        } }
                    },
                    update = { view -> view.settings.textZoom = textZoom }
                )
            }
        }
    }
}

private fun blockedHtmlResource() = WebResourceResponse(
    "text/plain",
    "UTF-8",
    403,
    "Blocked by offline reader policy",
    emptyMap(),
    ByteArrayInputStream(ByteArray(0))
)
