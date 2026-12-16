package com.crimsonlibrary.app.storage

import java.io.File

/** Claim a previously unoccupied destination without replacing an existing file or directory. */
internal fun claimRestoreDestination(target: File) {
    check(target.createNewFile()) { "A local file already occupies this library path; it was retained." }
}

/** Publish verified staging bytes without removing or overwriting an existing original. */
internal fun publishRestoredFile(staging: File, target: File) {
    require(staging.isFile) { "The verified staging file is missing." }
    // Android app sandboxes and some filesystems reject hard links. Claim the
    // destination with O_EXCL semantics before copying so an existing original
    // can never be replaced, even when publication races another writer.
    check(target.createNewFile()) {
        "A local file already occupies this library path; it was retained."
    }
    try {
        staging.inputStream().use { input ->
            java.io.FileOutputStream(target).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
        }
        check(target.length() == staging.length()) {
            "The restored file copy was incomplete."
        }
    } catch (failure: Throwable) {
        // Remove only the destination this call exclusively created. The verified
        // staging source remains available for retry or manual recovery.
        target.delete()
        throw failure
    }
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

/** Metadata, cover, and global-state downloads must still be the exact objects seen during listing. */
internal fun validateDownloadedAuxiliary(expected: RemoteObject, actual: RemoteObject, type: String) {
    require(type == "manifest" || type == "cover" || type == GoogleDriveStorageProvider.LIBRARY_STATE_TYPE)
    require(expected.objectType == type && actual.objectType == type && actual.verified &&
        expected.providerId == actual.providerId && expected.objectId == actual.objectId &&
        expected.objectKey == actual.objectKey && expected.sizeBytes == actual.sizeBytes &&
        expected.sizeBytes > 0 && expected.sha256?.matches(Regex("(?i)^[a-f0-9]{64}$")) == true &&
        expected.sha256.equals(actual.sha256, ignoreCase = true)) {
        "The Drive $type changed after discovery; its metadata was not restored."
    }
}
