package com.crimsonlibrary.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-app access to the licence and notice bundle shipped at `assets/licenses`.
 *
 * The screen lists every catalogued document and shows its text verbatim. Text is read
 * on the IO dispatcher and every failure path (missing asset, unreadable stream, short
 * read) resolves to a readable message rather than a blank pane or a crash, because a
 * licence screen that fails silently is worse than no licence screen: the attribution
 * requirement is only met if a user can actually read it.
 */
@Composable
fun LicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf<LicenseDocument?>(null) }
    var body by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(open) {
        val document = open
        body = null
        failure = null
        if (document == null) return@LaunchedEffect
        try {
            val text = withContext(Dispatchers.IO) { LicenseBundle.read(context.assets, document) }
            if (text.isBlank()) failure = "This licence text is empty in this build." else body = text
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            failure = "This licence text could not be read from this build."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(open?.title ?: "Licences and notices") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                val document = open
                val text = body
                val problem = failure
                when {
                    document == null -> {
                        Text(
                            "Crimson is built on open-source software. Each text below ships inside this build " +
                                "as an unmodified copy of the licence published by its project. Open questions that " +
                                "still need review are listed inside the notices index.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        LicenseBundle.documents.forEach { doc ->
                            TextButton(
                                onClick = { open = doc },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("license-doc-" + doc.asset)
                                    .semantics {
                                        contentDescription = doc.title + ", " + doc.licence + ", " + doc.components
                                    }
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(doc.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        doc.licence + " · " + doc.components,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                    problem != null -> Text(problem)
                    text == null -> Text("Reading licence text…")
                    else -> Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("license-text"))
                }
            }
        },
        confirmButton = {
            if (open == null) {
                TextButton(onClick = onDismiss) { Text("Close") }
            } else {
                TextButton(onClick = { open = null }) { Text("Back") }
            }
        },
    )
}
