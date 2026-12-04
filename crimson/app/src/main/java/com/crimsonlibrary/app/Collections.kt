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
fun CollectionsDialog(dao: LibraryDao, collections: List<LibraryCollection>, memberships: List<CollectionBook>,
    book: ShelfItem?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<LibraryCollection?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (book == null) "Your collections" else "Collections · ${book.title}") },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Text(if (book == null) "Organise your books without moving their files." else "Choose the collections for this book.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(name, { name = it; error = null }, label = { Text("New collection") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("collection-name"), isError = error != null)
            TextButton(enabled = !busy && name.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    try {
                        if (dao.createCollection(name)) { name = ""; error = null }
                        else error = "Use a unique name of up to 80 characters."
                    } catch (e: Exception) { error = "Could not create collection." }
                    finally { busy = false }
                }
            }) { Text("Create collection") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (collections.isEmpty()) Text("No collections yet.")
            collections.forEach { collection ->
                val selected = book != null && memberships.any { it.bookId == book.id && it.collectionId == collection.id }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (book != null) Checkbox(checked = selected, enabled = !busy, onCheckedChange = { checked ->
                        busy = true
                        scope.launch {
                            try {
                                if (checked) dao.addToCollection(CollectionBook(collection.id, book.id))
                                else dao.removeFromCollection(collection.id, book.id)
                            } catch (e: Exception) { error = "Could not update collection." }
                            finally { busy = false }
                        }
                    }, modifier = Modifier.testTag("collection-member-${collection.id}"))
                    Column(Modifier.weight(1f).padding(top = 14.dp)) {
                        Text(collection.name)
                        if (book == null) Text("${memberships.count { it.collectionId == collection.id }} books", style = MaterialTheme.typography.bodySmall)
                    }
                    if (book == null) TextButton(onClick = { pendingDelete = collection }, enabled = !busy) { Text("Delete") }
                }
            }
        } }, confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Done") } })
    pendingDelete?.let { collection ->
        AlertDialog(onDismissRequest = { pendingDelete = null }, title = { Text("Delete collection?") },
            text = { Text("Delete ${collection.name}? Books and their files stay in your library.") },
            confirmButton = { TextButton(onClick = {
                pendingDelete = null; busy = true
                scope.launch { try { dao.deleteCollection(collection.id) } catch (e: Exception) { error = "Could not delete collection." } finally { busy = false } }
            }) { Text("Delete collection") } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } })
    }
}
