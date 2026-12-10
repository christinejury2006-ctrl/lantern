package com.crimsonlibrary.app

import java.net.URI
import java.util.Locale

/** Links are opened only after confirmation; this rejects ambiguous or dangerous URI forms. */
object SafeExternalLink {
    fun isAllowed(value: String): Boolean {
        if (value.isBlank() || value.length > 2048 || value.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return false
        if (Regex("(?i)%0[ad]").containsMatchIn(value)) return false
        return runCatching {
            val uri = URI(value)
            when (uri.scheme?.lowercase(Locale.ROOT)) {
                "http", "https" -> !uri.isOpaque && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.port in -1..65535
                "mailto" -> uri.isOpaque && uri.rawSchemeSpecificPart.substringBefore('?').isNotBlank() && uri.rawSchemeSpecificPart.substringBefore('?').contains('@')
                else -> false
            }
        }.getOrDefault(false)
    }
}
