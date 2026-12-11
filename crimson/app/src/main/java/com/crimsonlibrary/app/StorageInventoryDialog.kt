package com.crimsonlibrary.app

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun StorageInventoryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val handler = remember { Handler(Looper.getMainLooper()) }
    var snapshot by remember { mutableStateOf<StorageInventory.Snapshot?>(null) }
    var error by remember { mutableStateOf(false) }
    // Guards against a worker that never returns: the dialog must always leave the
    // "measuring" state, and a plain looper post cannot be starved by a suspended
    // coroutine the way withTimeoutOrNull around the worker can.
    var resolved by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val watchdog = Runnable { if (!resolved) error = true }
        handler.postDelayed(watchdog, 9_000L)
        try {
            snapshot = withContext(Dispatchers.IO) {
                StorageInventory.scan(
                    context.filesDir,
                    context.cacheDir,
                    maxEntries = 20_000,
                    maxDepth = 32,
                    maxDurationMs = 2_000
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Failures of any kind (including OOM/StackOverflow inside a filesystem walk)
            // resolve the dialog instead of leaving it measuring forever.
            error = true
        } finally {
            resolved = true
            handler.removeCallbacks(watchdog)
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
