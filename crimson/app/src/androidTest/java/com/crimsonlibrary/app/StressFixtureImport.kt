package com.crimsonlibrary.app

import android.net.Uri

/** Tests explicitly consent only when the real import policy requests it; the 1 GiB block remains enforced. */
internal suspend fun importStressFixture(importer: LocalImporter, uri: Uri): String {
    val first = importer.importFile(uri)
    return if (first.startsWith("Storage confirmation required:")) {
        importer.importFile(uri, allowOverBudget = true)
    } else first
}
