package com.crimsonlibrary.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
private fun MobiImage(bytes: ByteArray) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, bytes) {
        value = withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 40_000_000L) null
            else {
                var sample = 1
                while (bounds.outWidth / sample > 1400 || bounds.outHeight / sample > 1400) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), "Embedded document image", Modifier.fillMaxWidth().heightIn(max = 400.dp).padding(vertical = 8.dp)) }
}

@Composable
private fun MobiParagraph(paragraph: MobiBookDocument.Paragraph, images: Map<String, ByteArray>, fontPercent: Int, onLink: (String) -> Unit) {
    val annotated = buildAnnotatedString {
        if (paragraph.runs.isEmpty()) append(paragraph.text.ifEmpty { " " })
        else paragraph.runs.forEach { run ->
            if (run.link != null) pushStringAnnotation("link", run.link)
            withStyle(SpanStyle(fontWeight = if (run.bold || paragraph.heading > 0) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                fontSize = run.sizePt?.let { MobiTextSizing.scaled(it.toFloat(), fontPercent).sp } ?: androidx.compose.ui.unit.TextUnit.Unspecified,
                color = if (run.link != null) Color(0xFF8F3C4B) else Color.Unspecified,
                textDecoration = if (run.underline || run.link != null) TextDecoration.Underline else null)) { append(run.text) }
            if (run.link != null) pop()
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = ((paragraph.listLevel ?: 0) * 16).coerceAtMost(96).dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            paragraph.listLabel?.let { Text(it, Modifier.width(30.dp), color = Color(0xFF8F3C4B), fontFamily = FontFamily.Serif) }
            ClickableText(annotated, modifier = Modifier.weight(1f), style = TextStyle(color = Color(0xFF292025), fontFamily = FontFamily.Serif,
                fontSize = MobiTextSizing.scaled(if (paragraph.heading > 0) (27 - paragraph.heading.coerceAtMost(5) * 2).toFloat() else 18f, fontPercent).sp,
                lineHeight = MobiTextSizing.scaled(if (paragraph.heading > 0) 31f else 28f, fontPercent).sp,
                fontWeight = if (paragraph.heading > 0) FontWeight.Bold else FontWeight.Normal,
                textAlign = when (paragraph.alignment) { "center" -> TextAlign.Center; "right", "end" -> TextAlign.End; "both" -> TextAlign.Justify; else -> TextAlign.Start })) { offset ->
                annotated.getStringAnnotations("link", offset, offset).firstOrNull()?.let { onLink(it.item) }
            }
        }
        paragraph.images.forEach { id -> images[id]?.let { MobiImage(it) } ?: Text("[Image unavailable]", color = Color(0xFF753E48)) }
    }
}

/** Paragraph-index bookmarks remain stable within the imported MOBI file. */
@Composable
fun MobiReader(book: ShelfItem, file: File, dao: LibraryDao, saveStatus: String?, onPosition: (Int, Int) -> Unit, onBack: () -> Unit) {
    var document by remember(book.id) { mutableStateOf<MobiBookDocument.Document?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf<String?>(null) }
    var marksOpen by remember { mutableStateOf(false) }
    var headingsOpen by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf("") }
    val context = LocalContext.current
    val readerPrefs = remember(context) { context.getSharedPreferences("mobi-reader", android.content.Context.MODE_PRIVATE) }
    var fontPercent by remember(readerPrefs) { mutableIntStateOf(MobiTextSizing.clamp(readerPrefs.getInt("font-percent", 100))) }
    fun setFontPercent(value: Int) {
        fontPercent = MobiTextSizing.clamp(value)
        readerPrefs.edit().putInt("font-percent", fontPercent).apply()
    }
    val scope = rememberCoroutineScope()
    val bookmarks by dao.bookmarks(book.id).collectAsState(initial = emptyList())
    LaunchedEffect(book.id) {
        try { document = withContext(Dispatchers.IO) { com.crimsonlibrary.app.storage.withBookReadLease(context.applicationContext, book.id) { require(book.format == "MOBI") { "Unsupported reader format" }; MobiDocument.read(file) } } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = "Unable to open ${book.format}: ${e.message ?: "invalid document"}" }
    }
    val content = document
    fun blockFor(position: Int): Int = content?.blocks?.indexOfLast { it.start <= position }?.coerceAtLeast(0) ?: 0
    val list = remember(book.id, content) { LazyListState(firstVisibleItemIndex = blockFor(book.position)) }
    fun followLink(target: String) {
        if (target.startsWith("#")) {
            val position = content?.anchors?.get(target.drop(1))
            if (position == null) info = "Document link target not found"
            else scope.launch { list.scrollToItem(blockFor(position)) }
        } else if (SafeExternalLink.isAllowed(target)) link = target
        else info = "Unsafe document link blocked"
    }
    fun currentPosition() = content?.blocks?.getOrNull(list.firstVisibleItemIndex)?.start ?: book.position.coerceAtLeast(0)
    fun checkpoint(position: Int) {
        val total = content?.paragraphs?.size ?: 0
        val percent = if (total <= 1) 0 else ((position.toLong() * 100) / (total - 1)).toInt().coerceIn(0, 100)
        onPosition(position, percent)
    }
    val close = { if (content != null) checkpoint(currentPosition()); onBack() }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().background(Color(0xFFF5EBDC))) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF17121F)).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = close) { Text("← Library", color = Color(0xFFE1A0AA)) }
            Text(book.title, Modifier.weight(1f).padding(top = 14.dp), color = Color(0xFFFFE9D7), fontFamily = FontFamily.Serif, maxLines = 1)
            TextButton(onClick = { headingsOpen = true }, enabled = content != null) { Text("Contents", color = Color(0xFFE1A0AA)) }
            TextButton(onClick = { marksOpen = true }, enabled = content != null) { Text("Marks", color = Color(0xFFE1A0AA)) }
        }
        saveStatus?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = Color(0xFF753E48), style = MaterialTheme.typography.bodySmall) }
        if (info.isNotEmpty()) Text(info, Modifier.padding(horizontal = 16.dp), color = Color(0xFF753E48), style = MaterialTheme.typography.bodySmall)
        when {
            error != null -> Text(error.orEmpty(), Modifier.padding(20.dp), color = Color(0xFF6A2334))
            content != null -> {
                Box(Modifier.weight(1f).fillMaxWidth().testTag("mobi-page-frame")) {
                    // The artwork stays behind the scrollable, accessible document; it is
                    // decorative and does not replace or flatten the actual book content.
                    Image(painterResource(R.drawable.reader_parchment), contentDescription = null,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize().testTag("mobi-content"), contentPadding = PaddingValues(horizontal = 38.dp, vertical = 34.dp)) {
                        items(content.blocks) { block ->
                            when (block) {
                                is MobiBookDocument.Block.Text -> MobiParagraph(content.paragraphs[block.start], content.images, fontPercent, ::followLink)
                                is MobiBookDocument.Block.TableRow -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("mobi-table-row")) {
                                    block.cells.forEach { cell ->
                                        Column(Modifier.width(180.dp).border(1.dp, Color(0xFFBDA9A0)).padding(8.dp)) {
                                            cell.forEach { index -> MobiParagraph(content.paragraphs[index], content.images, fontPercent, ::followLink) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val progress = if (content.paragraphs.size <= 1) 0f else currentPosition().toFloat() / (content.paragraphs.size - 1)
                LinearProgressIndicator(progress = progress.coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth().height(3.dp), color = Color(0xFFC46B7E), trackColor = Color(0xFF342735))
                Row(Modifier.fillMaxWidth().background(Color(0xFF17121F)), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = { setFontPercent(fontPercent - MobiTextSizing.STEP) }, enabled = fontPercent > MobiTextSizing.MIN_PERCENT, modifier = Modifier.testTag("mobi-font-smaller")) { Text("A−") }
                    Text("$fontPercent%", Modifier.padding(top = 12.dp).testTag("mobi-font-size"), color = Color(0xFFE1A0AA))
                    TextButton(onClick = { setFontPercent(fontPercent + MobiTextSizing.STEP) }, enabled = fontPercent < MobiTextSizing.MAX_PERCENT, modifier = Modifier.testTag("mobi-font-larger")) { Text("A+") }
                }
                Row(Modifier.fillMaxWidth().background(Color(0xFF17121F)), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Text("${(currentPosition() + 1).coerceAtMost(content.paragraphs.size)} / ${content.paragraphs.size}", Modifier.padding(top = 12.dp), color = Color(0xFFE1A0AA))
                    TextButton(onClick = {
                        val pos = currentPosition()
                        scope.launch { try { dao.addBookmark(Bookmark(UUID.randomUUID().toString(), book.id, pos, "Paragraph ${pos + 1}")); info = "Bookmark saved" }
                            catch (e: Exception) { info = "Could not save bookmark" } }
                    }) { Text("Bookmark") }
                }
            }
            else -> Text("Opening…", Modifier.padding(20.dp), color = Color(0xFF292025))
        }
    }
    LaunchedEffect(book.id, content) {
        if (content != null) {
            withFrameNanos { }
            snapshotFlow { list.firstVisibleItemIndex }.drop(1).collect { index ->
                delay(300)
                content.blocks.getOrNull(index)?.let { checkpoint(it.start) }
            }
        }
    }
    if (marksOpen) AlertDialog(onDismissRequest = { marksOpen = false }, title = { Text("Bookmarks") }, text = {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            if (bookmarks.isEmpty()) Text("No bookmarks yet")
            bookmarks.forEach { mark -> Row {
                TextButton(onClick = { scope.launch { list.scrollToItem(blockFor(mark.position)) }; marksOpen = false }, modifier = Modifier.weight(1f)) { Text(mark.label) }
                TextButton(onClick = { scope.launch { try { dao.removeBookmark(mark.id, book.id) } catch (e: Exception) { info = "Could not remove bookmark" } } }) { Text("Remove") }
            } }
        }
    }, confirmButton = { TextButton(onClick = { marksOpen = false }) { Text("Close") } })
    if (headingsOpen) AlertDialog(onDismissRequest = { headingsOpen = false }, title = { Text("Contents") }, text = {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            val headings = content?.paragraphs?.withIndex()?.filter { it.value.heading > 0 }.orEmpty()
            if (headings.isEmpty()) Text("No headings found")
            headings.forEach { heading -> TextButton(onClick = { scope.launch { list.scrollToItem(blockFor(heading.index)) }; headingsOpen = false }) { Text(heading.value.text.take(100)) } }
        }
    }, confirmButton = { TextButton(onClick = { headingsOpen = false }) { Text("Close") } })
    link?.let { url -> AlertDialog(onDismissRequest = { link = null }, title = { Text("Open external link?") }, text = { Text(url.take(500)) },
        confirmButton = { TextButton(onClick = { link = null; if (!SafeExternalLink.isAllowed(url)) info = "Unsafe document link blocked" else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { info = "No app can open this link" } }) { Text("Open") } },
        dismissButton = { TextButton(onClick = { link = null }) { Text("Cancel") } }) }
}
