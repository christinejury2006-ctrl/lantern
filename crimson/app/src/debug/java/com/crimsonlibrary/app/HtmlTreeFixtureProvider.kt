package com.crimsonlibrary.app

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import java.io.File

/** Debug-only SAF provider used to exercise actual document-tree import. */
class HtmlTreeFixtureProvider : DocumentsProvider() {
    private val base: File get() = File(requireNotNull(context).cacheDir, "html-tree-fixture").canonicalFile
    override fun onCreate() = true
    private fun item(id: String): File {
        require(id == "root" || id.startsWith("root/"))
        val file = File(base, id.removePrefix("root").removePrefix("/")).canonicalFile
        require(file == base || file.path.startsWith(base.path + File.separator))
        return file
    }
    private fun cursor() = MatrixCursor(arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_FLAGS))
    private fun add(cursor: MatrixCursor, file: File, id: String) {
        val name = if (file.name == "unsafe") "../unsafe" else if (id == "root") "Fixture" else file.name
        cursor.addRow(arrayOf(id, name, if (file.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", if (file.isDirectory) null else file.length(), 0))
    }
    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID, DocumentsContract.Root.COLUMN_DOCUMENT_ID, DocumentsContract.Root.COLUMN_TITLE)).apply { addRow(arrayOf("root", "root", "Fixture")) }
    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor = cursor().apply { add(this,item(documentId),documentId) }
    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor = cursor().apply {
        item(parentDocumentId).listFiles()?.sortedBy { it.name }?.forEach { child -> add(this,child,"$parentDocumentId/${child.name}") }
    }
    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        require(mode == "r"); return ParcelFileDescriptor.open(item(documentId), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun isChildDocument(parentDocumentId: String, documentId: String) = documentId.startsWith("$parentDocumentId/")
}
