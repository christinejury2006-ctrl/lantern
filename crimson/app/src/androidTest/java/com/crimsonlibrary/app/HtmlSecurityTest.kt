package com.crimsonlibrary.app

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class HtmlSecurityTest {
    private fun request(uri: Uri): WebResourceRequest = object : WebResourceRequest {
        override fun getUrl() = uri
        override fun isForMainFrame() = true
        override fun isRedirect() = false
        override fun hasGesture() = true
        override fun getMethod() = "GET"
        override fun getRequestHeaders(): Map<String,String> = emptyMap()
    }
    @Test fun isolatedLocalResourcesAndDangerousNavigationAreDenied() {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext
        val root = File(app.cacheDir,"security-book-a").apply { mkdirs() }
        val other = File(app.cacheDir,"security-book-b").apply { mkdirs() }
        val html = File(root,"index.html").apply { writeText("<h1>Safe</h1><script>unsafe()</script><base href='https://bad.invalid/'>") }
        val css = File(root,"style.css").apply { writeText("body{color:blue}") }
        val font = File(root,"font.ttf").apply { writeBytes(byteArrayOf(0,1,2,3)) }
        val secret = File(other,"secret.html").apply { writeText("other book") }
        try {
            inst.runOnMainSync {
                val web = WebView(app)
                try {
                    val client = BundleClient(root, AtomicBoolean(false), { _, _ -> }, { _, _ -> })
                    fun status(uri: Uri) = client.shouldInterceptRequest(web, request(uri)).statusCode
                    assertEquals(200,status(Uri.fromFile(html))); assertEquals(200,status(Uri.fromFile(css)))
                    val fontResponse = client.shouldInterceptRequest(web,request(Uri.fromFile(font)))
                    assertEquals(200,fontResponse.statusCode); assertEquals("font/ttf",fontResponse.mimeType)
                    assertEquals(403,status(Uri.fromFile(secret)))
                    assertEquals(403,status(Uri.parse("file://${root.absolutePath}/../security-book-b/secret.html")))
                    assertEquals(403,status(Uri.parse("https://example.invalid/tracker.png")))
                    assertEquals(403,status(Uri.parse("content://example.invalid/secret")))
                    assertFalse(client.shouldOverrideUrlLoading(web,request(Uri.fromFile(html))))
                    assertTrue(client.shouldOverrideUrlLoading(web,request(Uri.fromFile(secret))))
                    assertTrue(client.shouldOverrideUrlLoading(web,request(Uri.parse("https://example.invalid/"))))
                    val rendered = client.shouldInterceptRequest(web,request(Uri.fromFile(html))).data.bufferedReader().readText()
                    assertFalse(rendered.contains("<script")); assertFalse(rendered.contains("<base"))
                    assertFalse(HtmlDocument.isAllowedResource(Uri.fromFile(secret).toString(),root))
                } finally { web.destroy() }
            }
        } finally { root.deleteRecursively(); other.deleteRecursively() }
    }
}
