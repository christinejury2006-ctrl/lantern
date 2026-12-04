package com.crimson.library

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.net.URI
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

data class EpubMetadata(
    val title: String?,
    val author: String?,
    val description: String?,
    val language: String?,
    val publisher: String?,
    val coverBytes: ByteArray?,
    val coverExtension: String?
)

object EpubMetadataExtractor {
    private const val MAX_PACKAGE_XML_BYTES = 4 * 1024 * 1024
    private const val MAX_COVER_BYTES = 12 * 1024 * 1024

    fun extract(file: File): EpubMetadata {
        ZipFile(file).use { zip ->
            val container = zip.getEntry("META-INF/container.xml")
                ?: error("This EPUB is missing its package container.")
            val containerXml = zip.getInputStream(container).use { it.readBoundedText(MAX_PACKAGE_XML_BYTES) }
            val containerDoc = parseXml(containerXml)
            val rootfile = containerDoc.getElementsByTagNameNS("*", "rootfile").item(0) as? Element
                ?: error("This EPUB has no package document.")
            val opfPath = rootfile.getAttribute("full-path")
            require(opfPath.isNotBlank() && !opfPath.startsWith("/") && !opfPath.split('/').contains("..")) {
                "This EPUB package path is invalid."
            }
            val opfEntry = zip.getEntry(opfPath) ?: error("The EPUB package document is missing.")
            val opfXml = zip.getInputStream(opfEntry).use { it.readBoundedText(MAX_PACKAGE_XML_BYTES) }
            val doc = parseXml(opfXml)
            val metadata = doc.getElementsByTagNameNS("*", "metadata").item(0) as? Element
                ?: error("This EPUB has no metadata section.")
            fun first(tag: String): String? =
                metadata.getElementsByTagNameNS("*", tag).item(0)?.textContent?.trim()?.takeIf { it.isNotBlank() }
            val manifest = doc.getElementsByTagNameNS("*", "manifest").item(0) as? Element
            var coverHref: String? = null
            var coverMedia: String? = null
            if (manifest != null) {
                val nodes = metadata.getElementsByTagNameNS("*", "meta")
                val legacyCoverId = (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
                    .firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content")
                val items = manifest.getElementsByTagNameNS("*", "item")
                for (index in 0 until items.length) {
                    val item = items.item(index) as? Element ?: continue
                    val properties = item.getAttribute("properties").split(Regex("\\s+"))
                    val isLegacyCover = item.getAttribute("id") == legacyCoverId
                    if ("cover-image" in properties || isLegacyCover) {
                        coverHref = item.getAttribute("href")
                        coverMedia = item.getAttribute("media-type")
                        break
                    }
                }
            }
            val cover = coverHref?.let { href ->
                runCatching {
                    val resolved = URI(opfPath).resolve(URI(null, null, href, null, null)).normalize()
                    val path = resolved.path?.removePrefix("/") ?: error("Invalid cover path.")
                    require(path.isNotBlank() && !path.startsWith("../") && !path.split('/').contains("..")) {
                        "Invalid cover path."
                    }
                    val entry = zip.getEntry(path) ?: error("Cover image is missing.")
                    require(entry.size in 0..MAX_COVER_BYTES.toLong()) { "Cover image is too large." }
                    zip.getInputStream(entry).use { it.readBoundedBytes(MAX_COVER_BYTES) }
                }.getOrNull()
            }
            val ext = when (coverMedia) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                else -> coverHref?.substringAfterLast('.', "")?.substringBefore('?')?.lowercase()
                    ?.takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") }
            }
            return EpubMetadata(
                title = first("title"),
                author = first("creator"),
                description = first("description"),
                language = first("language"),
                publisher = first("publisher"),
                coverBytes = cover,
                coverExtension = ext
            )
        }
    }

    private fun java.io.InputStream.readBoundedBytes(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { "EPUB metadata resource exceeds the allowed size." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun java.io.InputStream.readBoundedText(limit: Int): String =
        readBoundedBytes(limit).toString(Charsets.UTF_8)

    private fun parseXml(xml: String) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        isXIncludeAware = false
        isExpandEntityReferences = false
    }.newDocumentBuilder().parse(InputSource(StringReader(xml)))
}
