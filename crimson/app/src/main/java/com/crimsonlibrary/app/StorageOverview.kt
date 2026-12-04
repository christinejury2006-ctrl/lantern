package com.crimsonlibrary.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class StorageSnapshot(
    val originalsBytes: Long,
    val coversBytes: Long,
    val cacheBytes: Long,
    val pendingBytes: Long,
    val originalCount: Int,
    val coverCount: Int,
    val cacheCount: Int
) {
    val retainedBytes: Long get() = originalsBytes + coversBytes + pendingBytes
    val appFootprintBytes: Long get() = retainedBytes + cacheBytes
}

private fun File.measureFiles(): Pair<Long, Int> {
    if (!exists()) return 0L to 0
    var bytes = 0L
    var count = 0
    walkTopDown().forEach { file ->
        if (file.isFile) {
            bytes += file.length()
            count++
        }
    }
    return bytes to count
}

suspend fun inspectCrimsonStorage(filesDir: File, cacheDir: File): StorageSnapshot = withContext(Dispatchers.IO) {
    val originals = File(filesDir, "originals").measureFiles()
    val covers = File(filesDir, "covers").measureFiles()
    val cache = cacheDir.measureFiles()
    val pending = filesDir.listFiles()?.filter { it.isFile && (it.name.endsWith(".pending") || it.name.endsWith(".journal-tmp")) }
        ?.sumOf { it.length() } ?: 0L
    StorageSnapshot(originals.first, covers.first, cache.first, pending, originals.second, covers.second, cache.second)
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
fun StorageOverviewDialog(snapshot: StorageSnapshot?, loading: Boolean, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Storage used by Crimson") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (loading || snapshot == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Measuring private library storage…", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(snapshot.appFootprintBytes.asStorageSize(), style = MaterialTheme.typography.headlineMedium)
                    Text("Estimated files and cache currently visible to Crimson.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(16.dp))
                    StorageLine("Original imported files", snapshot.originalsBytes, "\${snapshot.originalCount} files")
                    StorageLine("Book covers", snapshot.coversBytes, "\${snapshot.coverCount} files")
                    StorageLine("App cache", snapshot.cacheBytes, "\${snapshot.cacheCount} files")
                    StorageLine("Pending import journals", snapshot.pendingBytes, "Recovery metadata")
                    Spacer(Modifier.height(12.dp))
                    Text("Original books are kept in private app storage. Clearing app data or uninstalling Crimson can remove them. Cache is separate from your imported originals.", style = MaterialTheme.typography.bodySmall)
                    if (snapshot.pendingBytes > 0L) {
                        Spacer(Modifier.height(8.dp))
                        Text("Pending recovery metadata was found. Crimson should finish recovery before you attempt manual file cleanup.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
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
