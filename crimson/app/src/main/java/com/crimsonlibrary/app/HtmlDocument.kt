package com.crimsonlibrary.app

import org.jsoup.Jsoup
import java.io.File
import java.net.URI

data class PreparedHtml(val html: String, val baseUrl: String)

object HtmlDocument {
    const val MAX_DOCUMENT_BYTES = 8L * 1024 * 1024

    fun prepare(file: File, originalsRoot: File, resourceRoot: File = File(originalsRoot, ".html-resources/${file.name}")): PreparedHtml {
        val root = originalsRoot.canonicalFile
        val source = file.canonicalFile
        require(source.isFile && source.path.startsWith(root.path + File.separator)) {
            "HTML document must be inside Crimson's private originals folder"
        }
        require(source.length() in 1..MAX_DOCUMENT_BYTES) { "HTML document is empty or exceeds the 8 MB reader limit" }
        val baseUrl = resourceRoot.toURI().toString().let { if (it.endsWith("/")) it else "$it/" }
        val document = Jsoup.parse(source, "UTF-8", baseUrl)
        document.select("script, iframe, object, embed, applet, form, base, meta[http-equiv=refresh]").remove()
        document.allElements.forEach { element ->
            element.attributes().asList().forEach { attribute ->
                val key = attribute.key
                val value = attribute.value.trim()
                if (key.startsWith("on", ignoreCase = true) ||
                    ((key.equals("href", true) || key.equals("src", true) || key.equals("poster", true) ||
                      key.equals("action", true) || key.equals("formaction", true) || key.equals("xlink:href", true)) &&
                     (value.startsWith("javascript:", true) || value.startsWith("vbscript:", true)))) {
                    element.removeAttr(key)
                }
            }
        }
        return PreparedHtml(document.outerHtml(), baseUrl)
    }

    /** WebView may load embedded data and files under originals; all network/content schemes are denied. */
    fun isAllowedResource(rawUrl: String, originalsRoot: File): Boolean {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
        return when (uri.scheme?.lowercase()) {
            "data", "about" -> true
            "file" -> runCatching {
                val root = originalsRoot.canonicalFile
                val requested = File(uri).canonicalFile
                requested.path.startsWith(root.path + File.separator) || requested == root
            }.getOrDefault(false)
            else -> false
        }
    }
}
