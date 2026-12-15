package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

// Independent of the composable lifecycle: a requested checkpoint may finish after leaving the reader.
private val pdfSaveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

// Magnification bounds. The page raster is bounded, so beyond this a page would
// only get softer without revealing more detail.
private const val PdfMinZoom = 1f
private const val PdfMaxZoom = 4f
private const val PdfZoomPrefs = "pdf-view"

@Composable
fun PdfReader(book: ShelfItem, file: File, dao: LibraryDao, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val bookmarks by dao.bookmarks(book.id).collectAsState(initial = emptyList())
    var page by remember(book.id) { mutableIntStateOf(book.position.coerceAtLeast(0)) }
    var count by remember(book.id) { mutableIntStateOf(0) }
    var bitmap by remember(book.id) { mutableStateOf<Bitmap?>(null) }
    var renderedPage by remember(book.id) { mutableIntStateOf(-1) }
    var renderAttempt by remember(book.id) { mutableIntStateOf(0) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    var message by remember(book.id) { mutableStateOf("") }
    var lastRequest by remember(book.id) { mutableLongStateOf(0L) }
    var jump by remember(book.id) { mutableStateOf(false) }
    var marks by remember(book.id) { mutableStateOf(false) }
    var contents by remember(book.id) { mutableStateOf(false) }
    var outlineLoading by remember(book.id, file.absolutePath) { mutableStateOf(true) }
    var outline by remember(book.id, file.absolutePath) { mutableStateOf<List<PdfOutlineEntry>>(emptyList()) }
    var pageInput by remember(book.id) { mutableStateOf("") }
    var markBusy by remember(book.id) { mutableStateOf(false) }
    // Reading Room Part 3: the reader opens immersive — 100% focused page, every control
    // collapsed. A single center tap toggles the HUD; double-tap bookmarks the page.
    var hudVisible by remember(book.id) { mutableStateOf(false) }
    val viewPrefs = remember(context) {
        context.applicationContext.getSharedPreferences(PdfZoomPrefs, android.content.Context.MODE_PRIVATE)
    }
    val initialPage = remember(book.id) { book.position.coerceAtLeast(0) }
    // Zoom and pan are view state the reader owns: remember them per book so reopening
    // a page returns to the magnification the reader left it at.
    var zoom by remember(book.id) {
        mutableFloatStateOf(viewPrefs.getFloat("zoom:${book.id}", PdfMinZoom).coerceIn(PdfMinZoom, PdfMaxZoom))
    }
    val horizontal = rememberScrollState()
    val vertical = rememberScrollState()
    var panRestored by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(book.id, page) {
        if (!panRestored) {
            panRestored = true
            // Only the page the pan was saved on can be restored to that offset.
            if (page == initialPage && viewPrefs.getInt("pan-page:${book.id}", -1) == page) {
                horizontal.scrollTo(viewPrefs.getInt("pan-x:${book.id}", 0))
                vertical.scrollTo(viewPrefs.getInt("pan-y:${book.id}", 0))
                return@LaunchedEffect
            }
        }
        horizontal.scrollTo(0)
        vertical.scrollTo(0)
    }
    // Written on dispose; reading the scroll/zoom state here (not during composition)
    // avoids recomposing the page on every scroll pixel.
    DisposableEffect(book.id) {
        onDispose {
            viewPrefs.edit()
                .putFloat("zoom:${book.id}", zoom)
                .putInt("pan-x:${book.id}", horizontal.value)
                .putInt("pan-y:${book.id}", vertical.value)
                .putInt("pan-page:${book.id}", page)
                .apply()
        }
    }
    LaunchedEffect(book.id, file.absolutePath) {
        outlineLoading = true
        outline = withContext(Dispatchers.IO) {
            com.crimsonlibrary.app.storage.withBookReadLease(context.applicationContext, book.id) { PdfOutlineReader.read(context.applicationContext, file) }
        }
        outlineLoading = false
    }
    fun checkpoint(p: Int, total: Int) {
        val revision = PositionClock.next(book.positionRevision)
        lastRequest = revision
        message = "Saving position…"
        com.crimsonlibrary.app.storage.launchBookCheckpoint(context.applicationContext, book.id, pdfSaveScope) {
            val result = PositionSaver { id, pos, opened, rev ->
                dao.savePdfPosition(id, pos, ((pos + 1).toLong() * 100 / total).toInt(), opened, rev)
            }.save(book.id, p, System.currentTimeMillis(), revision)
            withContext(Dispatchers.Main) {
                if (lastRequest == revision) message = when (result) {
                    is PositionSaveResult.Committed -> "Position saved"
                    is PositionSaveResult.Superseded -> "Position not saved: a newer checkpoint exists"
                    is PositionSaveResult.Failed -> "Could not save position"
                }
            }
        }
    }
    DisposableEffect(bitmap) {
        val owned = bitmap
        onDispose { owned?.takeUnless { it.isRecycled }?.recycle() }
    }
    LaunchedEffect(book.id, file.absolutePath, page, renderAttempt) {
        // Drop the previous page before allocating another raster. The bitmap is a
        // derived cache entry, never the authoritative PDF, so it can be discarded.
        bitmap = null
        renderedPage = -1
        error = null
        var unowned: Bitmap? = null
        try {
            val rendered = withContext(Dispatchers.IO) {
                com.crimsonlibrary.app.storage.withBookReadLease(context.applicationContext, book.id) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { pdf ->
                        require(pdf.pageCount > 0) { "PDF has no pages" }
                        val actual = page.coerceIn(0, pdf.pageCount - 1)
                        pdf.openPage(actual).use { p ->
                            val (width, height) = PdfPageSizing.rasterSize(p.width, p.height)
                            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            unowned = image
                            try {
                                image.eraseColor(android.graphics.Color.WHITE)
                                p.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                Triple(image, pdf.pageCount, actual)
                            } catch (failure: Throwable) {
                                image.recycle()
                                unowned = null
                                throw failure
                            }
                        }
                    }
                }
                }
            }
            currentCoroutineContext().ensureActive()
            count = rendered.second
            if (page != rendered.third) {
                rendered.first.takeUnless { it.isRecycled }?.recycle()
                unowned = null
                page = rendered.third
            } else {
                bitmap = rendered.first
                unowned = null
                renderedPage = page
                checkpoint(page, count)
            }
        } catch (e: CancellationException) {
            unowned?.takeUnless { it.isRecycled }?.recycle()
            throw e
        } catch (e: Exception) {
            unowned?.takeUnless { it.isRecycled }?.recycle()
            error = "Unable to open PDF: ${e.message ?: "invalid or unsupported file"}"
        }
    }
    fun bookmarkCurrentPage() {
        if (markBusy) return
        markBusy = true
        val savedPage = page
        scope.launch {
            try { dao.addBookmark(Bookmark(UUID.randomUUID().toString(), book.id, savedPage, "Page ${savedPage + 1}")); message = "Bookmark saved" }
            catch (e: Exception) { message = "Could not save bookmark" }
            finally { markBusy = false }
        }
    }
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        // Collapsible top HUD (design Part 3, View 2): back, title, Contents, Marks.
        if (hudVisible) {
            Row(Modifier.fillMaxWidth().padding(8.dp).testTag("pdf-topbar"), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onBack) { Text("← Library") }
                Text(book.title, Modifier.weight(1f).padding(top = 12.dp), maxLines = 1)
                TextButton(onClick = { contents = true }) { Text("Contents") }
                TextButton(onClick = { marks = true }) { Text("Marks") }
            }
        }
        // Save feedback belongs to the revealed HUD; the collapsed immersive view keeps only
        // the page and the corner Tools cue visible.
        if (hudVisible && message.isNotBlank()) Text(message, Modifier.padding(horizontal = 12.dp).testTag("pdf-save-status"))
        when {
            error != null -> Column(Modifier.padding(20.dp)) {
                Text(error.orEmpty())
                TextButton(onClick = { renderAttempt++ }, modifier = Modifier.testTag("pdf-retry")) { Text("Retry page") }
            }
            bitmap != null && renderedPage == page -> {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds().testTag("pdf-viewport")
                    .pointerInput(book.id) {
                        // Single center tap toggles the HUD; double-tap bookmarks the page.
                        // The pinch handler below only consumes multi-touch, so taps and
                        // single-finger drags still reach this detector and the scroll containers.
                        detectTapGestures(
                            onTap = { hudVisible = !hudVisible },
                            onDoubleTap = { bookmarkCurrentPage() }
                        )
                    }
                    .pointerInput(book.id) {
                        // Pinch to magnify. Only multi-touch is consumed so that a single
                        // finger still drags the page inside the scroll containers.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var previousSpread = 0f
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.size >= 2) {
                                    val spread = (event.changes[0].position - event.changes[1].position).getDistance()
                                    if (previousSpread > 0f && spread > 0f) {
                                        zoom = (zoom * (spread / previousSpread)).coerceIn(PdfMinZoom, PdfMaxZoom)
                                    }
                                    previousSpread = spread
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                ) {
                    val current = bitmap!!
                    val viewportWidth = maxWidth
                    val viewportHeight = maxHeight
                    val factor = minOf(maxWidth.value / current.width, maxHeight.value / current.height)
                    val imageWidth = (current.width * factor * zoom).dp
                    val imageHeight = (current.height * factor * zoom).dp
                    Box(Modifier.fillMaxSize().horizontalScroll(horizontal).verticalScroll(vertical)) {
                        Box(Modifier.size(maxOf(viewportWidth, imageWidth), maxOf(viewportHeight, imageHeight)), contentAlignment = Alignment.Center) {
                            Image(current.asImageBitmap(), contentDescription = "PDF page ${page + 1}", modifier = Modifier.size(imageWidth, imageHeight))
                        }
                    }
                }
                // Collapsible bottom HUD (design Part 3): zoom, page navigation, bookmark.
                if (hudVisible) {
                    Row(Modifier.fillMaxWidth().testTag("pdf-hud"), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { zoom = (zoom - 0.5f).coerceAtLeast(PdfMinZoom) }, enabled = zoom > PdfMinZoom) { Text("Zoom −") }
                        Text("${(zoom * 100).toInt()}%", modifier = Modifier.testTag("pdf-zoom"))
                        TextButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(PdfMaxZoom) }, enabled = zoom < PdfMaxZoom) { Text("Zoom +") }
                        if (zoom > PdfMinZoom) TextButton(onClick = { zoom = PdfMinZoom }, modifier = Modifier.testTag("pdf-zoom-reset")) { Text("Reset zoom") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(onClick = { page-- }, enabled = page > 0) { Text("Previous") }
                        TextButton(onClick = { pageInput = (page + 1).toString(); jump = true }) { Text("${page + 1} / $count") }
                        TextButton(onClick = { page++ }, enabled = page + 1 < count) { Text("Next") }
                    }
                    TextButton(enabled = !markBusy, onClick = { bookmarkCurrentPage() }, modifier = Modifier.fillMaxWidth()) { Text("Bookmark page") }
                }
            }
            else -> Text("Opening page…", Modifier.padding(20.dp))
        }
    }
    // Immersive mode cue (design Part 3, View 1): a single tiny corner button is the only
    // visible chrome while the HUD is collapsed; tapping the page also reveals the HUD.
    if (!hudVisible) {
        TextButton(onClick = { hudVisible = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("pdf-hud-show")) { Text("✿ Tools") }
    }
    }
    if (jump) AlertDialog(onDismissRequest = { jump = false }, title = { Text("Go to page") }, text = {
        Column {
            OutlinedTextField(pageInput, { pageInput = it }, label = { Text("Page (1–$count)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.testTag("pdf-page-input"))
            if ((pageInput.toIntOrNull() ?: 0) !in 1..count) Text("Enter a page between 1 and $count")
        }
    }, confirmButton = { TextButton(enabled = (pageInput.toIntOrNull() ?: 0) in 1..count, onClick = { page = pageInput.toInt() - 1; jump = false }) { Text("Go") } },
        dismissButton = { TextButton(onClick = { jump = false }) { Text("Cancel") } })
    if (contents) AlertDialog(
        onDismissRequest = { contents = false },
        title = { Text("Table of contents") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                when {
                    outlineLoading -> Text("Reading PDF contents…")
                    outline.isEmpty() -> Text("This PDF does not contain a usable table of contents.")
                    else -> outline.forEach { entry ->
                        val destinationAvailable = entry.pageIndex in 0 until count
                        TextButton(
                            onClick = {
                                if (destinationAvailable) {
                                    page = entry.pageIndex
                                    contents = false
                                }
                            },
                            enabled = destinationAvailable,
                            modifier = Modifier.fillMaxWidth().padding(start = (entry.level * 12).dp)
                        ) {
                            Text(
                                if (destinationAvailable) "${entry.title}  ·  ${entry.pageIndex + 1}"
                                else "${entry.title}  ·  destination unavailable",
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { contents = false }) { Text("Close") } }
    )
    if (marks) AlertDialog(onDismissRequest = { marks = false }, title = { Text("Bookmarks") }, text = {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            if (bookmarks.isEmpty()) Text("No bookmarks yet")
            bookmarks.forEach { mark ->
                Row {
                    TextButton(onClick = { page = mark.position.coerceIn(0, (count - 1).coerceAtLeast(0)); marks = false }, modifier = Modifier.weight(1f), enabled = count > 0) { Text(mark.label) }
                    TextButton(onClick = { scope.launch { try { dao.removeBookmark(mark.id, book.id) } catch (e: Exception) { message = "Could not remove bookmark" } } }) { Text("Remove") }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { marks = false }) { Text("Close") } })
}
