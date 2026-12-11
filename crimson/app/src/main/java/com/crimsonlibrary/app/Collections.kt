package com.crimsonlibrary.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Collections are local groups of references, never copies or removals of book files. */
@Composable
fun CollectionsDialog(
    dao: LibraryDao,
    collections: List<LibraryCollection>,
    memberships: List<CollectionBook>,
    book: ShelfItem?,
    onDismiss: () -> Unit,
    selectedBooks: List<ShelfItem> = emptyList(),
    onLibraryStateChanged: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<LibraryCollection?>(null) }
    var pendingRename by remember { mutableStateOf<LibraryCollection?>(null) }
    var renameText by remember { mutableStateOf("") }
    val targets = selectedBooks.ifEmpty { listOfNotNull(book) }
    val title = when {
        selectedBooks.isNotEmpty() -> "Collections · ${selectedBooks.size} books"
        book != null -> "Collections · ${book.title}"
        else -> "Your collections"
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Text(if (targets.isEmpty()) "Organise your books without moving their files." else
                "Choose collections for ${targets.size} selected book(s).", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(name, { name = it; error = null }, label = { Text("New collection") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("collection-name"), isError = error != null)
            TextButton(enabled = !busy && name.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    try {
                        if (dao.createCollection(name)) { name = ""; error = null; onLibraryStateChanged() }
                        else error = "Use a unique name of up to 80 characters."
                    } catch (e: Exception) { error = "Could not create collection." }
                    finally { busy = false }
                }
            }) { Text("Create collection") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (collections.isEmpty()) Text("No collections yet.")
            collections.forEach { collection ->
                val selected = targets.isNotEmpty() && targets.all { target ->
                    memberships.any { it.bookId == target.id && it.collectionId == collection.id }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (targets.isNotEmpty()) Checkbox(checked = selected, enabled = !busy, onCheckedChange = { checked ->
                        busy = true
                        scope.launch {
                            try {
                                dao.setBooksInCollection(collection.id, targets.map { it.id }, checked)
                                onLibraryStateChanged()
                            } catch (e: Exception) { error = "Could not update collection." }
                            finally { busy = false }
                        }
                    }, modifier = Modifier.testTag("collection-member-${collection.id}"))
                    Column(Modifier.weight(1f).padding(top = 14.dp)) {
                        Text(collection.name)
                        if (targets.isEmpty()) Text("${memberships.count { it.collectionId == collection.id }} books", style = MaterialTheme.typography.bodySmall)
                    }
                    if (targets.isEmpty()) {
                        TextButton(onClick = { pendingRename = collection; renameText = collection.name; error = null }, enabled = !busy) { Text("Rename") }
                        TextButton(onClick = { pendingDelete = collection }, enabled = !busy) { Text("Delete") }
                    }
                }
            }
        } }, confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Done") } })
    pendingRename?.let { collection ->
        AlertDialog(onDismissRequest = { pendingRename = null }, title = { Text("Rename collection") },
            text = { Column {
                OutlinedTextField(renameText, { renameText = it; error = null }, label = { Text("Collection name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("collection-rename"))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } },
            confirmButton = { TextButton(enabled = !busy && renameText.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    try {
                        if (dao.renameCollection(collection.id, renameText)) {
                            pendingRename = null; renameText = ""; error = null; onLibraryStateChanged()
                        } else error = "Use a unique name of up to 80 characters."
                    } catch (e: Exception) { error = "Could not rename collection." }
                    finally { busy = false }
                }
            }, modifier = Modifier.testTag("collection-rename-confirm")) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { pendingRename = null }) { Text("Cancel") } })
    }
    pendingDelete?.let { collection ->
        AlertDialog(onDismissRequest = { pendingDelete = null }, title = { Text("Delete collection?") },
            text = { Text("Delete ${collection.name}? Books and their files stay in your library.") },
            confirmButton = { TextButton(onClick = {
                pendingDelete = null; busy = true
                scope.launch { try { dao.deleteCollection(collection.id); onLibraryStateChanged() } catch (e: Exception) { error = "Could not delete collection." } finally { busy = false } }
            }) { Text("Delete collection") } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } })
    }
}
