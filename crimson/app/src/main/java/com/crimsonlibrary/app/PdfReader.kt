package com.crimsonlibrary.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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

private fun Context.findActivityWindow(): Window? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current.window
        current = current.baseContext
    }
    return (current as? Activity)?.window
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReader(book: ShelfItem, file: File, dao: LibraryDao, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    val activityWindow = remember(context) { context.findActivityWindow() }
    DisposableEffect(activityWindow, view) {
        val window = activityWindow
        if (window == null) {
            onDispose { }
        } else {
            val controller = WindowInsetsControllerCompat(window, view)
            val previousBehavior = controller.systemBarsBehavior
            val previousLightStatus = controller.isAppearanceLightStatusBars
            val previousLightNavigation = controller.isAppearanceLightNavigationBars
            WindowCompat.setDecorFitsSystemWindows(window, false)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = previousBehavior
                controller.isAppearanceLightStatusBars = previousLightStatus
                controller.isAppearanceLightNavigationBars = previousLightNavigation
                WindowCompat.setDecorFitsSystemWindows(window, true)
            }
        }
    }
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
    var outlineLoading by remember(book.id, file.absolutePath) { mutableStateOf(true) }
    var outline by remember(book.id, file.absolutePath) { mutableStateOf<List<PdfOutlineEntry>>(emptyList()) }
    var pageInput by remember(book.id) { mutableStateOf("") }
    var markBusy by remember(book.id) { mutableStateOf(false) }
    // Reading Room Part 3: the reader opens edge-to-edge with controls collapsed. A single
    // page tap toggles the chrome; double-tap bookmarks without changing the PDF source pixels.
    var hudVisible by remember(book.id) { mutableStateOf(false) }
    var readerPanel by remember(book.id) { mutableStateOf("Navigate") }
    val viewPrefs = remember(context) {
        context.applicationContext.getSharedPreferences(PdfZoomPrefs, Context.MODE_PRIVATE)
    }
    var parchmentFrame by remember(book.id) {
        mutableStateOf(viewPrefs.getBoolean("frame:${book.id}", true))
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
    // Preserve the reader's original Back behavior: system Back always exits to the shelf.
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize().background(Color(0xFF0D060B)).testTag("pdf-reader-root")) {
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .padding(top = if (hudVisible) 58.dp else 0.dp, bottom = if (hudVisible) 232.dp else 0.dp)
                .clipToBounds()
                .then(if (bitmap != null && renderedPage == page) Modifier.testTag("pdf-viewport") else Modifier)
                .pointerInput(book.id) {
                    // Single tap toggles the sliding reader controls; double tap bookmarks.
                    detectTapGestures(
                        onTap = { hudVisible = !hudVisible },
                        onDoubleTap = { bookmarkCurrentPage() }
                    )
                }
                .pointerInput(book.id) {
                    // Only multi-touch is consumed so a single finger still pans the zoomed page.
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
            when {
                error != null -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error.orEmpty(), color = Color(0xFFFFE8E8), textAlign = TextAlign.Center)
                    TextButton(onClick = { renderAttempt++ }, modifier = Modifier.testTag("pdf-retry")) { Text("Retry page") }
                }
                bitmap != null && renderedPage == page -> {
                    val current = bitmap!!
                    val viewportWidth = maxWidth
                    val viewportHeight = maxHeight
                    val frameGutter = if (parchmentFrame) 36.dp else 8.dp
                    val availableWidth = (maxWidth - frameGutter).coerceAtLeast(80.dp)
                    val availableHeight = (maxHeight - frameGutter).coerceAtLeast(120.dp)
                    val scale = minOf(availableWidth.value / current.width, availableHeight.value / current.height)
                    val pageWidth = (current.width * scale * zoom).dp
                    val pageHeight = (current.height * scale * zoom).dp
                    val frameInsetX = if (parchmentFrame) 16.dp else 0.dp
                    val frameInsetY = if (parchmentFrame) 18.dp else 0.dp
                    val frameWidth = pageWidth + frameInsetX * 2
                    val frameHeight = pageHeight + frameInsetY * 2
                    Box(Modifier.fillMaxSize().horizontalScroll(horizontal).verticalScroll(vertical)) {
                        Box(
                            Modifier.size(maxOf(viewportWidth, frameWidth), maxOf(viewportHeight, frameHeight)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size(frameWidth, frameHeight)
                                    .shadow(18.dp, RoundedCornerShape(3.dp))
                                    .clip(RoundedCornerShape(3.dp))
                                    .testTag("pdf-page-frame")
                            ) {
                                if (parchmentFrame) {
                                    Image(
                                        painterResource(R.drawable.reader_parchment),
                                        contentDescription = null,
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Image(
                                        current.asImageBitmap(),
                                        contentDescription = "PDF page ${page + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(
                                            horizontal = frameInsetX,
                                            vertical = frameInsetY
                                        )
                                    )
                                } else {
                                    Image(
                                        current.asImageBitmap(),
                                        contentDescription = "PDF page ${page + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
                else -> Text("Opening page…", Modifier.align(Alignment.Center), color = Color(0xFFF6EBEE))
            }
        }

        AnimatedVisibility(
            visible = hudVisible,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut()
        ) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xE90D060B)).padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("pdf-topbar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
                    Text("← Library", color = Color(0xFFFFE7E9), maxLines = 1)
                }
                Text(
                    book.title,
                    Modifier.weight(1f).padding(horizontal = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Serif,
                    color = Color(0xFFFFF5F1)
                )
                IconButton(onClick = { bookmarkCurrentPage() }, modifier = Modifier.testTag("pdf-bookmark-current")) {
                    Text("☆", style = MaterialTheme.typography.titleLarge, color = Color(0xFFF4C4CC))
                }
            }
        }

        if (hudVisible && count > 0) {
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 58.dp, end = 14.dp).testTag("pdf-position-badge"),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xE91B1119),
                contentColor = Color(0xFFFFE7E9),
                tonalElevation = 0.dp
            ) {
                Text("PAGE ${page + 1} · ${(zoom * 100).toInt()}%", Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall)
            }
        }

        AnimatedVisibility(
            visible = hudVisible,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("pdf-hud"),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = Color(0xF21A1018),
                contentColor = Color(0xFFF6EBEE),
                tonalElevation = 0.dp
            ) {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("pdf-controls-sheet")) {
                    Box(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(width = 36.dp, height = 4.dp)
                            .background(Color(0xFF77505D), RoundedCornerShape(50)))
                    }
                    if (hudVisible && message.isNotBlank()) {
                        Text(message, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp)
                            .testTag("pdf-save-status"),
                            style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFCAD2), maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    val panels = listOf("Chapters", "Navigate", "Appearance", "Settings", "Bookmark")
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        panels.forEach { panel ->
                            val active = readerPanel == panel
                            TextButton(
                                onClick = { readerPanel = panel },
                                modifier = Modifier.testTag("pdf-panel-tab-${panel.lowercase()}"),
                                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp),
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = if (active) Color(0xFFFFF0F2) else Color(0xFFD9C6CD)
                                )
                            ) {
                                Text(panel, maxLines = 1, style = MaterialTheme.typography.labelSmall,
                                    color = if (active) Color(0xFFFFF0F2) else Color(0xFFD9C6CD))
                            }
                        }
                    }
                    when (readerPanel) {
                        "Chapters" -> Column(
                            Modifier.fillMaxWidth().heightIn(max = 148.dp).verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp).testTag("pdf-chapters-panel")
                        ) {
                            when {
                                outlineLoading -> Text("Reading PDF contents…", Modifier.padding(12.dp),
                                    color = Color(0xFFD9C6CD), style = MaterialTheme.typography.bodySmall)
                                outline.isEmpty() -> Text("This PDF does not contain a usable table of contents.",
                                    Modifier.padding(12.dp), color = Color(0xFFD9C6CD), style = MaterialTheme.typography.bodySmall)
                                else -> outline.forEach { entry ->
                                    val destinationAvailable = entry.pageIndex in 0 until count
                                    TextButton(
                                        onClick = {
                                            if (destinationAvailable) {
                                                page = entry.pageIndex
                                                readerPanel = "Navigate"
                                            }
                                        },
                                        enabled = destinationAvailable,
                                        modifier = Modifier.fillMaxWidth().padding(start = (entry.level * 12).dp)
                                    ) {
                                        Text(
                                            if (destinationAvailable) "${entry.title}  ·  ${entry.pageIndex + 1}"
                                            else "${entry.title}  ·  destination unavailable",
                                            Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        "Navigate" -> Column(Modifier.fillMaxWidth().testTag("pdf-navigation-panel")) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { page-- }, enabled = page > 0) { Text("Previous") }
                                TextButton(onClick = { pageInput = (page + 1).toString(); jump = true },
                                    modifier = Modifier.testTag("pdf-page-number")) { Text("${page + 1} / $count") }
                                TextButton(onClick = { page++ }, enabled = page + 1 < count) { Text("Next") }
                            }
                            TextButton(
                                enabled = !markBusy,
                                onClick = { bookmarkCurrentPage() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).testTag("pdf-bookmark-page")
                            ) { Text("Bookmark page") }
                        }
                        "Appearance" -> Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).testTag("pdf-appearance-panel")) {
                            Text("Page scale", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFD9C6CD))
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { zoom = (zoom - 0.5f).coerceAtLeast(PdfMinZoom) },
                                    enabled = zoom > PdfMinZoom) { Text("Zoom −") }
                                Text("${(zoom * 100).toInt()}%", Modifier.testTag("pdf-zoom"), color = Color(0xFFFFF0F2))
                                TextButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(PdfMaxZoom) },
                                    enabled = zoom < PdfMaxZoom) { Text("Zoom +") }
                                TextButton(onClick = { zoom = PdfMinZoom }, modifier = Modifier.testTag("pdf-zoom-reset")) {
                                    Text("Fit page")
                                }
                            }
                        }
                        "Settings" -> Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)
                            .testTag("pdf-settings-panel")) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Parchment page frame", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = parchmentFrame,
                                    onCheckedChange = {
                                        parchmentFrame = it
                                        viewPrefs.edit().putBoolean("frame:${book.id}", it).apply()
                                    },
                                    modifier = Modifier.testTag("pdf-parchment-frame")
                                )
                            }
                            Text("The original PDF page, colors and layout are preserved.",
                                style = MaterialTheme.typography.labelSmall, color = Color(0xFFD9C6CD))
                        }
                        else -> Column(Modifier.fillMaxWidth().testTag("pdf-bookmarks-panel")) {
                            Column(Modifier.fillMaxWidth().heightIn(max = 116.dp).verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp)) {
                                if (bookmarks.isEmpty()) Text("No bookmarks yet", Modifier.padding(12.dp),
                                    color = Color(0xFFD9C6CD), style = MaterialTheme.typography.bodySmall)
                                bookmarks.forEach { mark ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(
                                            onClick = {
                                                page = mark.position.coerceIn(0, (count - 1).coerceAtLeast(0))
                                                readerPanel = "Navigate"
                                            },
                                            modifier = Modifier.weight(1f), enabled = count > 0
                                        ) { Text(mark.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        TextButton(onClick = {
                                            scope.launch {
                                                try { dao.removeBookmark(mark.id, book.id) }
                                                catch (e: Exception) { message = "Could not remove bookmark" }
                                            }
                                        }) { Text("Remove") }
                                    }
                                }
                            }
                            TextButton(
                                enabled = !markBusy,
                                onClick = { bookmarkCurrentPage() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).testTag("pdf-bookmark-page")
                            ) { Text("Bookmark page") }
                        }
                    }
                }
            }
        }

        if (!hudVisible) {
            TextButton(
                onClick = { hudVisible = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("pdf-hud-show"),
                colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFFFE7E9))
            ) { Text("✿ Tools") }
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
}
