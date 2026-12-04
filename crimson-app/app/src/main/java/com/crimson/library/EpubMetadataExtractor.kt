package com.crimson.library

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.io.File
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
    fun extract(file: File): EpubMetadata {
        ZipFile(file).use { zip ->
            val container = zip.getEntry("META-INF/container.xml")
                ?: error("This EPUB is missing its package container.")
            val containerXml = zip.getInputStream(container).bufferedReader().use { it.readText() }
            val containerDoc = parseXml(containerXml)
            val rootfile = containerDoc.getElementsByTagNameNS("*", "rootfile").item(0) as? Element
                ?: error("This EPUB has no package document.")
            val opfPath = rootfile.getAttribute("full-path")
            require(opfPath.isNotBlank()) { "This EPUB package path is empty." }
            val opfEntry = zip.getEntry(opfPath) ?: error("The EPUB package document is missing.")
            val opfXml = zip.getInputStream(opfEntry).bufferedReader().use { it.readText() }
            val doc = parseXml(opfXml)
            val metadata = doc.getElementsByTagNameNS("*", "metadata").item(0) as? Element
                ?: error("This EPUB has no metadata section.")
            fun first(tag: String): String? =
                metadata.getElementsByTagNameNS("*", tag).item(0)?.textContent?.trim()?.takeIf { it.isNotBlank() }
            val manifest = doc.getElementsByTagNameNS("*", "manifest").item(0) as? Element
            var coverHref: String? = null
            var coverMedia: String? = null
            if (manifest != null) {
                val items = manifest.getElementsByTagNameNS("*", "item")
                for (index in 0 until items.length) {
                    val item = items.item(index) as? Element ?: continue
                    val properties = item.getAttribute("properties").split(Regex("\\s+"))
                    val isLegacyCover = item.getAttribute("id") == metadata
                        .getElementsByTagNameNS("*", "meta").let { nodes ->
                            (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
                                .firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content")
                        }
                    if ("cover-image" in properties || isLegacyCover) {
                        coverHref = item.getAttribute("href")
                        coverMedia = item.getAttribute("media-type")
                        break
                    }
                }
            }
            val cover = coverHref?.let { href ->
                val base = opfPath.substringBeforeLast('/', "")
                val path = if (base.isEmpty()) href else "$base/$href"
                val entry = zip.getEntry(path) ?: zip.getEntry(path.replace("%20", " "))
                entry?.let { zip.getInputStream(it).use { stream -> stream.readBytes() } }
            }
            val ext = when (coverMedia) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                else -> coverHref?.substringAfterLast('.', "")?.lowercase()?.takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") }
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

    private fun parseXml(xml: String) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "")
        setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "")
    }.newDocumentBuilder().parse(InputSource(StringReader(xml)))
}
