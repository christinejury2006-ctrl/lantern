package com.crimsonlibrary.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.crimsonlibrary.app.storage.EditionConflict

/** Review is per book, and never merges book files, bookmarks or progress. */
@Composable
internal fun CloudEditionReviewDialog(proposal: EditionConflict, remaining: Int, busy: Boolean,
    onApply: () -> Unit, onSkip: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, modifier = Modifier.testTag("cloud-edition-review"),
        title = { Text("Review edition difference") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(proposal.title)
                Text("On this device: " + if (proposal.localWorkId == null) "not linked" else "linked to work ${proposal.localWorkId}")
                if (proposal.localPeers.isNotEmpty()) Text("Local editions: " + proposal.localPeers.joinToString(", "))
                Text("In the verified backup: " + if (proposal.cloudWorkId == null) "not linked" else "linked to work ${proposal.cloudWorkId}")
                if (proposal.cloudPeers.isNotEmpty()) Text("Other backed-up editions: " + proposal.cloudPeers.joinToString(", "))
                Text("Applying changes only this book's link. It may join an existing work group; files and progress stay separate. Back up this book again after your decision. $remaining difference(s) remain.")
            }
        },
        confirmButton = { TextButton(onClick = onApply, enabled = !busy, modifier = Modifier.testTag("apply-cloud-edition")) { Text("Use backup decision") } },
        dismissButton = { TextButton(onClick = onSkip, enabled = !busy, modifier = Modifier.testTag("keep-local-edition")) { Text("Keep local") } })
}
