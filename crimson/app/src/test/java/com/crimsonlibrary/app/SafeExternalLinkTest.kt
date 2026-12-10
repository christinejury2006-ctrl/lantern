package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test

class SafeExternalLinkTest {
    @Test fun admitsOnlyUnambiguousExternalLinks() {
        listOf("https://example.org/path", "http://example.org:8080/", "mailto:reader@example.org").forEach { assertTrue(it, SafeExternalLink.isAllowed(it)) }
        listOf("javascript:alert(1)", "file:///private/book", "content://private", "intent://example.org", "https:example.org", "https://example.org@attacker.test/", "https://example.org\\@attacker.test/", "https://example.org/%0d%0aX", "https://example.org:99999/", "mailto:", "https://example.org/\n").forEach { assertFalse(it, SafeExternalLink.isAllowed(it)) }
    }
}
