package com.crimsonlibrary.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.input.KeyboardType

/** Convert the reader's human page number into the existing zero-based position. */
internal fun comicPageIndex(input: String, pageCount: Int): Int? {
    if (pageCount <= 0 || input.isEmpty() || input.any { it !in '0'..'9' }) return null
    val page = input.toIntOrNull() ?: return null
    return if (page in 1..pageCount) page - 1 else null
}

@Composable
internal fun ComicPageJumpDialog(currentPage: Int, pageCount: Int, onDismiss: () -> Unit, onPage: (Int) -> Unit) {
    var input by remember(currentPage, pageCount) { mutableStateOf(currentPage.toString()) }
    val target = comicPageIndex(input, pageCount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to page") },
        text = {
            Column {
                Text("Choose a page from 1 to $pageCount")
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 10) input = it },
                    label = { Text("Page number") },
                    singleLine = true,
                    isError = target == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.testTag("comic-page-input")
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { target?.let(onPage) }, enabled = target != null, modifier = Modifier.testTag("comic-page-go")) { Text("Go") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
