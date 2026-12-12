package com.crimsonlibrary.app

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Crimson's fixed colours as plain ARGB values.
 *
 * Plain longs (not [Color]) keep the palette readable by JVM checks: the shelf readability
 * test measures WCAG contrast for these exact values, so the UI cannot silently drift to a
 * lower-contrast palette. The scheme deliberately replaces Material's baseline purple
 * secondary/tertiary containers, which previously tinted chips and cards plum over the
 * blossom artwork.
 */
internal object CrimsonPalette {
    /** Deep navy page background used by every full-screen surface. */
    const val BACKGROUND: Long = 0xFF0E101D
    /** Opaque dialog/card surface: navy, not plum. */
    const val SURFACE: Long = 0xFF141827
    /** Slightly lifted card surface for book cards and list rows. */
    const val SURFACE_HIGH: Long = 0xFF1B2030
    /** Translucent control panel that floats over the blossom artwork. */
    const val PANEL: Long = 0xF00E101D
    /** Primary text on the navy surfaces. */
    const val ON_SURFACE: Long = 0xFFF6EBEE
    /** Secondary text on the navy surfaces. */
    const val ON_SURFACE_MUTED: Long = 0xFFD9C6CD
    /** Crimson accent used for metadata and section labels. */
    const val ROSE: Long = 0xFFE7AEB8
    /** High-contrast crimson accent for small text on the translucent panel. */
    const val ROSE_STRONG: Long = 0xFFF3C3CB
    const val PRIMARY: Long = 0xFFDF929C
    const val ON_PRIMARY: Long = 0xFF2A1119
    const val PRIMARY_CONTAINER: Long = 0xFF5C2632
    const val ON_PRIMARY_CONTAINER: Long = 0xFFFFE3E6
    const val OUTLINE: Long = 0xFF8A6470
    const val OUTLINE_SOFT: Long = 0x33E7AEB8

    fun color(value: Long): Color = Color(value)
}

/** Navy-and-crimson dark scheme. No Material baseline purple remains. */
internal fun crimsonDarkColorScheme() = darkColorScheme(
    primary = Color(CrimsonPalette.PRIMARY),
    onPrimary = Color(CrimsonPalette.ON_PRIMARY),
    primaryContainer = Color(CrimsonPalette.PRIMARY_CONTAINER),
    onPrimaryContainer = Color(CrimsonPalette.ON_PRIMARY_CONTAINER),
    secondary = Color(CrimsonPalette.ROSE),
    onSecondary = Color(CrimsonPalette.ON_PRIMARY),
    secondaryContainer = Color(0xFF3A222C),
    onSecondaryContainer = Color(CrimsonPalette.ON_SURFACE),
    tertiary = Color(0xFFE8C08A),
    onTertiary = Color(0xFF2A1B0E),
    tertiaryContainer = Color(0xFF4A331F),
    onTertiaryContainer = Color(0xFFFFE7CC),
    background = Color(CrimsonPalette.BACKGROUND),
    onBackground = Color(CrimsonPalette.ON_SURFACE),
    surface = Color(CrimsonPalette.SURFACE),
    onSurface = Color(CrimsonPalette.ON_SURFACE),
    surfaceVariant = Color(CrimsonPalette.SURFACE_HIGH),
    onSurfaceVariant = Color(CrimsonPalette.ON_SURFACE_MUTED),
    surfaceTint = Color(CrimsonPalette.PRIMARY),
    inverseSurface = Color(CrimsonPalette.ON_SURFACE),
    inverseOnSurface = Color(CrimsonPalette.BACKGROUND),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(CrimsonPalette.OUTLINE),
    outlineVariant = Color(0xFF4A3540),
    scrim = Color(0xFF000000)
)
