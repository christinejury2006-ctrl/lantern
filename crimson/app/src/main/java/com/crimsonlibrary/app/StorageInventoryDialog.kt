package com.crimsonlibrary.app

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun StorageInventoryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf<StorageInventory.Snapshot?>(null) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try { snapshot = withContext(Dispatchers.IO) { StorageInventory.scan(context.filesDir, context.cacheDir) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    fun bytes(value: Long) = String.format(Locale.getDefault(), "%.1f MiB", value / (1024.0 * 1024.0))
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Local storage snapshot") }, text = {
        Column {
            val data = snapshot
            when {
                error -> Text("Could not inspect local storage. No files were changed.")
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
