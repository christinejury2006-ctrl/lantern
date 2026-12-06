package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test

class HtmlAppearanceTest {
    @Test fun preservesAuthorCssAndRemovesActiveElementsForBothThemes() {
        val html = "<html><head><style>p{margin:2em}</style><base href='https://bad.invalid/'></head><body><p>Reading</p><script>alert(1)</script></body></html>"
        val light = HtmlAppearance.decorate(html, false); val dark = HtmlAppearance.decorate(html, true)
        for (value in listOf(light, dark)) {
            assertTrue(value.contains("margin:2em")); assertTrue(value.contains("Reading")); assertFalse(value.contains("<script")); assertFalse(value.contains("<base"))
        }
        assertFalse(light.contains("#19171a")); assertTrue(dark.contains("#19171a"))
    }
}
