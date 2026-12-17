package com.crimsonlibrary.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class StorageSnapshot(
    val originalsBytes: Long,
    val coversBytes: Long,
    val databaseBytes: Long,
    val cacheBytes: Long,
    val recoveryBytes: Long,
    val originalCount: Int,
    val coverCount: Int,
    val recoveryCount: Int
) {
    val retainedBytes: Long get() = originalsBytes + coversBytes + databaseBytes + recoveryBytes
    val appFootprintBytes: Long get() = retainedBytes + cacheBytes
}

private data class FileMeasure(val bytes: Long = 0L, val count: Int = 0) {
    operator fun plus(other: FileMeasure) = FileMeasure(bytes + other.bytes, count + other.count)
}

private fun File.measureFiles(include: (File) -> Boolean = { true }): FileMeasure {
    if (!exists()) return FileMeasure()
    var result = FileMeasure()
    walkTopDown().forEach { file ->
        if (file.isFile && include(file)) result += FileMeasure(file.length(), 1)
    }
    return result
}

/** Hidden files in originals are journals, state markers or interrupted copies, not readable books. */
suspend fun inspectCrimsonStorage(filesDir: File, cacheDir: File, databaseFile: File): StorageSnapshot = withContext(Dispatchers.IO) {
    val originalsDir = File(filesDir, "originals")
    val originals = originalsDir.measureFiles { !it.name.startsWith(".") }
    val recovery = originalsDir.measureFiles { it.name.startsWith(".") }
    val coversDir = File(filesDir, "covers")
    val covers = coversDir.measureFiles { !it.name.startsWith(".") }
    val coverRecovery = coversDir.measureFiles { it.name.startsWith(".") }
    val database = databaseFile.measureFiles() +
        File(databaseFile.path + "-wal").measureFiles() +
        File(databaseFile.path + "-shm").measureFiles()
    val cache = cacheDir.measureFiles()
    val allRecovery = recovery + coverRecovery
    StorageSnapshot(originals.bytes, covers.bytes, database.bytes, cache.bytes, allRecovery.bytes,
        originals.count, covers.count, allRecovery.count)
}

private fun Long.asStorageSize(): String {
    if (this < 1024L) return "$this B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = this.toDouble()
    var unit = -1
    while (value >= 1024.0 && unit < units.lastIndex) { value /= 1024.0; unit++ }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
}

@Composable
fun StorageOverviewDialog(snapshot: StorageSnapshot?, loading: Boolean, error: String?, driveStatus: String, driveAuthorized: Boolean, verifiedCloudBytes: Long, remoteObjects: List<com.crimsonlibrary.app.storage.RemoteObject>, discoveryLoading: Boolean, onConnectDrive: () -> Unit, onRefreshDrive: () -> Unit, onRestoreRemote: (com.crimsonlibrary.app.storage.RemoteObject) -> Unit, onBackupLibraryState: () -> Unit = {}, libraryStateBusy: Boolean = false, onBackupQueue: () -> Unit, onRestoreQueue: () -> Unit, queueBusy: Boolean, editionConflictCount: Int, onReviewEditions: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Storage used on this device") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                when {
                    loading -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Measuring private library storage…", style = MaterialTheme.typography.bodySmall)
                    }
                    error != null -> {
                        Text("Storage could not be measured.", color = MaterialTheme.colorScheme.error)
                        Text(error, style = MaterialTheme.typography.bodySmall)
                    }
                    snapshot == null -> Text("Storage information is unavailable.", style = MaterialTheme.typography.bodySmall)
                    else -> {
                        Text(snapshot.appFootprintBytes.asStorageSize(), style = MaterialTheme.typography.headlineMedium)
                        Text("Estimated Crimson-managed files, database and cache.", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        Text(if (driveAuthorized) "Google Drive permission granted" else "Google Drive: not authorized", color = if (driveAuthorized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
                        Text(driveStatus, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = onConnectDrive, modifier = Modifier.fillMaxWidth()) {
                            Text(if (driveAuthorized) "Refresh Google Drive permission" else "Authorize Google Drive")
                        }
                        Button(onClick = onRefreshDrive, enabled = driveAuthorized && !discoveryLoading, modifier = Modifier.fillMaxWidth()) {
                            if (discoveryLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Text("Discover cloud library")
                        }
                        if (editionConflictCount > 0) {
                            Button(onClick = onReviewEditions, modifier = Modifier.fillMaxWidth()) { Text("Review $editionConflictCount edition differences") }
                        }
                        Button(onClick = onBackupLibraryState, enabled = driveAuthorized && !libraryStateBusy, modifier = Modifier.fillMaxWidth()) {
                            if (libraryStateBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Text("Back up library organization")
                        }
                        Text("Collections, saved recommendations, dismissals and edition links are stored separately from individual book files.", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        Text("Listening queue backup", style = MaterialTheme.typography.titleSmall)
                        Text("Back up the queue separately from audiobooks. Restore can download missing verified audiobook sources after cloud library discovery.", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = onBackupQueue, enabled = driveAuthorized && !queueBusy, modifier = Modifier.fillMaxWidth()) { Text("Back up listening queue") }
                        Button(onClick = onRestoreQueue, enabled = driveAuthorized && !queueBusy, modifier = Modifier.fillMaxWidth()) { Text("Restore listening queue") }
                        if (queueBusy) Text("Working on listening queue…", style = MaterialTheme.typography.bodySmall)
                        if (remoteObjects.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text("Discovered in Google Drive (${remoteObjects.size})", style = MaterialTheme.typography.titleSmall)
                            Text("These are cloud records only. Discovery does not download or restore their files.", style = MaterialTheme.typography.bodySmall)
                            remoteObjects.take(30).forEach { remote ->
                                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                    Text(remote.displayName, style = MaterialTheme.typography.bodyMedium)
                                    Text("${remote.sizeBytes.asStorageSize()} · ${remote.mimeType} · not restored", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(onClick = { onRestoreRemote(remote) }) { Text("Restore to this phone") }
                                }
                            }
                            if (remoteObjects.size > 30) Text("${remoteObjects.size - 30} more cloud items not shown here.", style = MaterialTheme.typography.labelSmall)
                        }
                        Text("You can back up individual books from their details. Crimson verifies the remote copy before recording it. Cloud discovery and verified restore are now available for recognised formats. Safe local-copy removal is available only after Crimson independently verifies both the remote original and the latest catalogue manifest.", style = MaterialTheme.typography.bodySmall)
                        Text("Imported originals remain in private app storage until you explicitly remove a verified local copy. Backups start from book details; Crimson never removes the local original automatically.", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(16.dp))
                        StorageLine("Verified Google Drive copies", verifiedCloudBytes, "Remote storage, not counted against phone storage")
                        StorageLine("Imported originals", snapshot.originalsBytes, snapshot.originalCount.toString() + " files")
                        StorageLine("Book covers", snapshot.coversBytes, snapshot.coverCount.toString() + " files")
                        StorageLine("Library database", snapshot.databaseBytes, "Database and SQLite journal files")
                        StorageLine("App cache", snapshot.cacheBytes, "Re-creatable cached data")
                        StorageLine("Import recovery files", snapshot.recoveryBytes, snapshot.recoveryCount.toString() + " hidden recovery files")
                        Spacer(Modifier.height(12.dp))
                        Text("Imported originals are kept in private app storage. Clearing app data or uninstalling Crimson can remove them. Cache is separate and may be recreated.", style = MaterialTheme.typography.bodySmall)
                        if (snapshot.recoveryBytes > 0L) {
                            Spacer(Modifier.height(8.dp))
                            Text("Import recovery files are present. Let Crimson complete import recovery before attempting manual cleanup.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                // Read-only identity of the installed build, so the exact values to register in
                // Google Cloud (Android OAuth client / Android-restricted API key) can be read
                // straight off this screen on the phone. Nothing here is secret or stored.
                val context = androidx.compose.ui.platform.LocalContext.current
                val identity = androidx.compose.runtime.remember {
                    runCatching { com.crimsonlibrary.app.discovery.googleBooksAndroidHeaders(context) }.getOrDefault(emptyMap())
                }
                Spacer(Modifier.height(12.dp))
                Text("Google Cloud app identity (this install)", style = MaterialTheme.typography.titleSmall)
                Text("Package: ${context.packageName}", style = MaterialTheme.typography.bodySmall)
                Text("Signing cert SHA-1: ${identity["X-Android-Cert"] ?: "unavailable"}", style = MaterialTheme.typography.bodySmall)
                Text("Register package + SHA-1 in Google Cloud → APIs & Services → Credentials → Android OAuth client (project from .firebaserc).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun StorageLine(label: String, bytes: Long, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(bytes.asStorageSize(), style = MaterialTheme.typography.bodyMedium)
    }
}
