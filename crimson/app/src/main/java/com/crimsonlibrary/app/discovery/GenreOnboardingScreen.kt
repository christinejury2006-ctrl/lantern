package com.crimsonlibrary.app.discovery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

@Composable
fun GenreOnboardingScreen(
    initialSelected: Set<String>,
    onContinue: (Set<String>) -> Unit,
    onCancel: (() -> Unit)? = null
) {
    var selected by remember(initialSelected) { mutableStateOf(initialSelected) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("What do you love to read?", style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif)
        Text(
            "Choose the genres you enjoy. Crimson uses these choices to find books for your Reading Nook. You can change them whenever your taste changes.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        GenreCatalog.all.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { genre ->
                    val checked = genre.id in selected
                    FilterChip(
                        selected = checked,
                        onClick = { selected = if (checked) selected - genre.id else selected + genre.id },
                        label = { Text(genre.label) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text(
            if (selected.isEmpty()) "Choose at least one genre to continue." else selected.size.toString() + " genres selected",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = { onContinue(selected) }, enabled = selected.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text("Show me my books")
        }
        if (onCancel != null) TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}
