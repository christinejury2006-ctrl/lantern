package com.crimsonlibrary.app

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

@Composable
fun StorageInventoryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf<StorageInventory.Snapshot?>(null) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            // The scanner has its own entry/depth/time budget, but filesystem calls can
            // themselves stall. Bound the UI wait as well and interrupt the IO worker
            // on timeout so the dialog never spins forever.
            val measured = withTimeoutOrNull(8_000L) {
                runInterruptible(Dispatchers.IO) {
                    StorageInventory.scan(
                        context.filesDir,
                        context.cacheDir,
                        maxEntries = 20_000,
                        maxDepth = 32,
                        maxDurationMs = 2_000
                    )
                }
            }
            if (measured == null) error = true else snapshot = measured
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        }
    }
    fun bytes(value: Long) = String.format(Locale.getDefault(), "%.1f MiB", value / (1024.0 * 1024.0))
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Local storage snapshot") }, text = {
        Column {
            val data = snapshot
            when {
                error -> Text("Could not finish measuring local storage in time. No files were changed. Close active imports or downloads and try again.")
                data == null -> Text("Measuring app files…")
                else -> {
                    Text("Originals and retained import stages: ${bytes(data.originals)}")
                    Text("Covers: ${bytes(data.covers)}")
                    Text("Other app files: ${bytes(data.otherFiles)}")
                    Text("Cache, including extracted books and audio: ${bytes(data.cache)}")
                    if (data.incomplete) Text("Some entries could not be measured; these figures are incomplete.")
                    Text("Approximate snapshot, not a storage limit. Database, preferences and system overhead are excluded; files may change while measuring. Nothing is deleted.")
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}
