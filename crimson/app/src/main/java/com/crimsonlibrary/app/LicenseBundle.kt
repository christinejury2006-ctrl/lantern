package com.crimsonlibrary.app

import android.content.res.AssetManager
import java.io.IOException

/**
 * A licence text that ships inside the APK and the components it covers.
 *
 * The list is deliberately explicit rather than discovered at runtime: a missing or
 * renamed asset must fail a build instead of silently disappearing from the screen.
 * `crimson/ci/license-bundle.py` checks that this list and the files under
 * `assets/licenses` are the same set, that each text still matches the upstream file it
 * was copied from, and that every tracked runtime component is attributed in
 * `NOTICES.txt`.
 */
data class LicenseDocument(
    val asset: String,
    val title: String,
    val licence: String,
    val components: String,
)

object LicenseBundle {
    const val DIRECTORY = "licenses"
    const val INDEX = "NOTICES.txt"

    /** Shown in order; the index comes first so the overview is the first thing read. */
    val documents: List<LicenseDocument> = listOf(
        LicenseDocument(
            INDEX,
            "All notices and attributions",
            "Index",
            "Every third-party component shipped in this build, with its licence and source text"
        ),
        LicenseDocument(
            "apache-2.0.txt",
            "Apache License 2.0",
            "Apache-2.0",
            "Media3 1.3.1, ExoPlayer2 2.19.1, AndroidX, Kotlin 1.9.24, kotlinx-coroutines 1.8.1, " +
                "Guava 32.1.3-android, gson 2.10.1, OkHttp 4.12.0, Okio 3.8.0, Coil 2.6.0, " +
                "Timber 5.0.1, Joda-Time 2.12.7, gRPC 1.62.2, javax.inject 1"
        ),
        LicenseDocument(
            "joda-time-NOTICE.txt",
            "Joda-Time NOTICE",
            "Apache-2.0 §4(d) notice",
            "Joda-Time 2.12.7, which ships this notice inside its jar"
        ),
        LicenseDocument(
            "bsd-3-clause-readium.txt",
            "Readium toolkit",
            "BSD-3-Clause",
            "readium-shared, readium-streamer, readium-navigator 3.0.0"
        ),
        LicenseDocument(
            "bsd-3-clause-pdfium.txt",
            "PDFium native renderer",
            "BSD-3-Clause",
            "libpdfium.so redistributed by io.github.oothp:pdfium-android 1.9.5-beta01"
        ),
        LicenseDocument(
            "bsd-3-clause-protobuf.txt",
            "Protocol Buffers",
            "BSD-3-Clause",
            "protobuf-javalite 3.25.1"
        ),
        LicenseDocument(
            "gpl-2.0-with-classpath-exception-desugar.txt",
            "GNU GPL 2 with classpath exception",
            "GPL-2.0-with-classpath-exception",
            "desugar_jdk_libs 2.0.4 (core library desugaring)"
        ),
        LicenseDocument(
            "mit-jsoup.txt",
            "jsoup",
            "MIT",
            "jsoup 1.17.2"
        ),
        LicenseDocument(
            "mit-checker-qual.txt",
            "Checker Framework qualifiers",
            "MIT",
            "checker-qual 3.37.0"
        ),
        LicenseDocument(
            "mit-slf4j.txt",
            "SLF4J",
            "MIT",
            "slf4j-api 2.0.17"
        ),
        LicenseDocument(
            "UNRAR-LICENSE.txt",
            "UnRAR licence",
            "UnRar License",
            "junrar 8.1.2, read-only CBR extraction"
        ),
    )

    /** Asset names this build expects but the given packaged set does not contain. */
    fun missingFrom(shipped: Set<String>): List<String> =
        documents.map { it.asset }.filterNot { it in shipped }.sorted()

    /** Asset names packaged but not catalogued — also a defect: nothing would display them. */
    fun uncatalogued(shipped: Set<String>): List<String> =
        shipped.filterNot { name -> documents.any { it.asset == name } }.sorted()

    @Throws(IOException::class)
    fun read(assets: AssetManager, document: LicenseDocument): String =
        assets.open("$DIRECTORY/${document.asset}").use { stream ->
            stream.readBytes().toString(Charsets.UTF_8)
        }
}
