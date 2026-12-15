package com.crimsonlibrary.app

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val rose = Color(CrimsonPalette.ROSE)
private val strongRose = Color(CrimsonPalette.ROSE_STRONG)
private val shelfInk = Color(CrimsonPalette.ON_SURFACE)
private val shelfInkMuted = Color(CrimsonPalette.ON_SURFACE_MUTED)

/** A compact filter control that keeps its enclosing row's height predictable. */
@Composable
private fun Choice(label: String, selected: String, options: List<String>, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text("$label: $selected ▾", maxLines = 1, style = MaterialTheme.typography.labelLarge, color = shelfInk)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { value ->
                DropdownMenuItem(text = { Text(value) }, onClick = { onSelected(value); expanded = false })
            }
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
    // The Audiobooks tab arrives pre-filtered to audio; other tabs keep the neutral default.
    var filter by rememberSaveable { mutableStateOf(if (shelfView == "Audiobooks") "AUDIO" else "All") }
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

    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(Color(CrimsonPalette.BACKGROUND))) {
        // The crimson blossom tree hangs from the top of the shelf exactly like the reference
        // walkthrough: the painting's canopy is anchored to the top-left and cut by the screen
        // edge so the branches drift in from off-screen, with its empty navy meeting the app
        // background below. It is never tinted - no plum wash - and stays behind the cards.
        Image(painter = painterResource(R.drawable.crimson_rich_blossoms), contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopStart,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(1.12f)
                .fillMaxHeight(0.52f)
                .offset(x = (-12).dp, y = (-18).dp)
                .testTag("shelf-tree"))
        Column(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 8.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("shelf-controls"),
                shape = RoundedCornerShape(20.dp),
                color = Color(CrimsonPalette.PANEL),
                border = BorderStroke(1.dp, Color(CrimsonPalette.OUTLINE_SOFT)),
                tonalElevation = 0.dp
            ) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            Choice("Sort", sorting, listOf("Recent", "Last opened", "Title", "Author", "Publisher", "Language", "Series", "Progress")) { sorting = it }
                            Choice("Format", filter, listOf("All", "EPUB", "PDF", "MOBI", "Comics", "AUDIO")) { filter = it }
                        }
                        TextButton(onClick = { listMode = !listMode }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text(if (listMode) "Shelf" else "List", style = MaterialTheme.typography.labelLarge, color = shelfInk)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            Choice("Status", readingState, listOf("All", "Unread", "Reading", "Finished")) { readingState = it }
                            TextButton(onClick = { duplicatesOnly = !duplicatesOnly }, modifier = Modifier.testTag("possible-duplicates"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                                Text((if (duplicatesOnly) "All books" else "Possible duplicates") + " (" + duplicateIds.size + ")",
                                    style = MaterialTheme.typography.labelLarge, color = shelfInk)
                            }
                        }
                        TextButton(onClick = { selectionMode = !selectionMode; selectedIds = emptySet() }, modifier = Modifier.testTag("shelf-select-mode"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text(if (selectionMode) "Done" else "Select", style = MaterialTheme.typography.labelLarge, color = strongRose)
                        }
                    }
                    if (selectionMode) {
                        val selectedBooks = visible.filter { it.id in selectedIds }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(selectedBooks.size.toString() + " selected", modifier = Modifier.testTag("bulk-selected-count"),
                                style = MaterialTheme.typography.labelMedium, color = strongRose)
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
                            TextButton(onClick = { open = true }, modifier = Modifier.testTag("collection-filter"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                                Text("Collection: ${selectedCollection?.name ?: "All"} ▾", style = MaterialTheme.typography.labelLarge, color = shelfInk)
                            }
                            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                DropdownMenuItem(text = { Text("All collections") }, onClick = { collectionId = ""; open = false })
                                collections.forEach { collection -> DropdownMenuItem(text = { Text(collection.name) }, onClick = { collectionId = collection.id; open = false }) }
                            }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(visible.size.toString() + " " + if (visible.size == 1) "book" else "books",
                    modifier = Modifier.testTag("shelf-count"), color = strongRose, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.weight(1f))
                if (collectionId.isNotEmpty() && selectedCollection != null) {
                    Text(selectedCollection.name, color = shelfInkMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }

            if (visible.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("shelf-empty-state"),
                    shape = RoundedCornerShape(20.dp),
                    color = Color(CrimsonPalette.PANEL),
                    border = BorderStroke(1.dp, Color(CrimsonPalette.OUTLINE_SOFT))
                ) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (books.isEmpty()) "Nothing here yet" else "No matches",
                            style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Serif, color = shelfInk)
                        Text(when {
                            books.isEmpty() -> emptyMessage
                            duplicatesOnly -> "No possible duplicate editions were found in this view."
                            else -> "No books match these filters."
                        }, style = MaterialTheme.typography.bodyMedium, color = shelfInkMuted)
                        if (books.isEmpty()) {
                            Text("Import PDF, EPUB, MOBI, comics or audiobooks with the Import books button above.",
                                style = MaterialTheme.typography.bodySmall, color = strongRose)
                        }
                    }
                }
            } else {
                key(query, filter, readingState, sorting, listMode, collectionId, duplicatesOnly) {
                    if (listMode) {
                        LazyColumn(modifier = Modifier.weight(1f).testTag("shelf-grid"),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(visible.size, key = { visible[it].id }) { index ->
                                val book = visible[index]
                                val isSelected = book.id in selectedIds
                                Card(onClick = {
                                    android.util.Log.i("CrimsonShelf", "card tap id=${book.id} selectionMode=$selectionMode")
                                    if (selectionMode) selectedIds = if (isSelected) selectedIds - book.id else selectedIds + book.id
                                    else onSelect(book)
                                }, modifier = Modifier.fillMaxWidth().testTag("book-card-${book.id}"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = if (isSelected) BorderStroke(2.dp, rose) else BorderStroke(1.dp, Color(CrimsonPalette.OUTLINE_SOFT)),
                                    colors = CardDefaults.cardColors(containerColor = Color(CrimsonPalette.SURFACE_HIGH))) {
                                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (selectionMode) Checkbox(checked = isSelected,
                                            onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + book.id else selectedIds - book.id })
                                        Cover(book, filesDir, Modifier.width(65.dp).height(94.dp))
                                        Column(Modifier.weight(1f).padding(start = 16.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            BookText(book, book.id in damaged, duplicateEvidence[book.id])
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val shelves = visible.chunked(2)
                        LazyColumn(modifier = Modifier.weight(1f).testTag("shelf-grid"),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            items(shelves.size, key = { shelves[it].first().id }) { shelfIndex ->
                                val shelfBooks = shelves[shelfIndex]
                                Row(Modifier.fillMaxWidth().height(288.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Bottom) {
                                    shelfBooks.forEach { book ->
                                        val isSelected = book.id in selectedIds
                                        // A glass-like card floats above the blossom backdrop like the
                                        // reference shelf: hardback cover with page edges and glass sheen,
                                        // serif title and author, then a thin rose progress line.
                                        Column(Modifier.weight(1f).fillMaxHeight()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(CrimsonPalette.SURFACE_HIGH).copy(alpha = 0.85f))
                                            .border(1.dp, Color(CrimsonPalette.OUTLINE_SOFT), RoundedCornerShape(14.dp))
                                            .clickable {
                                                if (selectionMode) selectedIds = if (isSelected) selectedIds - book.id else selectedIds + book.id
                                                else onSelect(book)
                                            }.testTag("book-card-${book.id}")
                                            .padding(horizontal = 8.dp, vertical = 10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Bottom) {
                                            if (selectionMode) Checkbox(checked = isSelected,
                                                onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + book.id else selectedIds - book.id })
                                            Box(Modifier.widthIn(max = 132.dp).fillMaxWidth().height(188.dp)
                                                .shadow(8.dp, RoundedCornerShape(4.dp))
                                                .clip(RoundedCornerShape(4.dp))) {
                                                Cover(book, filesDir, Modifier.fillMaxSize())
                                                Box(Modifier.align(Alignment.CenterEnd).width(6.dp).fillMaxHeight()
                                                    .background(Brush.horizontalGradient(listOf(Color(0xFFD9C9AC), Color(0xFFB6A284)))))
                                                Box(Modifier.fillMaxSize().background(Brush.linearGradient(
                                                    listOf(Color(0x24FFFFFF), Color(0x00FFFFFF), Color(0x10FFFFFF)))))
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            // A fixed text block keeps every cover on the same line and
                                            // stops long titles from pushing the details off the card.
                                            Column(Modifier.fillMaxWidth().height(62.dp)) {
                                                Text(book.title, modifier = Modifier.fillMaxWidth(),
                                                    style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Serif,
                                                    color = shelfInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(book.author, modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
                                                    style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis, color = shelfInkMuted)
                                                Spacer(Modifier.height(4.dp))
                                                val progressLabel = when {
                                                    book.id in damaged -> "Missing"
                                                    book.format in listOf("AUDIO", "AUDIO_BUNDLE") -> "${book.progressPercent}% listened"
                                                    book.progressPercent >= 100 -> "Finished"
                                                    book.status == "READING" -> "${book.progressPercent}% read"
                                                    else -> "Unread"
                                                }
                                                val progressFraction = (book.progressPercent.coerceIn(0, 100)) / 100f
                                                Box(Modifier.fillMaxWidth().height(2.dp)
                                                    .clip(RoundedCornerShape(1.dp))
                                                    .background(Color(0x33C9A5AD))) {
                                                    Box(Modifier.fillMaxHeight()
                                                        .fillMaxWidth(progressFraction.coerceAtLeast(0.02f))
                                                        .background(strongRose))
                                                }
                                                Spacer(Modifier.height(3.dp))
                                                Text(progressLabel, style = MaterialTheme.typography.labelSmall,
                                                    color = strongRose, maxLines = 1)
                                            }
                                        }
                                    }
                                    repeat(2 - shelfBooks.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        FallingBlossomLeaves()
    }
}

@Composable
private fun BookText(book: ShelfItem, damaged: Boolean, duplicateEvidence: String?) {
    Text(book.title, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif,
        color = shelfInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (book.series.isNotBlank()) Text(book.series + (book.seriesNumber?.let { " · #$it" } ?: ""),
        color = rose, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    Text(book.author, style = MaterialTheme.typography.bodySmall, color = shelfInkMuted,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    val formatLabel = when (book.format) {
        "AUDIO", "AUDIO_BUNDLE" -> "AUDIOBOOK"
        ComicArchive.CBZ, ComicArchive.CBR -> "COMIC"
        else -> book.format
    }
    Text(if (damaged) "FILE MISSING OR CHANGED" else
        formatLabel + " · " + (if (book.progressPercent >= 100) "Finished" else if (book.status == "READING") "Reading" else "Unread"),
        color = rose, style = MaterialTheme.typography.labelSmall)
    if (duplicateEvidence != null) Text("POSSIBLE DUPLICATE · $duplicateEvidence",
        color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelSmall)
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
    Box(modifier.background(Color(0xFF3A2230), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), contentDescription = "Cover of " + book.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // The title is printed under the cover; repeating it here made the card look as if
            // it had been drawn twice.
            Text("✿", color = rose.copy(alpha = 0.85f), style = MaterialTheme.typography.headlineMedium)
        }
    }
}
