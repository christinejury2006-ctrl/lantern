package com.crimsonlibrary.app

import android.content.Context
import android.os.ParcelFileDescriptor
import com.shockwave.pdfium.PdfDocument
import com.shockwave.pdfium.PdfiumCore
import java.io.File
import java.util.ArrayDeque

/**
 * Reads PDF outline destinations without rendering pages.
 *
 * PdfRenderer remains Crimson's page renderer. PDFium is opened only for this bounded
 * metadata read, and both native document and file descriptor are closed before returning.
 */
data class PdfOutlineEntry(
    val title: String,
    val pageIndex: Int,
    val level: Int
)

object PdfOutlineReader {
    private const val MAX_ENTRIES = 400
    private const val MAX_DEPTH = 24
    private const val MAX_TITLE_LENGTH = 300

    private data class Pending(
        val bookmark: PdfDocument.Bookmark,
        val level: Int
    )

    @Synchronized
    fun read(context: Context, file: File): List<PdfOutlineEntry> {
        if (!file.isFile || file.length() < 16L) return emptyList()

        var descriptor: ParcelFileDescriptor? = null
        var engine: PdfiumCore? = null
        var document: PdfDocument? = null
        return try {
            descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            engine = PdfiumCore(context.applicationContext)
            document = engine.newDocument(descriptor)

            val output = ArrayList<PdfOutlineEntry>()
            val pending = ArrayDeque<Pending>()
            val roots = engine.getTableOfContents(document)
            for (index in roots.indices.reversed()) {
                pending.addLast(Pending(roots[index], 0))
            }

            // Iterative traversal avoids stack overflow on malformed/deeply nested outlines.
            // Reverse-pushing children preserves the document's original reading order.
            while (pending.isNotEmpty() && output.size < MAX_ENTRIES) {
                val current = pending.removeLast()
                val node = current.bookmark
                val title = node.title?.trim().orEmpty().take(MAX_TITLE_LENGTH)
                val destination = node.pageIdx.toInt()

                if (title.isNotEmpty()) {
                    output += PdfOutlineEntry(
                        title = title,
                        pageIndex = destination,
                        level = current.level
                    )
                }

                if (current.level < MAX_DEPTH && node.hasChildren()) {
                    val children = node.children
                    for (index in children.indices.reversed()) {
                        pending.addLast(Pending(children[index], current.level + 1))
                    }
                }
            }
            output
        } catch (_: Exception) {
            emptyList()
        } catch (_: StackOverflowError) {
            // PdfiumCore currently walks its native bookmark tree recursively before returning it.
            // A pathological outline should degrade to no TOC, not crash the reading process.
            emptyList()
        } catch (_: LinkageError) {
            // A missing/incompatible native ABI must not make an otherwise readable PDF fail.
            emptyList()
        } finally {
            val opened = document
            val pdfium = engine
            if (opened != null && pdfium != null) {
                runCatching { pdfium.closeDocument(opened) }
            }
            runCatching { descriptor?.close() }
        }
    }
}
