package com.crimsonlibrary.app.audiocloud

import java.util.Locale

/**
 * The one ordering contract used by both archive indexing and extraction.
 * Track indices are persisted in listening progress, so these paths must never
 * quietly drift into different chapter orders.
 */
internal object AudioBundleTrackOrder {
    val comparator = Comparator<String> { a, b ->
        // Bonus material is conventionally appended after the numbered main chapters,
        // rather than being alphabetically inserted before "chapter...".
        val bonus = Regex("(?i)(^|[ _.-])bonus([ _.-]|$)")
        val aBonus = bonus.containsMatchIn(a.substringAfterLast('/'))
        val bBonus = bonus.containsMatchIn(b.substringAfterLast('/'))
        if (aBonus != bBonus) return@Comparator if (aBonus) 1 else -1
        val parts = Regex("\\d+|\\D+")
        val x = parts.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
        val y = parts.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
        var result = 0
        for (i in 0 until minOf(x.size, y.size)) {
            val left = x[i]
            val right = y[i]
            result = if (left.first().isDigit() && right.first().isDigit()) {
                val nl = left.trimStart('0').ifEmpty { "0" }
                val nr = right.trimStart('0').ifEmpty { "0" }
                nl.length.compareTo(nr.length).takeIf { it != 0 }
                    ?: nl.compareTo(nr).takeIf { it != 0 }
                    ?: left.length.compareTo(right.length)
            } else left.compareTo(right)
            if (result != 0) break
        }
        if (result != 0) result else a.compareTo(b, ignoreCase = true)
    }
}
