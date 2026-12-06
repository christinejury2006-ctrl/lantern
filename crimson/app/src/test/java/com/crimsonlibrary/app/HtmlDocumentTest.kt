package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class HtmlDocumentTest {
    @Test fun preservesStylesAndEmbeddedImagesButRemovesActiveContent() {
        val root = createTempDir(prefix = "crimson-html-")
        try {
            val source = File(root, "article.html")
            source.writeText("""<!doctype html><html><head><style>body { color: #64283f; }</style></head><body>
                <h1>Styled chapter</h1><img src="data:image/png;base64,AAAA" onerror="alert(1)">
                <script>fetch('https://example.invalid')</script><iframe src="https://example.invalid"></iframe>
                <a href="javascript:alert(1)">unsafe</a></body></html>""")
            val prepared = HtmlDocument.prepare(source, root)
            assertTrue(prepared.baseUrl.contains(".html-resources"))
            assertFalse(HtmlDocument.isAllowedResource(File(root, "another-book").toURI().toString(), File(root, ".html-resources/article.html")))
            assertTrue(prepared.html.contains("color: #64283f"))
            assertTrue(prepared.html.contains("data:image/png;base64,AAAA"))
            assertTrue(prepared.html.contains("Styled chapter"))
            assertFalse(prepared.html.contains("fetch("))
            assertFalse(prepared.html.contains("iframe"))
            assertFalse(prepared.html.contains("onerror"))
            assertFalse(prepared.html.contains("javascript:"))
        } finally { root.deleteRecursively() }
    }

    @Test fun onlyEmbeddedAndPrivateLocalResourcesAreAllowed() {
        val root = createTempDir(prefix = "crimson-html-policy-")
        try {
            val asset = File(root, "cover.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            assertTrue(HtmlDocument.isAllowedResource("data:image/png;base64,AAAA", root))
            assertTrue(HtmlDocument.isAllowedResource(asset.toURI().toString(), root))
            assertFalse(HtmlDocument.isAllowedResource("https://example.com/cover.png", root))
            assertFalse(HtmlDocument.isAllowedResource("content://provider/cover.png", root))
            assertFalse(HtmlDocument.isAllowedResource(File(root.parentFile, "outside.png").toURI().toString(), root))
        } finally { root.deleteRecursively() }
    }
}
