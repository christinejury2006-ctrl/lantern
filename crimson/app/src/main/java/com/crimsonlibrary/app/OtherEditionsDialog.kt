package com.crimsonlibrary.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** These are suggestions, not merged works: every selection remains a separate book. */
@Composable
internal fun OtherEditionsDialog(book: ShelfItem, candidates: List<ShelfItem>, onDismiss: () -> Unit, onSelect: (ShelfItem) -> Unit,
    linkedIds: Set<String> = emptySet(), onLink: (ShelfItem) -> Unit = {}, onUnlink: (ShelfItem) -> Unit = {}, notice: String? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("other-editions-dialog"),
        title = { Text("Possible other editions") },
        text = {
            Column {
                Text("Link editions only when you are sure they are the same work. Each book keeps its own files and progress.", style = MaterialTheme.typography.bodySmall)
                if (!notice.isNullOrBlank()) Text(notice, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("editions-notice"))
                if (candidates.isEmpty()) Text("No matching editions in this shelf.")
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(candidates, key = { it.id }) { candidate ->
                        Row(Modifier.fillMaxWidth()) {
                            TextButton(onClick = { onSelect(candidate) }, modifier = Modifier.weight(1f).testTag("edition-${candidate.id}")) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(candidate.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val details = listOfNotNull(candidate.format, candidate.publisher?.takeIf { it.isNotBlank() },
                                        candidate.publicationDate?.takeIf { it.isNotBlank() }, candidate.language?.takeIf { it.isNotBlank() })
                                    Text(details.joinToString(" · "), style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (candidate.id in linkedIds) {
                                TextButton(onClick = { onUnlink(candidate) }, modifier = Modifier.testTag("edition-unlink-${candidate.id}")) { Text("Unlink") }
                            } else {
                                TextButton(onClick = { onLink(candidate) }, modifier = Modifier.testTag("edition-link-${candidate.id}")) { Text("Link") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
