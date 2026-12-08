package com.crimsonlibrary.app.storage

import java.io.File

/** Claim a previously unoccupied destination without replacing an existing file or directory. */
internal fun claimRestoreDestination(target: File) {
    check(target.createNewFile()) { "A local file already occupies this library path; it was retained." }
}

/** Publish verified staging bytes without removing or overwriting an existing original. */
internal fun publishRestoredFile(staging: File, target: File) {
    require(staging.isFile) { "The verified staging file is missing." }
    // A hard link is atomic and fails if the target exists; unlike renameTo it
    // cannot replace a file created between the existence check and publication.
    // Staging and originals are app-private on the same filesystem. If linking is
    // unsupported or crosses filesystems, fail safely and retain the original.
    java.nio.file.Files.createLink(target.toPath(), staging.toPath())
}
