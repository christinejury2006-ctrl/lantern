package com.crimsonlibrary.app

import android.webkit.WebView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.util.UUID

/** Shared controls for standalone HTML and retained bundles. Positions are WebView pixel offsets. */
@Composable
fun HtmlControls(book: ShelfItem, web: WebView?, locator: String? = null, onBookmark: ((Bookmark) -> Unit)? = null, onTheme: (Boolean) -> Unit, onZoom: (Int) -> Unit) {
    val context = LocalContext.current
    val dao = remember { LibraryDatabase.get(context).library() }
    val bookmarks by dao.bookmarks(book.id).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var show by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val prefs = remember { context.getSharedPreferences("html-reader", 0) }
    var zoom by remember { mutableIntStateOf(prefs.getInt("zoom", 100).coerceIn(70, 180)) }
    var theme by remember { mutableStateOf(prefs.getString("theme", "Light") ?: "Light") }
    val dark = theme == "Dark" || (theme == "System" && androidx.compose.foundation.isSystemInDarkTheme())
    LaunchedEffect(web, zoom) { onZoom(zoom) }
    LaunchedEffect(web, dark) { onTheme(dark) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = { zoom = (zoom - 10).coerceAtLeast(70); prefs.edit().putInt("zoom", zoom).apply() }, enabled = zoom > 70) { Text("A−") }
        TextButton(onClick = { zoom = (zoom + 10).coerceAtMost(180); prefs.edit().putInt("zoom", zoom).apply() }, enabled = zoom < 180) { Text("A+") }
        TextButton(enabled = web != null, onClick = {
            val position = web?.scrollY ?: return@TextButton
            scope.launch { try { dao.addBookmark(Bookmark(UUID.randomUUID().toString(), book.id, position, if (locator != null) "Position $position · ${locator.substringAfterLast('/')}" else "Position $position", locator = locator)); status = "Bookmark saved" } catch (_: Exception) { status = "Could not save bookmark" } }
        }) { Text("Bookmark") }
        TextButton(onClick = { show = true }) { Text("Bookmarks") }
    }
    TextButton(onClick = { theme = when (theme) { "Light" -> "Dark"; "Dark" -> "System"; else -> "Light" }; prefs.edit().putString("theme", theme).apply() }) { Text("Theme: $theme") }
    status?.let { Text(it, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelSmall) }
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text("Bookmarks") }, text = {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            if (bookmarks.isEmpty()) Text("No bookmarks yet")
            bookmarks.forEach { mark ->
                Row {
                    TextButton(enabled = web != null, onClick = { if (onBookmark != null) onBookmark(mark) else web?.scrollTo(0, mark.position); show = false }, modifier = Modifier.weight(1f)) { Text(mark.label) }
                    TextButton(onClick = { scope.launch { try { dao.removeBookmark(mark.id, book.id) } catch (_: Exception) { status = "Could not remove bookmark" } } }) { Text("Remove") }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { show = false }) { Text("Close") } })
}
