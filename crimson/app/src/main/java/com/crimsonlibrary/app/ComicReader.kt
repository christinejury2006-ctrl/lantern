package com.crimsonlibrary.app

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun ComicReader(
    book: ShelfItem,
    file: File,
    dao: LibraryDao,
    saveStatus: String?,
    onPosition: (Int, Int) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // This preference is local to the device and does not change archive page order.
    val readerPrefs = remember(context) { context.getSharedPreferences("comic-reader", android.content.Context.MODE_PRIVATE) }
    var direction by remember(readerPrefs) {
        mutableStateOf(if (readerPrefs.getBoolean("right-to-left", false)) ComicReadingDirection.RIGHT_TO_LEFT else ComicReadingDirection.LEFT_TO_RIGHT)
    }
    val bookmarks by dao.bookmarks(book.id).collectAsState(initial = emptyList())
    var pages by remember(book.id) { mutableStateOf<List<ComicPageEntry>>(emptyList()) }
    var page by remember(book.id) { mutableIntStateOf(book.position.coerceAtLeast(0)) }
    var bitmap by remember(book.id) { mutableStateOf<Bitmap?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    var message by remember(book.id) { mutableStateOf(saveStatus.orEmpty()) }
    var loading by remember(book.id) { mutableStateOf(true) }
    var indexAttempt by remember(book.id) { mutableIntStateOf(0) }
    var renderAttempt by remember(book.id) { mutableIntStateOf(0) }
    var marksOpen by remember { mutableStateOf(false) }
    var pageJumpOpen by remember(book.id) { mutableStateOf(false) }
    var scale by remember(book.id) { mutableFloatStateOf(1f) }
    var offsetX by remember(book.id) { mutableFloatStateOf(0f) }
    var offsetY by remember(book.id) { mutableFloatStateOf(0f) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 4f)
        offsetX += pan.x
        offsetY += pan.y
        if (scale == 1f) { offsetX = 0f; offsetY = 0f }
    }

    fun checkpoint() {
        if (pages.isNotEmpty()) onPosition(page.coerceIn(0, pages.lastIndex),
            (((page.coerceIn(0, pages.lastIndex) + 1L) * 100L) / pages.size).toInt().coerceIn(0, 100))
    }
    val close = { checkpoint(); onBack() }
    BackHandler(onBack = close)

    LaunchedEffect(book.id, file.absolutePath, book.format, indexAttempt) {
        loading = true
        error = null
        pages = emptyList()
        bitmap = null
        try {
            val indexed = withContext(Dispatchers.IO) { com.crimsonlibrary.app.storage.withBookReadLease(context.applicationContext, book.id) { ComicArchive.pages(file, book.format) } }
            pages = indexed
            page = book.position.coerceIn(0, indexed.lastIndex)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = "Unable to open comic: ${e.message ?: "invalid archive"}" }
        finally { loading = false }
    }

    DisposableEffect(bitmap) {
        val owned = bitmap
        onDispose { owned?.takeUnless { it.isRecycled }?.recycle() }
    }

    LaunchedEffect(book.id, file.absolutePath, book.format, pages, page, renderAttempt) {
        if (pages.isEmpty() || page !in pages.indices) return@LaunchedEffect
        bitmap = null
        error = null
        scale = 1f; offsetX = 0f; offsetY = 0f
        try {
            val rendered = withContext(Dispatchers.IO) {
                com.crimsonlibrary.app.storage.withBookReadLease(context.applicationContext, book.id) {
                    ComicArchive.decodePage(file, book.format, pages[page], context.cacheDir)
                }
            }
            try { kotlinx.coroutines.currentCoroutineContext().ensureActive() }
            catch (e: kotlinx.coroutines.CancellationException) { rendered.recycle(); throw e }
            bitmap = rendered
            checkpoint()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = "Could not render page ${page + 1}: ${e.message ?: "unsupported image"}" }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF111018))) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = close) { Text("← Library") }
            Text(book.title, Modifier.weight(1f), color = Color(0xFFF5E9E2), maxLines = 1)
            TextButton(onClick = { marksOpen = true }, enabled = pages.isNotEmpty()) { Text("Marks") }
        }
        if (!saveStatus.isNullOrBlank()) Text(saveStatus, Modifier.padding(horizontal = 14.dp), color = Color(0xFFE1A0AA), style = MaterialTheme.typography.labelSmall)
        if (message.isNotBlank()) Text(message, Modifier.padding(horizontal = 14.dp), color = Color(0xFFE1A0AA), style = MaterialTheme.typography.labelSmall)
        when {
            error != null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error.orEmpty(), Modifier.padding(24.dp), color = Color(0xFFFFB8B8))
                    TextButton(onClick = { if (pages.isEmpty()) indexAttempt++ else renderAttempt++ }, modifier = Modifier.testTag("comic-retry")) { Text("Retry") }
                }
            }
            loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            bitmap != null -> Box(
                Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    .pointerInput(page, pages.size, direction, scale) {
                        var drag = 0f
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, amount -> drag += amount; change.consume() },
                            onDragEnd = {
                                val delta = comicSwipePageDelta(drag, direction, zoomed = scale > 1.01f)
                                page = (page + delta).coerceIn(0, pages.lastIndex)
                                drag = 0f
                            },
                            onDragCancel = { drag = 0f }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap!!.asImageBitmap(),
                    contentDescription = "Comic page ${page + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale; translationX = offsetX; translationY = offsetY
                    }.transformable(transform).testTag("comic-page")
                )
            }
            else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No comic page is available.", color = Color.White)
            }
        }
        if (pages.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { page--; }, enabled = page > 0) { Text("Previous") }
                TextButton(onClick = { pageJumpOpen = true }, modifier = Modifier.testTag("comic-page-count")) {
                    Text("${page + 1} / ${pages.size}", color = Color(0xFFF5E9E2))
                }
                TextButton(onClick = { page++ }, enabled = page < pages.lastIndex) { Text("Next") }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { scale = (scale / 1.25f).coerceAtLeast(1f); if (scale == 1f) { offsetX = 0f; offsetY = 0f } }) { Text("−") }
                TextButton(onClick = { scale = (scale * 1.25f).coerceAtMost(4f) }) { Text("Zoom") }
                TextButton(onClick = {
                    val saved = page
                    scope.launch {
                        runCatching {
                            dao.addBookmark(Bookmark(UUID.randomUUID().toString(), book.id, saved, "Page ${saved + 1}"))
                        }.onSuccess { message = "Bookmark saved" }.onFailure { message = "Could not save bookmark" }
                    }
                }) { Text("Bookmark") }
                ComicDirectionButton(direction) {
                    direction = if (direction == ComicReadingDirection.LEFT_TO_RIGHT) ComicReadingDirection.RIGHT_TO_LEFT else ComicReadingDirection.LEFT_TO_RIGHT
                    readerPrefs.edit().putBoolean("right-to-left", direction == ComicReadingDirection.RIGHT_TO_LEFT).apply()
                }
            }
        }
    }

    if (pageJumpOpen && pages.isNotEmpty()) {
        ComicPageJumpDialog(page + 1, pages.size, onDismiss = { pageJumpOpen = false }) { target ->
            page = target
            pageJumpOpen = false
        }
    }

    if (marksOpen) AlertDialog(
        onDismissRequest = { marksOpen = false },
        title = { Text("Comic bookmarks") },
        text = {
            Column(Modifier.heightIn(max = 360.dp)) {
                if (bookmarks.isEmpty()) Text("No bookmarks yet")
                LazyColumn {
                    items(bookmarks) { mark ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { page = mark.position.coerceIn(0, pages.lastIndex); marksOpen = false }, modifier = Modifier.weight(1f)) {
                                Text(mark.label)
                            }
                            TextButton(onClick = {
                                scope.launch { runCatching { dao.removeBookmark(mark.id, book.id) }.onFailure { message = "Could not remove bookmark" } }
                            }) { Text("Remove") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { marksOpen = false }) { Text("Close") } }
    )
}
