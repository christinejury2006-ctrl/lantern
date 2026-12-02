package com.crimsonlibrary.app.poc // PoC only — NOT wired into Crimson's reader, not in the app manifest

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebViewAssetLoader

/** Minimal WebView host for upstream foliate-js (MIT). Serves assets over https via
 *  WebViewAssetLoader (required: foliate uses ES modules + fetch, which fail on file://). */
@SuppressLint("SetJavaScriptEnabled")
class ReaderPocActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    override fun onCreate(s: android.os.Bundle?) {
        super.onCreate(s)
        val loader = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false            // security: no file:// (see FOLIATE_ANDROID_POC.md)
            settings.allowContentAccess = false
            webViewClient = object : android.webkit.WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: android.webkit.WebResourceRequest) = loader.shouldInterceptRequest(r.url)
            }
            addJavascriptInterface(Bridge(), "CrimsonBridge")
            loadUrl("https://appassets.androidplatform.net/assets/poc/index.html")
        }
        setContentView(webView)
    }
    inner class Bridge {
        @JavascriptInterface fun onProgress(json: String) { /* TODO PoC: persist CFI via Room savePosition */ }
        @JavascriptInterface fun onSearch(json: String) { /* TODO PoC: render results */ }
    }
}
