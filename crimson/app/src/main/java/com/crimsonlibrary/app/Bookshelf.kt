package com.crimsonlibrary.app

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnScope.LibraryShelf(books: List<ShelfItem>, query: String, damaged: Set<String>, filesDir: File,
    collections: List<LibraryCollection>, memberships: List<CollectionBook>, onSelect: (ShelfItem) -> Unit,
    shelfView: String = "Library", onBulkAction: (List<ShelfItem>, String) -> Unit = { _, _ -> },
    emptyMessage: String = "Your shelf is empty. Import books from your device to begin.") {
    var listMode by rememberSaveable { mutableStateOf(false) }
    var sorting by rememberSaveable { mutableStateOf("Recent") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var readingState by rememberSaveable { mutableStateOf("All") }
    var collectionId by rememberSaveable { mutableStateOf("") }
    var duplicatesOnly by rememberSaveable { mutableStateOf(false) }
    var selectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var previousShelfView by remember { mutableStateOf(shelfView) }
    LaunchedEffect(shelfView) {
        if (previousShelfView != shelfView) {
            selectedIds = emptySet()
            selectionMode = false
            previousShelfView = shelfView
        }
    }
    val selectedCollection = collections.firstOrNull { it.id == collectionId }
    val duplicateEvidence = remember(books) {
        LibraryCatalogue.possibleDuplicateGroups(books).flatMap { group ->
            val label = LibraryCatalogue.duplicateEvidenceLabel(group)
            group.map { it.id to label }
        }.toMap()
    }
    val duplicateIds = duplicateEvidence.keys
    val catalogued = LibraryCatalogue.filterAndSort(books, query, filter, readingState, collectionId, memberships, sorting, collections)
    val visible = if (duplicatesOnly) catalogued.filter { it.id in duplicateIds } else catalogued

    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
        Image(painter = painterResource(R.drawable.crimson_rich_blossoms), contentDescription = null,
            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter, alpha = 0.88f)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("shelf-controls"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Choice("Sort", sorting, listOf("Recent", "Last opened", "Title", "Author", "Publisher", "Language", "Series", "Progress")) { sorting = it }
                Choice("Format", filter, listOf("All", "EPUB", "PDF", "MOBI", "Comics", "AUDIO")) { filter = it }
                TextButton(onClick = { listMode = !listMode }) { Text(if (listMode) "Shelf" else "List") }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Choice("Status", readingState, listOf("All", "Unread", "Reading", "Finished")) { readingState = it }
                TextButton(onClick = { duplicatesOnly = !duplicatesOnly }, modifier = Modifier.testTag("possible-duplicates")) {
                    Text((if (duplicatesOnly) "All books" else "Possible duplicates") + " (" + duplicateIds.size + ")")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { selectionMode = !selectionMode; selectedIds = emptySet() }, modifier = Modifier.testTag("shelf-select-mode")) { Text(if (selectionMode) "Done" else "Select") }
            }
            if (selectionMode) {
                val selectedBooks = visible.filter { it.id in selectedIds }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(selectedBooks.size.toString() + " selected", modifier = Modifier.testTag("bulk-selected-count"), style = MaterialTheme.typography.labelSmall, color = rose)
                    when (shelfView) {
                        "Archive" -> {
                            TextButton(onClick = { onBulkAction(selectedBooks, "COLLECTIONS"); selectedIds = emptySet(); selectionMode = false }, enabled = selectedBooks.isNotEmpty(), modifier = Modifier.testTag("bulk-collections")) { Text("Collections") }
                            TextButton(onClick = { onBulkAction(selectedBooks, "RESTORE_ARCHIVE"); selectedIds = emptySet(); selectionMode = false }, enabled = selectedBooks.isNotEmpty()) { Text("Restore") }
                            TextButton(onClick = { onBulkAction(selectedBooks, "TRASH"); selectedIds = emptySet(); selectionMode = false }, enabled = selectedBooks.isNotEmpty()) { Text("Trash") }
                        }
                        "Trash" -> TextButton(onClick = { onBulkAction(selectedBooks, "RESTORE_TRASH"); selectedIds = emptySet(); selectionMode = false }, enabled = selectedBooks.isNotEmpty()) { Text("Restore") }
                        else -> {
                            TextButton(onClick = { onBulkAction(selectedBooks, "COLLECTIONS"); selectedIds = emptySet(); selectionMode = false }, enabled = selectedBooks.isNotEmpty(), modifier = Modifier.testTag("bulk-collections")) { Text("Collections") }
                            TextButton(onClick = { onBulkAction(selectedBooks, "ARCHIVE"); selectedIds = emptySet(); selectionMode = false }, enabled = selectedBooks.isNotEmpty(), modifier = Modifier.testTag("bulk-archive")) { Text("Archive") }
                            TextButton(onClick = { onBulkAction(selectedBooks, "TRASH"); selectedIds = emptySet(); selectionMode = false }, enabled = selectedBooks.isNotEmpty()) { Text("Trash") }
                        }
                    }
                }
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
            Text(visible.size.toString() + " " + if (visible.size == 1) "book" else "books",
                modifier = Modifier.testTag("shelf-count"), color = rose, style = MaterialTheme.typography.labelSmall)
            if (visible.isEmpty()) {
                Text(when {
                    books.isEmpty() -> emptyMessage
                    duplicatesOnly -> "No possible duplicate editions were found in this view."
                    else -> "No books match these filters."
                }, Modifier.padding(top = 20.dp))
            } else {
                key(query, filter, readingState, sorting, listMode, collectionId, duplicatesOnly) {
                    if (listMode) {
                        LazyColumn(modifier = Modifier.weight(1f).testTag("shelf-grid"),
                            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(visible.size, key = { visible[it].id }) { index ->
                                val book = visible[index]
                                val isSelected = book.id in selectedIds
                                Card(onClick = {
                                    if (selectionMode) selectedIds = if (isSelected) selectedIds - book.id else selectedIds + book.id
                                    else onSelect(book)
                                }, modifier = Modifier.fillMaxWidth().testTag("book-card-${book.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = if (isSelected) androidx.compose.foundation.BorderStroke(2.dp, rose) else null,
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF271E2B))) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (selectionMode) Checkbox(checked = isSelected,
                                            onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + book.id else selectedIds - book.id })
                                        Cover(book, filesDir, Modifier.width(65.dp).height(94.dp))
                                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                            BookText(book, book.id in damaged, duplicateEvidence[book.id])
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val shelves = visible.chunked(3)
                        LazyColumn(modifier = Modifier.weight(1f).testTag("shelf-grid"),
                            contentPadding = PaddingValues(top = 12.dp, bottom = 30.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(shelves.size, key = { shelves[it].first().id }) { shelfIndex ->
                                val shelfBooks = shelves[shelfIndex]
                                Box(Modifier.fillMaxWidth().height(238.dp)) {
                                    Canvas(Modifier.fillMaxWidth().height(30.dp).align(Alignment.BottomCenter)) {
                                        val board = Path().apply {
                                            moveTo(0f, size.height * 0.22f)
                                            quadraticBezierTo(size.width * 0.5f, -size.height * 0.12f, size.width, size.height * 0.22f)
                                            lineTo(size.width, size.height * 0.78f)
                                            quadraticBezierTo(size.width * 0.5f, size.height * 1.12f, 0f, size.height * 0.78f)
                                            close()
                                        }
                                        drawPath(board, Brush.verticalGradient(listOf(Color(0xFF9A6847), Color(0xFF573426))))
                                        drawLine(Color(0xFFD6A078), Offset(0f, size.height * 0.24f),
                                            Offset(size.width, size.height * 0.24f), strokeWidth = 2.dp.toPx())
                                        drawLine(Color(0xFF321E1A), Offset(0f, size.height * 0.82f),
                                            Offset(size.width, size.height * 0.82f), strokeWidth = 2.dp.toPx())
                                    }
                                    Row(Modifier.fillMaxSize().padding(bottom = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Bottom) {
                                        shelfBooks.forEachIndexed { bookIndex, book ->
                                            val isSelected = book.id in selectedIds
                                            Column(Modifier.weight(1f).fillMaxHeight()
                                                .clickable {
                                                    if (selectionMode) selectedIds = if (isSelected) selectedIds - book.id else selectedIds + book.id
                                                    else onSelect(book)
                                                }.testTag("book-card-${book.id}"),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Bottom) {
                                                if (selectionMode) Checkbox(checked = isSelected,
                                                    onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + book.id else selectedIds - book.id })
                                                Cover(book, filesDir, Modifier.widthIn(max = 112.dp).fillMaxWidth().height(146.dp)
                                                    .graphicsLayer(rotationZ = when (bookIndex % 3) { 0 -> -1.2f; 1 -> 0.8f; else -> 1.5f })
                                                    .shadow(7.dp, RoundedCornerShape(3.dp)))
                                                Spacer(Modifier.height(4.dp))
                                                Text(book.title, modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp),
                                                    style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Serif,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                Text(book.author, modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp),
                                                    style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                    color = Color(0xFFE6C9BE))
                                                val progressLabel = when {
                                                    book.id in damaged -> "Missing"
                                                    book.format in listOf("AUDIO", "AUDIO_BUNDLE") -> "${book.progressPercent}% listened"
                                                    book.progressPercent >= 100 -> "Finished"
                                                    book.status == "READING" -> "${book.progressPercent}% read"
                                                    else -> "Unread"
                                                }
                                                Text(progressLabel, style = MaterialTheme.typography.labelSmall, color = rose)
                                            }
                                        }
                                        repeat(3 - shelfBooks.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        FallingBlossomPetals()
    }
}

@Composable
private fun BookText(book: ShelfItem, damaged: Boolean, duplicateEvidence: String?) {
    Text(book.title, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (book.series.isNotBlank()) Text(book.series + (book.seriesNumber?.let { " · #$it" } ?: ""), color = rose, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    Text(book.author, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val formatLabel = when (book.format) {
        "AUDIO", "AUDIO_BUNDLE" -> "AUDIOBOOK"
        ComicArchive.CBZ, ComicArchive.CBR -> "COMIC"
        else -> book.format
    }
    Text(if (damaged) "FILE MISSING OR CHANGED" else
        formatLabel + " · " + (if (book.progressPercent >= 100) "Finished" else if (book.status == "READING") "Reading" else "Unread"),
        color = rose, style = MaterialTheme.typography.labelSmall)
    if (duplicateEvidence != null) Text("POSSIBLE DUPLICATE · $duplicateEvidence", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelSmall)
}

@Composable
fun Cover(book: ShelfItem, filesDir: File, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, book.coverPath) {
        value = withContext(Dispatchers.IO) {
            book.coverPath?.takeIf { isSupportedOwnedCoverPath(it) }
                ?.let { existingOwnedCover(filesDir, it) }
                ?.let { file -> runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() }
        }
    }
    Box(modifier.background(Color(0xFF613D4D), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), contentDescription = "Cover of " + book.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✿", color = rose, style = MaterialTheme.typography.headlineSmall)
            Text(book.title, color = Color(0xFFFFE4D8), fontFamily = FontFamily.Serif, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
