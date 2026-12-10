package com.crimsonlibrary.app

import java.io.File

/** Resolve a stored relative cover path only inside the app's private cover directory. */
internal fun existingOwnedCover(filesDir: File, relativePath: String?): File? {
    if (relativePath.isNullOrBlank() || File(relativePath).isAbsolute) return null
    val root = File(filesDir, "covers").canonicalFile
    val candidate = File(filesDir, relativePath).canonicalFile
    return candidate.takeIf { it.parentFile == root && it.isFile }
}

/** Formats supported by cover import, cloud restore, and the shelf renderer. */
internal fun isSupportedOwnedCoverPath(relativePath: String?): Boolean =
    relativePath?.matches(
        Regex("covers/[0-9a-fA-F-]{36}\\.(png|jpe?g|webp|gif)", RegexOption.IGNORE_CASE)
    ) == true
