package com.crimsonlibrary.app

import java.io.File
import java.io.FileOutputStream
import java.util.Properties

enum class ImportState { PENDING, COPYING, VERIFYING, COMMITTED, FAILED, RECOVERABLE }
/** Advisory on-disk state: it never authorizes a book record without its verified journal. */
object ImportStateLog {
    fun valid(from: ImportState, to: ImportState): Boolean = when (from) {
        ImportState.PENDING -> to in setOf(ImportState.COPYING, ImportState.FAILED, ImportState.RECOVERABLE)
        ImportState.COPYING -> to in setOf(ImportState.VERIFYING, ImportState.FAILED, ImportState.RECOVERABLE)
        ImportState.VERIFYING -> to in setOf(ImportState.COMMITTED, ImportState.FAILED, ImportState.RECOVERABLE)
        ImportState.RECOVERABLE -> to in setOf(ImportState.VERIFYING, ImportState.COMMITTED, ImportState.FAILED)
        ImportState.FAILED -> to == ImportState.RECOVERABLE
        ImportState.COMMITTED -> false
    }
    fun write(root: File, id: String, state: ImportState) {
        ImportJournal.path(root, id) // checks path component
        val temp = File(root, ".$id.state-tmp")
        val target = File(root, ".$id.state")
        FileOutputStream(temp).use { out ->
            Properties().apply { setProperty("state", state.name) }.store(out, "Crimson import state v1")
            out.fd.sync()
        }
        check(temp.renameTo(target)) { "Cannot record import state" }
    }
}
