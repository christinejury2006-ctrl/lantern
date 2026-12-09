package com.crimsonlibrary.app

import java.io.File

/** Resolve a stored relative cover path only inside the app's private cover directory. */
internal fun existingOwnedCover(filesDir: File, relativePath: String?): File? {
    if (relativePath.isNullOrBlank() || File(relativePath).isAbsolute) return null
    val root = File(filesDir, "covers").canonicalFile
    val candidate = File(filesDir, relativePath).canonicalFile
    return candidate.takeIf { it.parentFile == root && it.isFile }
}
