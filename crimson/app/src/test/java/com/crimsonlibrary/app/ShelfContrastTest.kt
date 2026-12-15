package com.crimsonlibrary.app

import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Readability regression checks for the shelf. These are cheap, deterministic JVM checks:
 * the palette values used by the UI must stay above WCAG AA (and mostly AAA) contrast on the
 * panels that actually sit over the blossom artwork, and the backgrounds must stay navy
 * instead of drifting back to the plum/secondary purple that made the shelf look washed out.
 */
class ShelfContrastTest {
    private fun channel(value: Long, shift: Int): Double = ((value shr shift) and 0xFF).toDouble() / 255.0

    private fun linear(component: Double): Double =
        if (component <= 0.03928) component / 12.92 else ((component + 0.055) / 1.055).pow(2.4)

    private fun luminance(argb: Long): Double =
        0.2126 * linear(channel(argb, 16)) + 0.7152 * linear(channel(argb, 8)) + 0.0722 * linear(channel(argb, 0))

    private fun contrast(foreground: Long, background: Long): Double {
        val a = luminance(foreground)
        val b = luminance(background)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    /** The control panel is 94% opaque, so worst-case artwork showing through is a light blossom. */
    private fun panelOverArtwork(): Long {
        val alpha = ((CrimsonPalette.PANEL shr 24) and 0xFF).toDouble() / 255.0
        fun blend(shift: Int): Long {
            val panel = ((CrimsonPalette.PANEL shr shift) and 0xFF).toDouble()
            val brightArtwork = 240.0
            return (panel * alpha + brightArtwork * (1 - alpha)).toLong().coerceIn(0, 255) shl shift
        }
        return (0xFFL shl 24) or blend(16) or blend(8) or blend(0)
    }

    @Test fun shelfTextMeetsContrastOnThePanelOverTheArtwork() {
        val panel = panelOverArtwork()
        assertTrue("Primary shelf text must stay AAA on the control panel",
            contrast(CrimsonPalette.ON_SURFACE, panel) >= 7.0)
        assertTrue("Secondary shelf text must stay AA on the control panel",
            contrast(CrimsonPalette.ON_SURFACE_MUTED, panel) >= 4.5)
        assertTrue("Crimson counts and metadata must stay AA on the control panel",
            contrast(CrimsonPalette.ROSE_STRONG, panel) >= 4.5)
        assertTrue("Crimson metadata must stay AA inside book cards",
            contrast(CrimsonPalette.ROSE, CrimsonPalette.SURFACE_HIGH) >= 4.5)
    }

    @Test fun shelfBackgroundsAreNavyRatherThanPurple() {
        listOf(CrimsonPalette.BACKGROUND, CrimsonPalette.SURFACE, CrimsonPalette.SURFACE_HIGH, CrimsonPalette.PANEL).forEach { color ->
            val red = channel(color, 16)
            val blue = channel(color, 0)
            assertTrue("Shelf backgrounds must stay navy (blue >= red), not plum",
                blue >= red)
        }
    }
}
