package com.crimsonlibrary.app

import org.jsoup.Jsoup

/** No scripts are injected; retain author CSS in light mode and use a small dark override. */
object HtmlAppearance {
    fun decorate(html: String, dark: Boolean): String {
        val doc = Jsoup.parse(html)
        doc.select("script, iframe, object, embed, applet, form, base, meta[http-equiv=refresh]").remove()
        if (dark) doc.head().appendElement("style").text("""
            html, body { background-color: #19171a !important; color: #f1e9df !important; }
            a { color: #b7cfff !important; }
            :root { color-scheme: dark; }
        """.trimIndent())
        return doc.outerHtml()
    }
}
