package com.crimson.library

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.Room
import com.crimson.library.data.BookmarkEntity
import com.crimson.library.data.LibraryDatabase
import com.crimson.library.data.ReadingPositionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val PdfInk = Color(0xFF171323)
private val PdfPlum = Color(0xFF27172A)
private val PdfWine = Color(0xFF64283F)
private val PdfRose = Color(0xFFB34D69)
private val PdfPaper = Color(0xFFF2E5CD)
private val PdfMuted = Color(0xFFD69AA8)

class PdfReaderActivity : ComponentActivity() {
    companion object {
        const val EXTRA_EDITION_ID = "pdf_edition_id"
        const val EXTRA_FILE_PATH = "pdf_file_path"
        const val EXTRA_TITLE = "pdf_title"
    }

    private val database by lazy {
        Room.databaseBuilder(applicationContext, LibraryDatabase::class.java, "crimson-library.db")
            .addMigrations(
                LibraryDatabase.MIGRATION_1_2,
                LibraryDatabase.MIGRATION_2_3,
                LibraryDatabase.MIGRATION_3_4,
                LibraryDatabase.MIGRATION_4_5,
                LibraryDatabase.MIGRATION_5_6,
                LibraryDatabase.MIGRATION_6_7,
                LibraryDatabase.MIGRATION_7_8
            )
            .build()
    }
    private val rendererLock = Any()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var pageCount by mutableIntStateOf(0)
    private var initialPage by mutableIntStateOf(0)
    private var loadError by mutableStateOf<String?>(null)
    private var currentPage by mutableIntStateOf(0)
    private var title by mutableStateOf("PDF")
    private var readerTheme by mutableStateOf("Sepia")
    private val readerSettings by lazy { getSharedPreferences("crimson-reader-settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val editionId = intent.getStringExtra(EXTRA_EDITION_ID) ?: run { finish(); return }
        val path = intent.getStringExtra(EXTRA_FILE_PATH) ?: run { finish(); return }
        title = intent.getStringExtra(EXTRA_TITLE) ?: "PDF"
        readerTheme = readerSettings.getString("theme", "Sepia") ?: "Sepia"
        setContent {
            MaterialTheme {
                when {
                    loadError != null -> PdfMessage(loadError ?: "Unable to open this PDF", onBack = ::finish)
                    pageCount <= 0 -> PdfMessage("Opening your document…", onBack = ::finish)
                    else -> PdfReaderScreen(
                        title = title,
                        readerTheme = readerTheme,
                        onThemeChanged = { selected ->
                            readerTheme = selected
                            readerSettings.edit().putString("theme", selected).apply()
                        },
                        editionId = editionId,
                        pageCount = pageCount,
                        initialPage = initialPage,
                        loadPage = ::renderPage,
                        bookmarks = database.libraryDao().observeBookmarks(editionId),
                        onPageChanged = { page ->
                            currentPage = page
                            val progress = if (pageCount <= 1) 1f else page.toFloat() / (pageCount - 1).toFloat()
                            lifecycleScope.launch(Dispatchers.IO) {
                                database.libraryDao().savePosition(
                                    ReadingPositionEntity(
                                        id = editionId,
                                        editionId = editionId,
                                        locator = "pdf:$page",
                                        progress = progress.coerceIn(0f, 1f),
                                        updatedAt = System.currentTimeMillis(),
                                        revision = 1L
                                    )
                                )
                            }
                        },
                        onOpenJournal = { page ->
                            startActivity(Intent(this@PdfReaderActivity, ReadingJournalActivity::class.java).apply {
                                putExtra(ReadingJournalActivity.EXTRA_EDITION_ID, editionId)
                                putExtra(ReadingJournalActivity.EXTRA_TITLE, title)
                                putExtra(ReadingJournalActivity.EXTRA_LOCATOR, "pdf:$page")
                                putExtra(ReadingJournalActivity.EXTRA_LOCATION_LABEL, "Page ${page + 1}")
                            })
                        },
                        onBookmark = { page ->
                            lifecycleScope.launch(Dispatchers.IO) {
                                database.libraryDao().insertBookmark(
                                    BookmarkEntity(
                                        id = UUID.randomUUID().toString(),
                                        editionId = editionId,
                                        locator = "pdf:$page",
                                        label = "Page ${page + 1}",
                                        createdAt = System.currentTimeMillis()
                                    )
                                )
                            }
                        },
                        onBack = ::finish
                    )
                }
            }
        }
        lifecycleScope.launch {
            runCatching {
                val opened = withContext(Dispatchers.IO) {
                    val file = File(path)
                    require(file.isFile && file.length() > 0L) { "The imported PDF is missing or empty." }
                    val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    try {
                        val pdf = PdfRenderer(fd)
                        val saved = database.libraryDao().getPosition(editionId)
                        descriptor = fd
                        renderer = pdf
                        val page = saved?.locator?.removePrefix("pdf:")?.toIntOrNull() ?: 0
                        Triple(pdf.pageCount, page, Unit)
                    } catch (error: Throwable) {
                        fd.close()
                        throw error
                    }
                }
                pageCount = opened.first
                initialPage = opened.second.coerceIn(0, (opened.first - 1).coerceAtLeast(0))
                currentPage = initialPage
            }.onFailure { error ->
                loadError = error.message ?: "Unable to open this PDF."
            }
        }
    }

    private fun renderPage(index: Int, targetWidth: Int): Bitmap? = synchronized(rendererLock) {
        val pdf = renderer ?: return@synchronized null
        if (index !in 0 until pdf.pageCount) return@synchronized null
        val page = pdf.openPage(index)
        try {
            val width = targetWidth.coerceIn(320, 2400)
            val height = (width.toDouble() * page.height / page.width).toInt().coerceIn(320, 3600)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        } finally {
            page.close()
        }
    }

    override fun onDestroy() {
        synchronized(rendererLock) {
            renderer?.close()
            renderer = null
            descriptor?.close()
            descriptor = null
        }
        super.onDestroy()
    }
}

@Composable
private fun PdfMessage(message: String, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(PdfPlum).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("CRIMSON", color = PdfMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        Spacer(Modifier.height(18.dp))
        Text(message, color = PdfPaper, fontFamily = FontFamily.Serif, fontSize = 20.sp)
        Spacer(Modifier.height(22.dp))
        TextButton(onClick = onBack) { Text("RETURN TO LIBRARY", color = PdfRose) }
    }
}

@Composable
private fun PdfReaderScreen(
    title: String,
    readerTheme: String,
    onThemeChanged: (String) -> Unit,
    editionId: String,
    pageCount: Int,
    initialPage: Int,
    loadPage: (Int, Int) -> Bitmap?,
    bookmarks: kotlinx.coroutines.flow.Flow<List<BookmarkEntity>>,
    onPageChanged: (Int) -> Unit,
    onBookmark: (Int) -> Unit,
    onOpenJournal: (Int) -> Unit,
    onBack: () -> Unit
) {
    var page by remember(editionId) { mutableIntStateOf(initialPage) }
    var showMarks by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }
    val frame = when (readerTheme) { "Dark" -> Color(0xFF171323); "Light" -> Color(0xFFECE8E1); else -> PdfPlum }
    val frameText = if (readerTheme == "Light") Color(0xFF29212B) else PdfPaper
    val frameMuted = if (readerTheme == "Light") PdfWine else PdfMuted
    var scale by remember { mutableFloatStateOf(1f) }
    val marks by bookmarks.collectAsState(initial = emptyList())
    val density = LocalDensity.current
    fun moveTo(next: Int) {
        val safe = next.coerceIn(0, pageCount - 1)
        if (safe != page) {
            page = safe
            scale = 1f
            onPageChanged(safe)
        }
    }
    Column(Modifier.fillMaxSize().background(frame)) {
        Row(
            Modifier.fillMaxWidth().background(if (readerTheme == "Light") Color(0xFFD8D0C5) else PdfInk).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("LIBRARY", color = PdfMuted, fontSize = 10.sp) }
            Column(Modifier.weight(1f)) {
                Text(title, color = frameText, maxLines = 1, fontFamily = FontFamily.Serif, fontSize = 15.sp)
                Text("PDF DOCUMENT", color = PdfMuted, fontSize = 8.sp, letterSpacing = 1.5.sp)
            }
            TextButton(onClick = { showAppearance = true }) { Text("Aa", color = PdfRose, fontSize = 12.sp) }
            TextButton(onClick = { onOpenJournal(page) }) { Text("JOURNAL", color = PdfRose, fontSize = 10.sp) }
            TextButton(onClick = { showMarks = true }) { Text("MARKS", color = PdfRose, fontSize = 10.sp) }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("PAGE ${page + 1} OF $pageCount", color = frameMuted, fontSize = 10.sp, letterSpacing = 1.sp)
            TextButton(onClick = { onBookmark(page) }) { Text("＋ BOOKMARK", color = PdfRose, fontSize = 10.sp) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            val widthPx = with(density) { maxWidth.roundToPx() }
            var bitmap by remember(page, widthPx) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
            LaunchedEffect(page, widthPx) {
                bitmap = withContext(Dispatchers.IO) { loadPage(page, widthPx)?.asImageBitmap() }
            }
            val transform = rememberTransformableState { zoom, _, _ ->
                scale = (scale * zoom).coerceIn(1f, 4f)
            }
            var dragDistance by remember(page) { mutableFloatStateOf(0f) }
            Box(
                Modifier.fillMaxSize()
                    .transformable(transform)
                    .pointerInput(page) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { _, amount -> dragDistance += amount },
                            onDragEnd = {
                                if (dragDistance < -70f) moveTo(page + 1)
                                if (dragDistance > 70f) moveTo(page - 1)
                                dragDistance = 0f
                            },
                            onDragCancel = { dragDistance = 0f }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (bitmap == null) {
                    CircularProgressIndicator(color = PdfRose)
                } else {
                    Image(
                        bitmap = bitmap!!,
                        contentDescription = "PDF page ${page + 1}",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth()
                            .graphicsLayer(scaleX = scale, scaleY = scale)
                    )
                }
            }
        }
        LinearProgressIndicator(
            progress = { (page + 1).toFloat() / pageCount.toFloat() },
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = PdfRose,
            trackColor = PdfWine
        )
        Row(
            Modifier.fillMaxWidth().background(if (readerTheme == "Light") Color(0xFFD8D0C5) else PdfInk).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { moveTo(page - 1) }, enabled = page > 0) { Text("PREVIOUS", color = frameMuted, fontSize = 10.sp) }
            Text("${((page + 1).toFloat() / pageCount * 100).toInt()}%", color = frameText, fontSize = 11.sp)
            TextButton(onClick = { moveTo(page + 1) }, enabled = page < pageCount - 1) { Text("NEXT", color = frameMuted, fontSize = 10.sp) }
        }
    }

    if (showAppearance) {
        AlertDialog(
            onDismissRequest = { showAppearance = false },
            containerColor = PdfPlum,
            title = { Text("Reader surroundings", color = PdfPaper, fontFamily = FontFamily.Serif) },
            text = {
                Column {
                    listOf("Sepia", "Light", "Dark").forEach { option ->
                        TextButton(onClick = {
                            onThemeChanged(option)
                            showAppearance = false
                        }) {
                            Text(if (readerTheme == option) "✓ $option" else option, color = PdfRose)
                        }
                    }
                    Text("The original PDF page is preserved. This changes the space around it.", color = PdfMuted, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showAppearance = false }) { Text("CLOSE", color = PdfMuted) } }
        )
    }
    if (showMarks) {
        AlertDialog(
            onDismissRequest = { showMarks = false },
            containerColor = PdfPlum,
            title = { Text("Your bookmarks", color = PdfPaper, fontFamily = FontFamily.Serif) },
            text = {
                if (marks.isEmpty()) Text("No bookmarks in this edition yet.", color = PdfMuted)
                else LazyColumn {
                    items(marks, key = { it.id }) { mark ->
                        TextButton(onClick = {
                            val target = mark.locator.removePrefix("pdf:").toIntOrNull()
                            if (target != null) moveTo(target)
                            showMarks = false
                        }) {
                            Text(mark.label, color = PdfRose)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMarks = false }) { Text("CLOSE", color = PdfMuted) } }
        )
    }
}
