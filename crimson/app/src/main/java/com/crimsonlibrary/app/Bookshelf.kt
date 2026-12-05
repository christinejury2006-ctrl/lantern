package com.crimsonlibrary.app

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val rose = Color(0xFFE1A0AA)

@Composable
private fun Choice(label: String, selected: String, options: List<String>, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("$label: $selected ▾", maxLines = 1) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { value -> DropdownMenuItem(text = { Text(value) }, onClick = { onSelected(value); expanded = false }) }
        }
    }
}

@Composable
fun LibraryShelf(books: List<ShelfItem>, query: String, damaged: Set<String>, filesDir: File,
    collections: List<LibraryCollection>, memberships: List<CollectionBook>, onSelect: (ShelfItem) -> Unit) {
    var listMode by rememberSaveable { mutableStateOf(false) }
    var sorting by rememberSaveable { mutableStateOf("Recent") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var collectionId by rememberSaveable { mutableStateOf("") }
    val selectedCollection = collections.firstOrNull { it.id == collectionId }
    val collectionNames = collections.associate { it.id to it.name }
    val namesByBook = memberships.groupBy { it.bookId }.mapValues { (_, members) -> members.mapNotNull { collectionNames[it.collectionId] } }
    val visible = books.filter { CatalogueRules.matchesSearch(query, it.title, it.author, it.series, it.format, namesByBook[it.id].orEmpty()) &&
        (selectedCollection == null || memberships.any { member -> member.bookId == it.id && member.collectionId == selectedCollection.id }) &&
        (filter == "All" || (filter == "Reading" && it.status == "READING") || it.format == filter) }
        .let { filtered -> when (sorting) {
            "Title" -> filtered.sortedBy { it.title.lowercase() }
            "Author" -> filtered.sortedBy { it.author.lowercase() }
            "Series" -> filtered.sortedWith(compareBy<ShelfItem> { it.series.ifBlank { "\uffff" }.lowercase() }.thenBy { it.seriesNumber ?: Int.MAX_VALUE }.thenBy { it.title.lowercase() })
            else -> filtered.sortedByDescending { it.importedAt }
        } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Choice("Sort", sorting, listOf("Recent", "Title", "Author", "Series")) { sorting = it }
        Choice("Filter", filter, listOf("All", "Reading", "EPUB", "PDF", "DOCX", "MOBI", "AUDIO", "AUDIO_BUNDLE", "TXT", "HTML", "HTML_BUNDLE")) { filter = it }
        TextButton(onClick = { listMode = !listMode }) { Text(if (listMode) "Grid" else "List") }
    }
    if (collections.isNotEmpty()) {
        var open by remember { mutableStateOf(false) }
        Box {
            TextButton(onClick = { open = true }, modifier = Modifier.testTag("collection-filter")) { Text("Collection: ${selectedCollection?.name ?: "All"} ▾") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("All collections") }, onClick = { collectionId = ""; open = false })
                collections.forEach { collection -> DropdownMenuItem(text = { Text(collection.name) }, onClick = { collectionId = collection.id; open = false }) }
            }
        }
    }
    Text("${visible.size} ${if (visible.size == 1) "book" else "books"}", modifier = Modifier.testTag("shelf-count"), color = rose, style = MaterialTheme.typography.labelSmall)
    if (visible.isEmpty()) {
        Text(if (books.isEmpty()) "Your shelf is empty. Import books from your device to begin." else "No books match these filters.", Modifier.padding(top = 20.dp))
    } else {
        // Recreate the lazy layout when the result set changes. Without this, a previously
        // composed card can remain in the semantics/layout even after the count is updated.
        key(query, filter, sorting, listMode, collectionId) {
        LazyVerticalGrid(columns = GridCells.Fixed(if (listMode) 1 else 2), modifier = Modifier.testTag("shelf-grid"), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(visible, key = { it.id }) { book ->
                Card(Modifier.fillMaxWidth().clickable { onSelect(book) }, shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF271E2B))) {
                    if (listMode) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(book, filesDir, Modifier.width(65.dp).height(94.dp))
                            Column(Modifier.weight(1f).padding(start = 14.dp)) { BookText(book, book.id in damaged) }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                            Cover(book, filesDir, Modifier.fillMaxWidth().height(180.dp))
                            Spacer(Modifier.height(10.dp))
                            BookText(book, book.id in damaged)
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun BookText(book: ShelfItem, damaged: Boolean) {
    Text(book.title, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (book.series.isNotBlank()) Text(book.series + (book.seriesNumber?.let { " · #$it" } ?: ""), color = rose, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    Text(book.author, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(if (damaged) "FILE MISSING OR CHANGED" else if (book.format == "AUDIO") "AUDIOBOOK" else "${book.format} · ${if (book.status == "READING") "Reading" else "Unread"}", color = rose, style = MaterialTheme.typography.labelSmall)
}

@Composable
fun Cover(book: ShelfItem, filesDir: File, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, book.coverPath) {
        value = withContext(Dispatchers.IO) {
            book.coverPath?.takeIf { it.matches(Regex("covers/[0-9a-fA-F-]{36}\\.png")) }
                ?.let { path -> runCatching { BitmapFactory.decodeFile(File(filesDir, path).path) }.getOrNull() }
        }
    }
    Box(modifier.background(Color(0xFF613D4D), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), contentDescription = "Cover of ${book.title}", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✿", color = rose, style = MaterialTheme.typography.headlineSmall)
            Text(book.title, color = Color(0xFFFFE4D8), fontFamily = FontFamily.Serif, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
