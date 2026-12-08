package com.crimsonlibrary.app.storage

/** Checks the just-fetched Drive metadata against the snapshot used for budget approval. */
internal fun validateOriginalMetadataSnapshot(expected: RemoteObject, current: RemoteObject) {
    val hash = expected.sha256?.takeIf { it.matches(Regex("(?i)^[a-f0-9]{64}$")) }
        ?: error("The cloud snapshot has no valid SHA-256 checksum.")
    require(expected.providerId == GoogleDriveStorageProvider.PROVIDER_ID &&
        current.providerId == expected.providerId && expected.objectType == "original" &&
        current.objectType == expected.objectType && expected.objectId.isNotBlank() &&
        expected.objectId == current.objectId && expected.objectKey.isNotBlank() &&
        expected.objectKey == current.objectKey && expected.sizeBytes > 0L &&
        expected.sizeBytes == current.sizeBytes && current.sha256.equals(hash, ignoreCase = true)) {
        "The Drive object changed after its storage budget was assessed. Refresh the cloud library and try again."
    }
}
