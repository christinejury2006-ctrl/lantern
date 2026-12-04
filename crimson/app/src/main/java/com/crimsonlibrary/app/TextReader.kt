package com.crimsonlibrary.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File

/** Dedicated offline plain-text reader with encoding detection, typography and in-document search. */
@Composable
fun TextReader(book: ShelfItem, file: File, saveStatus: String?, onPosition: (Int) -> Unit, onBack: () -> Unit) {
    var content by remember(book.id) { mutableStateOf<String?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    var fontSize by remember(book.id) { mutableIntStateOf(18) }
    var query by remember(book.id) { mutableStateOf("") }
    var matchIndex by remember(book.id) { mutableIntStateOf(0) }
    var layout by remember(book.id) { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState(initial = book.position.coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val matches = remember(content, query) {
        val source = content ?: ""
        val needle = query.trim()
        if (needle.isEmpty()) emptyList() else buildList {
            var from = 0
            while (from < source.length) {
                val found = source.indexOf(needle, from, ignoreCase = true)
                if (found < 0) break
                add(found)
                from = found + needle.length.coerceAtLeast(1)
            }
        }
    }
    LaunchedEffect(book.id) {
        try { content = withContext(Dispatchers.IO) { TextDocument.read(file) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = "Unable to open text file: ${e.message ?: "invalid document"}" }
    }
    val close = { if (content != null) onPosition(scroll.value); onBack() }
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().background(Color(0xFFF5EBDC))) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF2B1A2A)).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            TextButton(onClick = close) { Text("← Library", color = Color(0xFFE1A0AA)) }
            Text(book.title, Modifier.weight(1f).padding(top = 12.dp), color = Color(0xFFFFE9D7),
                fontFamily = FontFamily.Serif, maxLines = 1)
            TextButton(onClick = { fontSize = (fontSize - 1).coerceAtLeast(13) }, enabled = fontSize > 13) { Text("A−", color = Color(0xFFFFE9D7)) }
            TextButton(onClick = { fontSize = (fontSize + 1).coerceAtMost(30) }, enabled = fontSize < 30) { Text("A+", color = Color(0xFFFFE9D7)) }
        }
        saveStatus?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Color(0xFF753E48), style = MaterialTheme.typography.bodySmall) }
        when {
            error != null -> Text(error.orEmpty(), Modifier.padding(20.dp), color = Color(0xFF6A2334))
            content == null -> Text("Opening text…", Modifier.padding(20.dp), color = Color(0xFF292025))
            else -> {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedTextField(query, { query = it; matchIndex = 0 }, Modifier.weight(1f).testTag("txt-search"),
                        label = { Text("Find in document") }, singleLine = true)
                    TextButton(enabled = matches.isNotEmpty(), onClick = {
                        val index = matchIndex % matches.size
                        layout?.let { measured ->
                            val line = measured.getLineForOffset(matches[index].coerceIn(0, (content?.length ?: 1) - 1))
                            scope.launch { scroll.animateScrollTo(measured.getLineTop(line).toInt().coerceAtLeast(0)) }
                        }
                        matchIndex = (index + 1) % matches.size
                    }) { Text(if (matches.isEmpty()) "Find" else "${(matchIndex % matches.size) + 1}/${matches.size}") }
                }
                SelectionContainer {
                    Text(content.orEmpty(), Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)
                        .padding(horizontal = 24.dp, vertical = 20.dp).testTag("txt-content"),
                        color = Color(0xFF292025), fontFamily = FontFamily.Serif, fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.55f).sp, onTextLayout = { layout = it })
                }
            }
        }
    }
    LaunchedEffect(book.id, content) {
        if (content != null) {
            withFrameNanos { }
            scroll.scrollTo(book.position.coerceAtLeast(0))
            snapshotFlow { scroll.value }.drop(1).collect { onPosition(it) }
        }
    }
}
