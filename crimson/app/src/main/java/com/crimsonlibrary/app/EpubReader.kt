package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun EpubReader(book: ShelfItem, file: File, dao: LibraryDao, saveStatus: String?, onPosition: (Int, Int) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var document by remember(book.id) { mutableStateOf<EpubDocument?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    var chapter by remember(book.id) { mutableIntStateOf(0) }
    var page by remember(book.id) { mutableIntStateOf(0) }
    var fontSize by remember { mutableIntStateOf(20) }
    var spacing by remember { mutableFloatStateOf(1.5f) }
    var theme by remember { mutableStateOf("Sepia") }
    var border by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf("") }
    var bookmarkMessage by remember { mutableStateOf("") }
    val bookmarks by dao.bookmarks(book.id).collectAsState(initial = emptyList())
    LaunchedEffect(book.id) {
        try {
            val loaded = withContext(Dispatchers.IO) { EpubLoader.load(file) }
            val restored = loaded.normalize(book.position)
            chapter = restored.first; page = restored.second; document = loaded
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
          catch (e: Exception) { error = "Unable to open EPUB: ${e.message ?: "unsupported or damaged file"}" }
    }
    val current = document
    fun go(c: Int, p: Int) {
        val doc = current ?: return
        if (c !in doc.chapters.indices || p !in doc.chapters[c].pages.indices) return
        chapter = c; page = p
        onPosition(doc.position(c, p), doc.progress(c, p))
    }
    fun previous() {
        val doc = current ?: return
        if (page > 0) go(chapter, page - 1) else if (chapter > 0) go(chapter - 1, doc.chapters[chapter - 1].pages.lastIndex)
    }
    fun next() {
        val doc = current ?: return
        if (page < doc.chapters[chapter].pages.lastIndex) go(chapter, page + 1) else if (chapter < doc.chapters.lastIndex) go(chapter + 1, 0)
    }
    val background = when (theme) { "Dark" -> Color(0xFF171620); "Light" -> Color(0xFFFFFEF9); else -> Color(0xFFF5E9D1) }
    val ink = if (theme == "Dark") Color(0xFFF2E8DD) else Color(0xFF392D2B)
    BackHandler { if (panel.isNotEmpty()) panel = "" else onBack() }
    Box(Modifier.fillMaxSize().background(background)) {
        if (border && theme == "Sepia") Image(painterResource(R.drawable.reader_parchment), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Column(Modifier.fillMaxSize().padding(horizontal = if (border && theme == "Sepia") 36.dp else 24.dp, vertical = if (border && theme == "Sepia") 34.dp else 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onBack) { Text("← Library", color = ink) }
                TextButton(onClick = { controls = !controls }) { Text(if (controls) "Hide controls" else "Reading controls", color = ink) }
            }
            if (controls) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = { panel = "Contents" }) { Text("Contents", color = ink) }
                    TextButton(onClick = { panel = "Bookmarks" }) { Text("Bookmarks", color = ink) }
                    TextButton(onClick = { panel = "Settings" }) { Text("Aa", color = ink) }
                }
            }
            if (error != null) Text(error.orEmpty(), color = ink, modifier = Modifier.padding(12.dp))
            else if (current == null) Text("Opening EPUB…", color = ink, modifier = Modifier.padding(12.dp))
            else {
                Text(current.chapters[chapter].title, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 2, modifier = Modifier.testTag("epub-chapter"))
                HorizontalDivider(color = ink.copy(alpha = 0.35f), modifier = Modifier.padding(vertical = 8.dp))
                val content = current.chapters[chapter].pages[page]
                val scroll = key(chapter, page) { rememberScrollState() }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).clickable { controls = !controls }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (content.imagePath != null) EpubImage(file, content.imagePath)
                    else Text(content.text, color = ink, fontFamily = FontFamily.Serif,
                        fontSize = (if (content.heading) fontSize + 5 else fontSize).sp,
                        lineHeight = (fontSize * spacing).sp, modifier = Modifier.fillMaxWidth().testTag("epub-content"))
                }
                val percent = current.progress(chapter, page)
                Text("$percent% · ${chapter + 1}/${current.chapters.size} chapters · ${page + 1}/${current.chapters[chapter].pages.size}", color = ink, style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("epub-progress"))
                if (saveStatus != null) Text(saveStatus, color = ink, style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("epub-save-status"))
                if (bookmarkMessage.isNotEmpty()) Text(bookmarkMessage, color = ink, style = MaterialTheme.typography.labelSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { previous() }, enabled = chapter > 0 || page > 0) { Text("Previous", color = ink) }
                    TextButton(onClick = {
                        val pos = current.position(chapter, page)
                        val label = "${current.chapters[chapter].title} · ${page + 1}"
                        scope.launch {
                            try { dao.addBookmark(Bookmark(UUID.randomUUID().toString(), book.id, pos, label)); bookmarkMessage = "Bookmark saved" }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (e: Exception) { bookmarkMessage = "Could not save bookmark" }
                        }
                    }) { Text("Bookmark", color = ink) }
                    TextButton(onClick = { next() }, enabled = chapter < current.chapters.lastIndex || page < current.chapters[chapter].pages.lastIndex) { Text("Next", color = ink) }
                }
            }
        }
    }
    if (panel.isNotEmpty()) AlertDialog(onDismissRequest = { panel = "" }, title = { Text(panel) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 420.dp)) {
            when (panel) {
                "Contents" -> current?.chapters?.forEachIndexed { index, item ->
                    TextButton(onClick = { go(index, 0); panel = "" }) { Text("${index + 1}. ${item.title}") }
                }
                "Bookmarks" -> {
                    if (bookmarks.isEmpty()) Text("No bookmarks yet.")
                    bookmarks.forEach { mark ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { current?.normalize(mark.position)?.let { go(it.first, it.second) }; panel = "" }, modifier = Modifier.weight(1f)) { Text(mark.label) }
                            TextButton(onClick = { scope.launch { try { dao.removeBookmark(mark.id, book.id) } catch (e: Exception) { bookmarkMessage = "Could not remove bookmark" } } }) { Text("Remove") }
                        }
                    }
                }
                "Settings" -> {
                    Text("Font size: $fontSize")
                    Row { TextButton(onClick = { fontSize = (fontSize - 2).coerceAtLeast(14) }) { Text("A−") }; TextButton(onClick = { fontSize = (fontSize + 2).coerceAtMost(32) }) { Text("A+") } }
                    Text("Line spacing: ${"%.1f".format(spacing)}")
                    Row { TextButton(onClick = { spacing = (spacing - 0.1f).coerceAtLeast(1.2f) }) { Text("Tighter") }; TextButton(onClick = { spacing = (spacing + 0.1f).coerceAtMost(2.0f) }) { Text("Wider") } }
                    Row { listOf("Light", "Dark", "Sepia").forEach { name -> TextButton(onClick = { theme = name }) { Text(name) } } }
                    TextButton(onClick = { border = !border }) { Text(if (border) "Hide blossom border" else "Show blossom border") }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { panel = "" }) { Text("Close") } })
}

@Composable
private fun EpubImage(file: File, path: String) {
    val bitmap by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = EpubLoader.image(file, path)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 100_000_000L)
                var sample = 1
                while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1600) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), contentDescription = "Book illustration", modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp), contentScale = ContentScale.Fit) }
        ?: Text("Image unavailable", color = Color.Gray)
}
