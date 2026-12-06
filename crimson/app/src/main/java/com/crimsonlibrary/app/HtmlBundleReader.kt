package com.crimsonlibrary.app

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

private fun denied() = WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)))
private fun mime(path: String): String = when (path.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)) {
    "html", "htm" -> "text/html"; "css" -> "text/css"; "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"
    "gif" -> "image/gif"; "webp" -> "image/webp"; "svg" -> "image/svg+xml"; "woff" -> "font/woff"; "woff2" -> "font/woff2"; "ttf" -> "font/ttf"; "otf" -> "font/otf"
    else -> "application/octet-stream"
}
/** Resolves only HTML documents inside the extracted book, never another private file. */
internal fun bundleDocument(root: File, uri: Uri): File? = runCatching {
    require(uri.scheme.equals("file", true) && uri.authority.isNullOrEmpty())
    val file = File(requireNotNull(uri.path)).canonicalFile
    require(file.path.startsWith(root.canonicalPath + File.separator) && file.isFile)
    require(file.extension.lowercase(java.util.Locale.ROOT) in listOf("html", "htm"))
    file
}.getOrNull()

internal class BundleClient(private val root: File, private val dark: java.util.concurrent.atomic.AtomicBoolean,
    private val start: (WebView, String) -> Unit, private val ready: (WebView, String) -> Unit) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        request.method != "GET" || bundleDocument(root, request.url) == null
    override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) { start(view, url) }
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val uri = request.url
        if (request.method != "GET" || !uri.scheme.equals("file", ignoreCase = true) || !uri.authority.isNullOrEmpty()) return denied()
        val path = uri.path ?: return denied()
        val file = File(path)
        return try {
            if (!file.canonicalPath.startsWith(root.canonicalPath + File.separator) || !file.isFile) return denied()
            val type = mime(file.name)
            // No scripts, network, frames, forms, objects or embedded navigation; local styles, images and fonts only.
            val headers = mapOf("Content-Security-Policy" to "default-src 'none'; style-src 'self' 'unsafe-inline' file:; img-src 'self' file: data:; font-src 'self' file: data:; script-src 'none'; connect-src 'none'; frame-src 'none'; object-src 'none'; form-action 'none'; base-uri 'none'", "X-Content-Type-Options" to "nosniff", "Cache-Control" to "no-store")
            val stream = if (type == "text/html") {
                require(file.length() <= 16L * 1024 * 1024)
                ByteArrayInputStream(HtmlAppearance.decorate(file.readText(Charsets.UTF_8), dark.get()).toByteArray(Charsets.UTF_8))
            } else file.inputStream()
            WebResourceResponse(type, if (type.startsWith("text/")) "UTF-8" else null, 200, "OK", headers, stream)
        } catch (_: Exception) { denied() }
    }
    override fun onPageFinished(view: WebView, url: String) { if (bundleDocument(root, Uri.parse(url)) != null) ready(view, url) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlBundleReader(book: ShelfItem, file: File, saveStatus: String?, onPosition: (Int, String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var extracted by remember(book.id) { mutableStateOf<Pair<File, HtmlBundle.Info>?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    var web by remember(book.id) { mutableStateOf<WebView?>(null) }
    var restored by remember(book.id) { mutableStateOf(false) }
    val darkMode = remember(book.id) { java.util.concurrent.atomic.AtomicBoolean(false) }
    var restoringTheme by remember(book.id) { mutableStateOf(false) }
    var scrollPosition by remember(book.id) { mutableIntStateOf(book.position.coerceAtLeast(0)) }
    var currentPath by remember(book.id) { mutableStateOf(book.epubLocator?.removePrefix("html:")?.takeIf { book.epubLocator.startsWith("html:") }) }
    var pendingScroll by remember(book.id) { mutableStateOf<Int?>(book.position.coerceAtLeast(0)) }
    var pageReady by remember(book.id) { mutableStateOf(false) }
    val currentOnPosition by rememberUpdatedState(onPosition)
    LaunchedEffect(scrollPosition, restored, currentPath, pageReady) {
        if (restored && pageReady && currentPath != null) {
            // Persist a quiet-period checkpoint rather than writing for every scroll pixel.
            delay(400)
            currentOnPosition(scrollPosition, "html:" + currentPath!!)
        }
    }
    LaunchedEffect(book.id) {
        try {
            extracted = withContext(Dispatchers.IO) {
                val parent = File(context.cacheDir, "html-bundles").apply { mkdirs() }
                // This cache is reconstructible from the retained ZIP, never the only copy.
                parent.listFiles()?.filter { it.name.startsWith("${book.id}-") }?.forEach { it.deleteRecursively() }
                val dir = File(parent, "${book.id}-${UUID.randomUUID()}")
                dir to HtmlBundle.extract(file, dir)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = "Unable to open HTML bundle: ${e.message ?: "invalid bundle"}" }
    }
    val close = { if (restored && pageReady && currentPath != null) currentOnPosition(web?.scrollY ?: scrollPosition, "html:" + currentPath!!); onBack() }
    BackHandler(onBack = close)
    DisposableEffect(book.id) {
        onDispose { web?.stopLoading(); web?.destroy(); web = null; extracted?.first?.deleteRecursively() }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFFF5EBDC))) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF2B1A2A)).padding(horizontal = 8.dp)) {
            TextButton(onClick = close) { Text("← Library", color = Color(0xFFE1A0AA)) }
            Text(book.title, Modifier.weight(1f).padding(top = 14.dp), color = Color(0xFFFFE9D7), maxLines = 1)
        }
        HtmlControls(book, web, locator = currentPath?.let { "html:$it" }, onBookmark = { mark ->
            val data = extracted
            val path = mark.locator?.takeIf { it.startsWith("html:") }?.removePrefix("html:")
            val target = if (data != null && path != null) bundleDocument(data.first, Uri.fromFile(File(data.first, path))) else null
            if (target != null) {
                val displayed = web?.url?.let { bundleDocument(data!!.first, Uri.parse(it)) }
                if (displayed == target && pageReady) web?.scrollTo(0, mark.position)
                else { pendingScroll = mark.position; web?.loadUrl(Uri.fromFile(target).toString()) }
            } else if (mark.locator == null) web?.scrollTo(0, mark.position)
        }, onTheme = { dark ->
            if (darkMode.getAndSet(dark) != dark && web != null) {
                scrollPosition = web?.scrollY ?: scrollPosition
                restoringTheme = true
                web?.reload()
            }
        }) { zoom -> web?.settings?.textZoom = zoom }
        saveStatus?.let { Text(it, Modifier.padding(horizontal = 12.dp), color = Color(0xFF753E48), style = MaterialTheme.typography.bodySmall) }
        val data = extracted
        when {
            error != null -> Text(error.orEmpty(), Modifier.padding(20.dp), color = Color(0xFF6A2334))
            data != null -> AndroidView(modifier = Modifier.weight(1f).fillMaxWidth().testTag("html-bundle-webview"), factory = { ctx ->
                createOnMainLooper {
                val requested = currentPath?.let { bundleDocument(data.first, Uri.fromFile(File(data.first, it))) }
                val url = Uri.fromFile(requested ?: File(data.first, data.second.entry)).toString()
                WebView(ctx).apply {
                    setBackgroundColor(AndroidColor.rgb(245, 235, 220))
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = true; settings.allowContentAccess = false
                    settings.allowFileAccessFromFileURLs = false
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.blockNetworkLoads = true
                    settings.domStorageEnabled = false
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webViewClient = BundleClient(data.first, darkMode, start = { _, _ -> pageReady = false }, ready = { view, finished ->
                        val target = bundleDocument(data.first, Uri.parse(finished))
                        if (target != null) {
                            val path = target.relativeTo(data.first.canonicalFile).invariantSeparatorsPath
                            currentPath = path
                            view.postDelayed({
                                if (view.url?.substringBefore('#') == finished.substringBefore('#')) {
                                    val desired = if (restoringTheme) scrollPosition else pendingScroll ?: 0
                                    view.scrollTo(0, desired.coerceAtLeast(0)); scrollPosition = view.scrollY.coerceAtLeast(0)
                                    pendingScroll = null; restoringTheme = false; restored = true; pageReady = true
                                }
                            }, 500)
                        }
                    })
                    setOnScrollChangeListener { _, _, y, _, oldY -> if (restored && pageReady && !restoringTheme && y != oldY) scrollPosition = y.coerceAtLeast(0) }
                    web = this
                    loadUrl(url)
                }
                }
            })
            else -> Text("Opening…", Modifier.padding(20.dp), color = Color(0xFF292025))
        }
    }
}
