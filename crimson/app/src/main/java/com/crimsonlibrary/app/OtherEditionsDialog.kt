package com.crimsonlibrary.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** These are suggestions, not merged works: every selection remains a separate book. */
@Composable
internal fun OtherEditionsDialog(book: ShelfItem, candidates: List<ShelfItem>, onDismiss: () -> Unit, onSelect: (ShelfItem) -> Unit,
    linkedIds: Set<String> = emptySet(), onLink: (ShelfItem) -> Unit = {}, onUnlink: (ShelfItem) -> Unit = {}, notice: String? = null,
    searchableBooks: List<ShelfItem> = emptyList(), shelfNames: Map<String, String> = emptyMap()) {
    var query by remember(book.id) { mutableStateOf("") }
    var pendingLink by remember(book.id) { mutableStateOf<ShelfItem?>(null) }
    val searched = remember(book.id, query, searchableBooks) { EditionSearch.find(book.id, query, searchableBooks) }
    val visible = if (query.isBlank()) candidates else searched
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("other-editions-dialog"),
        title = { Text("Possible other editions") },
        text = {
            Column {
                Text("Link editions only when you are sure they are the same work. Each book keeps its own files and progress. Back up each affected edition after linking or unlinking to preserve that decision on a new device.", style = MaterialTheme.typography.bodySmall)
                if (!notice.isNullOrBlank()) Text(notice, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("editions-notice"))
                OutlinedTextField(value = query, onValueChange = { if (it.length <= 160) query = it },
                    label = { Text("Find another book") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("edition-search"))
                if (visible.isEmpty()) Text(if (query.isBlank()) "No suggested editions. Search your library to link another book." else "No matches. Enter at least two characters.")
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(visible, key = { it.id }) { candidate ->
                        Row(Modifier.fillMaxWidth()) {
                            TextButton(onClick = { onSelect(candidate) }, modifier = Modifier.weight(1f).testTag("edition-${candidate.id}")) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(candidate.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val details = listOfNotNull(candidate.format, shelfNames[candidate.id], candidate.publisher?.takeIf { it.isNotBlank() },
                                        candidate.publicationDate?.takeIf { it.isNotBlank() }, candidate.language?.takeIf { it.isNotBlank() })
                                    Text(details.joinToString(" · "), style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (candidate.id in linkedIds) {
                                TextButton(onClick = { onUnlink(candidate) }, modifier = Modifier.testTag("edition-unlink-${candidate.id}")) { Text("Unlink") }
                            } else {
                                TextButton(onClick = { pendingLink = candidate }, modifier = Modifier.testTag("edition-link-${candidate.id}")) { Text("Link") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
    pendingLink?.let { candidate ->
        AlertDialog(onDismissRequest = { pendingLink = null }, modifier = Modifier.testTag("edition-link-confirmation"),
            title = { Text("Link these editions?") },
            text = { Text("Confirm that ${book.title} and ${candidate.title} are editions of the same work. Their files and reading progress remain separate.") },
            confirmButton = { TextButton(onClick = { pendingLink = null; onLink(candidate) }, modifier = Modifier.testTag("confirm-edition-link")) { Text("Link editions") } },
            dismissButton = { TextButton(onClick = { pendingLink = null }) { Text("Cancel") } })
    }
}
