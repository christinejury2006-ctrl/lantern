package com.crimsonlibrary.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextDecoration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import java.io.File

/** DOCX is presented as structured, bounded text; unsupported drawings are not executed. */
@Composable
fun DocxReader(book: ShelfItem, file: File, saveStatus: String?, onPosition: (Int) -> Unit, onBack: () -> Unit) {
    var document by remember(book.id) { mutableStateOf<DocxDocument.Document?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(book.id) {
        try { document = withContext(Dispatchers.IO) { DocxDocument.read(file) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = "Unable to open DOCX: ${e.message ?: "invalid document"}" }
    }
    val content = document
    val list = remember(book.id, content) { LazyListState(firstVisibleItemIndex = book.position.coerceIn(0, (content?.paragraphs?.lastIndex ?: 0).coerceAtLeast(0))) }
    val close = { if (content != null) onPosition(list.firstVisibleItemIndex); onBack() }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().background(Color(0xFFF5EBDC))) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF2B1A2A)).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = close) { Text("← Library", color = Color(0xFFE1A0AA)) }
            Text(book.title, Modifier.weight(1f).padding(top = 14.dp), color = Color(0xFFFFE9D7), fontFamily = FontFamily.Serif, maxLines = 1)
        }
        saveStatus?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = Color(0xFF753E48), style = MaterialTheme.typography.bodySmall) }
        when {
            error != null -> Text(error.orEmpty(), Modifier.padding(20.dp), color = Color(0xFF6A2334))
            content != null -> LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth().testTag("docx-content"),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp)) {
                itemsIndexed(content.paragraphs) { _, paragraph ->
                    Row(Modifier.fillMaxWidth().padding(start = ((paragraph.listLevel ?: 0) * 16).coerceAtMost(96).dp, bottom = 12.dp)) {
                        if (paragraph.listLabel != null) Text(paragraph.listLabel, Modifier.width(30.dp), color = Color(0xFF8F3C4B), fontFamily = FontFamily.Serif)
                        Text(buildAnnotatedString {
                            if (paragraph.runs.isEmpty()) append(paragraph.text.ifEmpty { " " })
                            else paragraph.runs.forEach { run ->
                                withStyle(SpanStyle(
                                    fontWeight = if (run.bold || paragraph.heading > 0) FontWeight.Bold else FontWeight.Normal,
                                    fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                                    textDecoration = if (run.underline) TextDecoration.Underline else null
                                )) { append(run.text) }
                            }
                        }, color = Color(0xFF292025), fontFamily = FontFamily.Serif,
                            fontSize = if (paragraph.heading > 0) (27 - paragraph.heading.coerceAtMost(5) * 2).sp else 18.sp,
                            lineHeight = if (paragraph.heading > 0) 31.sp else 28.sp,
                            fontWeight = if (paragraph.heading > 0) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            else -> Text("Opening…", Modifier.padding(20.dp), color = Color(0xFF292025))
        }
    }
    LaunchedEffect(book.id, content) {
        if (content != null) {
            withFrameNanos { }
            snapshotFlow { list.firstVisibleItemIndex }.drop(1).collect { onPosition(it) }
        }
    }
}
