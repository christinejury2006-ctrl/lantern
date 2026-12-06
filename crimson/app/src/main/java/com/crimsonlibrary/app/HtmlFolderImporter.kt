package com.crimsonlibrary.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Converts an explicitly selected SAF tree to a verified retained HTML ZIP; never moves source files. */
object HtmlFolderImporter {
    suspend fun import(context: Context, tree: Uri, importer: LocalImporter): String = withContext(Dispatchers.IO) {
        val cache = File(context.cacheDir, "html-folder-import").apply { mkdirs() }
        val id = UUID.randomUUID().toString(); val archive = File(cache, "$id.zip")
        try {
            require(DocumentsContract.isTreeUri(tree)) { "Select an HTML folder" }
            val resolver = context.contentResolver
            val seen = mutableSetOf<String>(); val ids = mutableSetOf<String>(); var total = 0L; var count = 0
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                fun walk(parentId: String, prefix: String, depth: Int) {
                    require(depth <= 16 && ids.add(parentId)) { "Folder is too deep or contains a cycle" }
                    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
                    val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE)
                    val rows = resolver.query(children, columns, null, null, null) ?: error("Cannot list folder")
                    rows.use { cursor ->
                        while (cursor.moveToNext()) {
                            require(++count <= 1024) { "Too many folder entries" }
                            val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                            val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                            val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                            val sizeColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                            val documentId = cursor.getString(idColumn) ?: error("Missing document ID")
                            val name = cursor.getString(nameColumn) ?: error("Missing filename")
                            val mime = cursor.getString(mimeColumn).orEmpty()
                            require(name.length in 1..255 && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == ':' || it.code < 32 }) { "Unsafe folder name" }
                            val path = prefix + name; require(path.length <= 1024 && seen.add(path.lowercase(Locale.ROOT))) { "Duplicate or oversized folder path" }
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) walk(documentId, "$path/", depth + 1)
                            else {
                                val size = if (sizeColumn < 0 || cursor.isNull(sizeColumn)) -1 else cursor.getLong(sizeColumn)
                                require(size in 1..(16L * 1024 * 1024)) { "A file is empty, too large or has unknown size" }
                                total += size; require(total <= 128L * 1024 * 1024) { "Folder is too large" }
                                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
                                zip.putNextEntry(ZipEntry(path))
                                val first = resolver.openInputStream(uri) ?: error("Cannot read $name")
                                val copied = first.use { ImportBytes.copy(it, zip, 16L * 1024 * 1024) }
                                zip.closeEntry()
                                val after = resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use {
                                    val index = it.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                                    if (index >= 0 && it.moveToFirst() && !it.isNull(index)) it.getLong(index) else null
                                }
                                val second = resolver.openInputStream(uri) ?: error("Cannot verify $name")
                                SourceVerification.verify(size, after, copied, second, 16L * 1024 * 1024)
                            }
                        }
                    }
                }
                walk(rootId, "", 0)
            }
            require(archive.length() in 1..(64L * 1024 * 1024)) { "Folder archive exceeds 64 MB" }
            HtmlBundle.inspect(archive)
            importer.importFile(Uri.parse("content://${context.packageName}.html-folder/$id.zip"))
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { "Could not import HTML folder: ${e.message ?: "invalid folder"}" }
        finally { archive.delete() }
    }
}

/** Private one-shot bridge so folder archives use the same verified import and journal path. */
class HtmlFolderProvider : ContentProvider() {
    private fun file(uri: Uri): File {
        val name = requireNotNull(uri.lastPathSegment)
        require(name.matches(Regex("[0-9a-fA-F-]{36}\\.zip")))
        return File(requireNotNull(context).cacheDir, "html-folder-import/$name")
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/zip"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { val f = file(uri); addRow(arrayOf("HTML folder.zip", f.length())) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor { require(mode == "r"); return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
