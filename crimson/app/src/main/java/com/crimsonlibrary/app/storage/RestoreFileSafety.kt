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


/** Reject a Drive payload that changed after the library discovery snapshot was read. */
internal fun validateDownloadedOriginal(discovered: RemoteObject, downloaded: RemoteObject) {
    require(discovered.objectType == "original" && downloaded.objectType == "original") {
        "The selected Drive item is not a book original."
    }
    require(discovered.providerId == downloaded.providerId &&
        discovered.objectId == downloaded.objectId &&
        discovered.objectKey == downloaded.objectKey) {
        "The Drive object identity changed after discovery; no book was restored."
    }
    require(downloaded.verified) { "The downloaded Drive original was not verified." }
    val expectedSha = discovered.sha256?.takeIf { it.matches(Regex("(?i)^[a-f0-9]{64}$")) }
        ?: error("The discovered Drive original has no valid SHA-256 checksum.")
    require(downloaded.sizeBytes == discovered.sizeBytes &&
        downloaded.sha256.equals(expectedSha, ignoreCase = true)) {
        "The Drive original changed after discovery; no book was restored."
    }
}

/** Metadata/cover downloads must still be the exact objects seen during listing. */
internal fun validateDownloadedAuxiliary(expected: RemoteObject, actual: RemoteObject, type: String) {
    require(type == "manifest" || type == "cover")
    require(expected.objectType == type && actual.objectType == type && actual.verified &&
        expected.providerId == actual.providerId && expected.objectId == actual.objectId &&
        expected.objectKey == actual.objectKey && expected.sizeBytes == actual.sizeBytes &&
        expected.sizeBytes > 0 && expected.sha256?.matches(Regex("(?i)^[a-f0-9]{64}$")) == true &&
        expected.sha256.equals(actual.sha256, ignoreCase = true)) {
        "The Drive $type changed after discovery; its metadata was not restored."
    }
}
