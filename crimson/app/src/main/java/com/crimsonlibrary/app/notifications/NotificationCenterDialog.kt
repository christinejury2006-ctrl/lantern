package com.crimsonlibrary.app.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun NotificationCenterDialog(
    items: List<CrimsonNotification>,
    onDismiss: () -> Unit,
    onRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onClear: () -> Unit,
    onSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Notifications") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (items.isEmpty()) {
                    Text("You're all caught up. Library, sync, downloads and recommendation updates will appear here.")
                } else {
                    items.forEachIndexed { index, item ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    CrimsonNotificationCategory.fromWire(item.category).label + if (item.read) "" else " · New",
                                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall
                                )
                                Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                    .format(Date(item.createdAtEpochMillis)),
                                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
                            }
                            Text(item.title, style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                            Text(item.body, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                            if (!item.read) TextButton(onClick = { onRead(item.id) }) { Text("Mark as read") }
                        }
                        if (index != items.lastIndex) HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            Row {
                TextButton(onClick = onMarkAllRead, enabled = items.any { !it.read }) { Text("Mark all read") }
                TextButton(onClick = onClear, enabled = items.isNotEmpty()) { Text("Clear") }
                TextButton(onClick = onSettings) { Text("Settings") }
            }
        }
    )
}
