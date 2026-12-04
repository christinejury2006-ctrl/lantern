package com.crimson.library

import android.net.Uri
import android.content.Intent
import android.os.Bundle
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.room.Room
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import android.content.ComponentName
import com.crimson.library.data.*
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF171323)
private val Plum = Color(0xFF27172A)
private val Wine = Color(0xFF64283F)
private val Rose = Color(0xFFB34D69)
private val Paper = Color(0xFFF2E5CD)
private val Muted = Color(0xFFD69AA8)

class MainActivity : ComponentActivity() {
    private var pendingEditionWorkId: String? = null
    private var mediaController: MediaController? = null
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var nowPlayingTitle by mutableStateOf<String?>(null)
    private var nowPlayingAuthor by mutableStateOf<String?>(null)
    private var audioIsPlaying by mutableStateOf(false)
    private var playbackPositionMs by mutableStateOf(0L)
    private var playbackDurationMs by mutableStateOf(0L)
    private var positionTickerJob: Job? = null
    private val database by lazy {
        Room.databaseBuilder(applicationContext, LibraryDatabase::class.java, "crimson-library.db").addMigrations(LibraryDatabase.MIGRATION_1_2, LibraryDatabase.MIGRATION_2_3, LibraryDatabase.MIGRATION_3_4, LibraryDatabase.MIGRATION_4_5, LibraryDatabase.MIGRATION_5_6, LibraryDatabase.MIGRATION_6_7, LibraryDatabase.MIGRATION_7_8).build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CrimsonTheme {
                val rows by database.libraryDao().observeLibrary().collectAsState(initial = emptyList())
                val collections by database.libraryDao().observeCollections().collectAsState(initial = emptyList())
                CrimsonHome(
                    rows = rows,
                    collections = collections,
                    onCreateCollection = ::createCollection,
                    onAddToCollection = ::addToCollection,
                    onRenameCollection = ::renameCollection,
                    onDeleteCollection = ::deleteCollection,
                    onEditMetadata = ::editMetadata,
                    onImport = ::importTextFile,
                    onImportAudio = ::importAudioFile,
                    onImportEdition = { row, _ -> pendingEditionWorkId = row.workId },
                    onImportCancelled = { pendingEditionWorkId = null },
                    onOpen = ::openText,
                    onPlayAudio = ::playAudiobook,
                    nowPlayingTitle = nowPlayingTitle,
                    nowPlayingAuthor = nowPlayingAuthor,
                    playbackPositionMs = playbackPositionMs,
                    playbackDurationMs = playbackDurationMs,
                    audioIsPlaying = audioIsPlaying,
                    onTogglePlayback = ::togglePlayback,
                    onSeekBack = { mediaController?.seekBack() },
                    onSeekForward = { mediaController?.seekForward() },
                    onSeekTo = { position -> mediaController?.seekTo(position.coerceAtLeast(0L)) },
                    onSetPlaybackSpeed = { speed -> mediaController?.setPlaybackSpeed(speed) },
                    onSetSleepTimer = ::setSleepTimer
                )
            }
        }
    }

    private fun createCollection(name: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val clean = name.trim()
            if (clean.isNotEmpty()) database.libraryDao().insertCollection(CollectionEntity(UUID.randomUUID().toString(), clean, System.currentTimeMillis()))
        }
    }

    private fun renameCollection(collectionId: String, name: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val clean = name.trim()
            if (clean.isNotEmpty()) database.libraryDao().renameCollection(collectionId, clean)
        }
    }

    private fun deleteCollection(collectionId: String) {
        lifecycleScope.launch(Dispatchers.IO) { database.libraryDao().deleteCollection(collectionId) }
    }

    private fun addToCollection(row: LibraryRow, collectionId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            database.libraryDao().addWorkToCollection(CollectionBookEntity(collectionId, row.workId, System.currentTimeMillis()))
        }
    }

    private fun editMetadata(row: LibraryRow, title: String, subtitle: String?, description: String?, author: String?, publisher: String?) {
        lifecycleScope.launch(Dispatchers.IO) {
            database.libraryDao().updateWorkMetadata(row.workId, row.editionId, title.trim().ifBlank { row.title }, subtitle?.trim()?.ifBlank { null }, description?.trim()?.ifBlank { null }, author?.trim()?.ifBlank { null }, publisher?.trim()?.ifBlank { null })
        }
    }

    private fun importTextFile(uri: Uri) {
        val targetWorkId = pendingEditionWorkId
        pendingEditionWorkId = null
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val resolver = contentResolver
                    val displayName = resolver.query(uri, null, null, null, null)?.use { cursor ->
                        val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else null
                    } ?: "Imported book.txt"
                    val extension = displayName.substringAfterLast('.', "").lowercase()
                    require(extension in setOf("txt", "epub", "pdf", "mobi", "azw3", "html", "htm", "docx")) {
                        "Supported book files: EPUB, PDF, MOBI, AZW3, HTML, DOCX and TXT."
                    }
                    val format = extension.uppercase()
                    val id = UUID.randomUUID().toString()
                    val directory = File(filesDir, "books").apply { mkdirs() }
                    val destination = File(directory, "$id.$extension")
                    var extractedCover: File? = null
                    var extractedReaderFile: File? = null
                    try {
                        val sourceDigest = MessageDigest.getInstance("SHA-256")
                        resolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(destination).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    sourceDigest.update(buffer, 0, count)
                                    output.write(buffer, 0, count)
                                }
                                output.fd.sync()
                            }
                        } ?: error("The selected document could not be opened.")
                        require(destination.isFile && destination.length() > 0L) {
                            "The selected document is empty or could not be copied."
                        }
                        val sourceHash = sourceDigest.digest().toHex()
                        val destinationHash = sha256(destination)
                        check(sourceHash == destinationHash) {
                            "The private copy did not pass its integrity check."
                        }
                        val epub = if (format == "EPUB") EpubMetadataExtractor.extract(destination) else null
                        val mobi = if (format == "MOBI" || format == "AZW3") runCatching { MobiDocumentExtractor.extract(destination) }.getOrNull() else null
                        val editionId = UUID.randomUUID().toString()
                        if (targetWorkId == null && epub?.coverBytes != null && epub.coverExtension != null) {
                            val coverDirectory = File(filesDir, "covers").apply { mkdirs() }
                            extractedCover = File(coverDirectory, "$id.${epub.coverExtension}")
                            extractedCover!!.writeBytes(epub.coverBytes)
                        } else if (targetWorkId == null && mobi?.coverBytes != null && mobi.coverExtension != null) {
                            val coverDirectory = File(filesDir, "covers").apply { mkdirs() }
                            extractedCover = File(coverDirectory, "$id.${mobi.coverExtension}")
                            extractedCover!!.writeBytes(mobi.coverBytes)
                        }
                        if (mobi != null) {
                            val readerDirectory = File(cacheDir, "mobi-reader").apply { mkdirs() }
                            extractedReaderFile = File(readerDirectory, "$editionId.html")
                            val temporary = File(readerDirectory, "$editionId.html.tmp")
                            temporary.writeText(mobi.html, Charsets.UTF_8)
                            check(temporary.renameTo(extractedReaderFile!!)) { "Could not prepare the Kindle book for reading." }
                        }
                        val now = System.currentTimeMillis()
                        val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { "Untitled" }
                        val title = epub?.title?.takeIf { it.isNotBlank() } ?: mobi?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
                        val work = WorkEntity(
                            id = id,
                            title = title,
                            description = epub?.description ?: mobi?.description?.ifBlank { null },
                            createdAt = now,
                            author = epub?.author ?: mobi?.author?.ifBlank { null },
                            coverPath = extractedCover?.absolutePath
                        )
                        val edition = EditionEntity(
                            id = editionId,
                            workId = targetWorkId ?: id,
                            format = format,
                            language = epub?.language ?: mobi?.language?.ifBlank { null },
                            publisher = epub?.publisher ?: mobi?.publisher?.ifBlank { null },
                            createdAt = now
                        )
                        val asset = FileAssetEntity(
                            id = UUID.randomUUID().toString(),
                            editionId = edition.id,
                            originalFilename = displayName,
                            internalPath = destination.absolutePath,
                            mimeType = resolver.getType(uri),
                            sizeBytes = destination.length(),
                            sha256 = destinationHash,
                            importedAt = now
                        )
                        if (targetWorkId == null) database.libraryDao().insertImportedBook(work, edition, asset)
                        else database.libraryDao().insertImportedEdition(edition, asset)
                    } catch (error: Throwable) {
                        destination.delete()
                        extractedCover?.delete()
                        extractedReaderFile?.delete()
                        throw error
                    }
                }
            }.onFailure { error ->
                android.widget.Toast.makeText(this@MainActivity, error.message ?: "Import failed", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun importAudioFile(uri: Uri) {
        val targetWorkId = pendingEditionWorkId
        pendingEditionWorkId = null
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val resolver = contentResolver
                    val displayName = resolver.query(uri, null, null, null, null)?.use { cursor ->
                        val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else null
                    } ?: "Imported audio"
                    val extension = displayName.substringAfterLast('.', "").lowercase()
                    require(extension in setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "wav")) {
                        "Supported audiobook files are MP3, M4A, M4B, AAC, FLAC, OGG and WAV."
                    }
                    val id = UUID.randomUUID().toString()
                    val directory = File(filesDir, "audiobooks").apply { mkdirs() }
                    val destination = File(directory, "$id.$extension")
                    try {
                        val sourceDigest = MessageDigest.getInstance("SHA-256")
                        resolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(destination).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    sourceDigest.update(buffer, 0, count)
                                    output.write(buffer, 0, count)
                                }
                                output.fd.sync()
                            }
                        } ?: error("The selected audio file could not be opened.")
                        require(destination.isFile && destination.length() > 0L) {
                            "The selected audio file is empty or could not be copied."
                        }
                        val sourceHash = sourceDigest.digest().toHex()
                        val destinationHash = sha256(destination)
                        check(sourceHash == destinationHash) { "The private audio copy failed its integrity check." }
                        val now = System.currentTimeMillis()
                        val title = displayName.substringBeforeLast('.').ifBlank { "Untitled audiobook" }
                        val work = WorkEntity(id, title, createdAt = now)
                        val edition = EditionEntity(UUID.randomUUID().toString(), targetWorkId ?: id, extension.uppercase(), createdAt = now)
                        val asset = FileAssetEntity(
                            id = UUID.randomUUID().toString(),
                            editionId = edition.id,
                            originalFilename = displayName,
                            internalPath = destination.absolutePath,
                            mimeType = resolver.getType(uri),
                            sizeBytes = destination.length(),
                            sha256 = destinationHash,
                            importedAt = now
                        )
                        if (targetWorkId == null) database.libraryDao().insertImportedBook(work, edition, asset)
                        else database.libraryDao().insertImportedEdition(edition, asset)
                    } catch (error: Throwable) {
                        destination.delete()
                        throw error
                    }
                }
            }.onFailure { error ->
                android.widget.Toast.makeText(this@MainActivity, error.message ?: "Audio import failed", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun playAudiobook(row: LibraryRow) {
        val token = SessionToken(this, ComponentName(this, com.crimson.library.playback.PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        mediaControllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        mediaControllerFuture = future
        future.addListener({
            runCatching {
                val controller = future.get()
                mediaController = controller
                controller.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        audioIsPlaying = isPlaying
                        if (isPlaying) {
                            positionTickerJob?.cancel()
                            positionTickerJob = lifecycleScope.launch {
                                while (mediaController === controller && controller.isPlaying) {
                                    playbackPositionMs = controller.currentPosition.coerceAtLeast(0L)
                                    playbackDurationMs = controller.duration.takeIf { it >= 0L } ?: 0L
                                    delay(500L)
                                }
                            }
                        } else {
                            positionTickerJob?.cancel()
                            playbackPositionMs = controller.currentPosition.coerceAtLeast(0L)
                            playbackDurationMs = controller.duration.takeIf { it >= 0L } ?: 0L
                        }
                    }
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        playbackDurationMs = controller.duration.takeIf { it >= 0L } ?: 0L
                    }
                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int
                    ) {
                        playbackPositionMs = newPosition.positionMs.coerceAtLeast(0L)
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            "Crimson couldn't decode this audio file: ${error.errorCodeName}",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                })
                val metadata = MediaMetadata.Builder().setTitle(row.title).setArtist(row.author).build()
                val item = MediaItem.Builder()
                    .setMediaId(row.editionId)
                    .setUri(Uri.fromFile(File(row.internalPath)))
                    .setMediaMetadata(metadata)
                    .build()
                lifecycleScope.launch(Dispatchers.IO) {
                    // Read the saved locator before changing the service's current item.
                    // setMediaItem emits a position discontinuity that may checkpoint zero.
                    val saved = database.libraryDao().getListeningPosition(row.editionId)
                    withContext(Dispatchers.Main) {
                        controller.setMediaItem(item)
                        controller.setPlaybackSpeed((saved?.playbackSpeed ?: 1.0f).coerceIn(0.5f, 3.0f))
                        controller.seekTo((saved?.positionMs ?: 0L).coerceAtLeast(0L))
                        nowPlayingTitle = row.title
                        nowPlayingAuthor = row.author
                        playbackPositionMs = (saved?.positionMs ?: 0L).coerceAtLeast(0L)
                        playbackDurationMs = saved?.durationMs?.coerceAtLeast(0L) ?: 0L
                        controller.prepare()
                        controller.play()
                    }
                }
            }.onFailure { error ->
                android.widget.Toast.makeText(this, error.message ?: "Could not start audiobook", android.widget.Toast.LENGTH_LONG).show()
            }
        }, mainExecutor)
    }

    private fun setSleepTimer(minutes: Int?) {
        val controller = mediaController
        if (controller == null) {
            android.widget.Toast.makeText(this, "Start an audiobook before setting its sleep timer", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (minutes != null) require(minutes in setOf(5, 10, 15, 20, 30, 45, 60, 90))
        val command = SessionCommand(com.crimson.library.playback.PlaybackService.COMMAND_SET_SLEEP_TIMER, Bundle.EMPTY)
        val args = Bundle().apply {
            putInt(com.crimson.library.playback.PlaybackService.EXTRA_SLEEP_TIMER_MINUTES, minutes ?: 0)
        }
        controller.sendCustomCommand(command, args)
        val message = if (minutes == null) "Sleep timer cancelled" else "Sleep timer set for $minutes minutes"
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun togglePlayback() {
        val controller = mediaController ?: return
        if (controller.isPlaying) controller.pause() else controller.play()
    }

    override fun onDestroy() {
        positionTickerJob?.cancel()
        mediaControllerFuture?.let { MediaController.releaseFuture(it) }
        mediaControllerFuture = null
        mediaController = null
        super.onDestroy()
    }

    private suspend fun persistReadingPosition(editionId: String, line: Int, offset: Int, progress: Float, eventTime: Long) {
        database.libraryDao().savePosition(
            ReadingPositionEntity(
                id = editionId,
                editionId = editionId,
                locator = "$line:$offset",
                progress = progress.coerceIn(0f, 1f),
                updatedAt = eventTime,
                revision = 1L
            )
        )
    }

    private fun openText(row: LibraryRow) {
        if (row.format == "PDF") {
            startActivity(
                Intent(this, PdfReaderActivity::class.java)
                    .putExtra(PdfReaderActivity.EXTRA_EDITION_ID, row.editionId)
                    .putExtra(PdfReaderActivity.EXTRA_FILE_PATH, row.internalPath)
                    .putExtra(PdfReaderActivity.EXTRA_TITLE, row.title)
            )
            return
        }
        if (row.format == "EPUB") {
            startActivity(
                Intent(this, EpubReaderActivity::class.java)
                    .putExtra(EpubReaderActivity.EXTRA_EDITION_ID, row.editionId)
                    .putExtra(EpubReaderActivity.EXTRA_FILE_PATH, row.internalPath)
                    .putExtra(EpubReaderActivity.EXTRA_TITLE, row.title)
            )
            return
        }
        if (row.format == "HTML" || row.format == "HTM") {
            startActivity(
                Intent(this, HtmlReaderActivity::class.java)
                    .putExtra(HtmlReaderActivity.EXTRA_EDITION_ID, row.editionId)
                    .putExtra(HtmlReaderActivity.EXTRA_FILE_PATH, row.internalPath)
                    .putExtra(HtmlReaderActivity.EXTRA_TITLE, row.title)
            )
            return
        }
        if (row.format == "DOCX") {
            startActivity(
                Intent(this, DocxReaderActivity::class.java)
                    .putExtra(DocxReaderActivity.EXTRA_EDITION_ID, row.editionId)
                    .putExtra(DocxReaderActivity.EXTRA_FILE_PATH, row.internalPath)
                    .putExtra(DocxReaderActivity.EXTRA_TITLE, row.title)
            )
            return
        }
        if (row.format == "MOBI" || row.format == "AZW3") {
            startActivity(
                Intent(this, MobiReaderActivity::class.java)
                    .putExtra(MobiReaderActivity.EXTRA_EDITION_ID, row.editionId)
                    .putExtra(MobiReaderActivity.EXTRA_FILE_PATH, row.internalPath)
                    .putExtra(MobiReaderActivity.EXTRA_TITLE, row.title)
            )
            return
        }
        if (row.format != "TXT") {
            android.widget.Toast.makeText(this, "This format does not have a reader yet.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val file = File(row.internalPath)
                if (!file.isFile) error("The imported book file is missing.")
                val content = readTextWithBom(file)
                val position = database.libraryDao().getPosition(row.editionId)
                content to position
            }
            val (content, position) = result
            val savedLine = position?.locator?.substringBefore(':')?.toIntOrNull() ?: 0
            val savedOffset = position?.locator?.substringAfter(':')?.toIntOrNull() ?: 0
            setContent {
                CrimsonTheme {
                    val bookmarks by database.libraryDao().observeBookmarks(row.editionId).collectAsState(initial = emptyList())
                    TextReaderScreen(
                        title = row.title,
                        editionId = row.editionId,
                        content = content,
                        bookmarks = bookmarks,
                        onAddBookmark = { line, offset ->
                            lifecycleScope.launch(Dispatchers.IO) {
                                database.libraryDao().insertBookmark(
                                    BookmarkEntity(
                                        id = UUID.randomUUID().toString(),
                                        editionId = row.editionId,
                                        locator = "$line:$offset",
                                        label = "Line ${line + 1}",
                                        createdAt = System.currentTimeMillis()
                                    )
                                )
                            }
                        },
                        initialLine = savedLine,
                        initialOffset = savedOffset,
                        onProgress = { line, offset, progress ->
                            val eventTime = System.currentTimeMillis()
                            lifecycleScope.launch(Dispatchers.IO) {
                                persistReadingPosition(row.editionId, line, offset, progress, eventTime)
                            }
                        },
                        onBack = { line, offset, progress ->
                            val eventTime = System.currentTimeMillis()
                            lifecycleScope.launch {
                                withContext(Dispatchers.IO) {
                                    persistReadingPosition(row.editionId, line, offset, progress, eventTime)
                                }
                                setContent {
                                    CrimsonTheme {
                                        val rows by database.libraryDao().observeLibrary().collectAsState(initial = emptyList())
                                        val collections by database.libraryDao().observeCollections().collectAsState(initial = emptyList())
                                        CrimsonHome(
                                            rows = rows,
                                            collections = collections,
                                            onCreateCollection = ::createCollection,
                                            onAddToCollection = ::addToCollection,
                                            onRenameCollection = ::renameCollection,
                                            onDeleteCollection = ::deleteCollection,
                                            onEditMetadata = ::editMetadata,
                                            onImport = ::importTextFile,
                                            onImportAudio = ::importAudioFile,
                    onImportEdition = { row, _ -> pendingEditionWorkId = row.workId },
                    onImportCancelled = { pendingEditionWorkId = null },
                                            onOpen = ::openText,
                                            onPlayAudio = ::playAudiobook,
                                            nowPlayingTitle = nowPlayingTitle,
                                            nowPlayingAuthor = nowPlayingAuthor,
                                            playbackPositionMs = playbackPositionMs,
                                            playbackDurationMs = playbackDurationMs,
                                            audioIsPlaying = audioIsPlaying,
                                            onTogglePlayback = ::togglePlayback,
                                            onSeekBack = { mediaController?.seekBack() },
                                            onSeekForward = { mediaController?.seekForward() },
                                            onSeekTo = { position -> mediaController?.seekTo(position.coerceAtLeast(0L)) },
                                            onSetPlaybackSpeed = { speed -> mediaController?.setPlaybackSpeed(speed) },
                                            onSetSleepTimer = ::setSleepTimer
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CrimsonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = Rose, onPrimary = Ink, background = Ink,
            surface = Plum, onSurface = Paper, onBackground = Paper
        ),
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CrimsonHome(
    rows: List<LibraryRow>,
    collections: List<CollectionEntity>,
    onCreateCollection: (String) -> Unit,
    onAddToCollection: (LibraryRow, String) -> Unit,
    onRenameCollection: (String, String) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onEditMetadata: (LibraryRow, String, String?, String?, String?, String?) -> Unit,
    onImport: (Uri) -> Unit,
    onImportAudio: (Uri) -> Unit,
    onImportEdition: (LibraryRow, Boolean) -> Unit,
    onImportCancelled: () -> Unit,
    onOpen: (LibraryRow) -> Unit,
    onPlayAudio: (LibraryRow) -> Unit,
    nowPlayingTitle: String?,
    nowPlayingAuthor: String?,
    playbackPositionMs: Long,
    playbackDurationMs: Long,
    audioIsPlaying: Boolean,
    onTogglePlayback: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetSleepTimer: (Int?) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingRow by remember { mutableStateOf<LibraryRow?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editSubtitle by remember { mutableStateOf("") }
    var editDescription by remember { mutableStateOf("") }
    var editAuthor by remember { mutableStateOf("") }
    var editPublisher by remember { mutableStateOf("") }
    var shelfSearch by remember { mutableStateOf("") }
    var shelfFilter by remember { mutableStateOf("All Books") }
    var collectionName by remember { mutableStateOf("") }
    var showCreateCollection by remember { mutableStateOf(false) }
    var assigningRow by remember { mutableStateOf<LibraryRow?>(null) }
    var detailRow by remember { mutableStateOf<LibraryRow?>(null) }
    var showManageCollections by remember { mutableStateOf(false) }
    var renamingCollection by remember { mutableStateOf<CollectionEntity?>(null) }
    var renamedCollection by remember { mutableStateOf("") }
    val bookRows = rows
        .filter { it.format !in setOf("MP3", "M4A", "M4B", "AAC", "FLAC", "OGG", "WAV") }
        .groupBy { it.workId }
        .values
        .map { editions ->
            editions.firstOrNull { (it.readingProgress ?: 0f) > 0f }
                ?: editions.firstOrNull { it.format in setOf("EPUB", "TXT") }
                ?: editions.first()
        }
    val featuredRow = bookRows.firstOrNull { (it.readingProgress ?: 0f) > 0f } ?: bookRows.firstOrNull()
    val visibleTextRows = bookRows.filter { row ->
        val query = shelfSearch.trim()
        val matchesSearch = query.isBlank() || row.title.contains(query, true) || row.subtitle.orEmpty().contains(query, true) || row.description.orEmpty().contains(query, true) || row.originalFilename.contains(query, true)
        val progress = row.readingProgress ?: 0f
        val matchesFilter = when (shelfFilter) {
            "Reading" -> progress > 0f && progress < 1f
            "Saved" -> row.hasBookmarks
            else -> true
        }
        val matchesCollection = shelfFilter in setOf("All Books", "Reading", "Saved") || row.collectionIds.orEmpty().split(",").contains(shelfFilter)
        matchesSearch && matchesFilter && matchesCollection
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport(uri) else onImportCancelled()
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportAudio(uri) else onImportCancelled()
    }
    if (showCreateCollection) {
        AlertDialog(onDismissRequest = { showCreateCollection = false }, containerColor = Plum,
            title = { Text("Create a collection", color = Paper, fontFamily = FontFamily.Serif) },
            text = { OutlinedTextField(value = collectionName, onValueChange = { collectionName = it }, label = { Text("Collection name") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { if (collectionName.isNotBlank()) onCreateCollection(collectionName); collectionName = ""; showCreateCollection = false }) { Text("Create", color = Rose) } },
            dismissButton = { TextButton(onClick = { showCreateCollection = false }) { Text("Cancel", color = Muted) } })
    }
    if (showManageCollections) {
        AlertDialog(
            onDismissRequest = { showManageCollections = false },
            containerColor = Plum,
            title = { Text("Your collections", color = Paper, fontFamily = FontFamily.Serif) },
            text = {
                if (collections.isEmpty()) Text("You haven't created any collections yet.", color = Muted)
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    collections.forEach { collection ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(collection.name, color = Paper, modifier = Modifier.weight(1f))
                            TextButton(onClick = { renamedCollection = collection.name; renamingCollection = collection; showManageCollections = false }) { Text("Rename", color = Rose) }
                            TextButton(onClick = { onDeleteCollection(collection.id); if (shelfFilter == collection.id) shelfFilter = "All Books" }) { Text("Delete", color = Rose) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showManageCollections = false }) { Text("Done", color = Rose) } }
        )
    }
    if (renamingCollection != null) {
        AlertDialog(
            onDismissRequest = { renamingCollection = null },
            containerColor = Plum,
            title = { Text("Rename collection", color = Paper, fontFamily = FontFamily.Serif) },
            text = { OutlinedTextField(value = renamedCollection, onValueChange = { renamedCollection = it }, singleLine = true, label = { Text("Collection name") }) },
            confirmButton = { TextButton(onClick = { renamingCollection?.let { onRenameCollection(it.id, renamedCollection) }; renamingCollection = null }) { Text("Save", color = Rose) } },
            dismissButton = { TextButton(onClick = { renamingCollection = null }) { Text("Cancel", color = Muted) } }
        )
    }
    if (assigningRow != null) {
        AlertDialog(onDismissRequest = { assigningRow = null }, containerColor = Plum,
            title = { Text("Add to collection", color = Paper, fontFamily = FontFamily.Serif) },
            text = { if (collections.isEmpty()) Text("Create a collection first.", color = Muted) else Column { collections.forEach { collection -> TextButton(onClick = { assigningRow?.let { onAddToCollection(it, collection.id) }; assigningRow = null }) { Text(collection.name, color = Paper) } } } },
            confirmButton = { TextButton(onClick = { assigningRow = null }) { Text("Close", color = Rose) } })
    }
    if (detailRow != null) {
        val detail = detailRow!!
        AlertDialog(
            onDismissRequest = { detailRow = null },
            containerColor = Plum,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CrimsonBookCover(detail.title, detail.author, Modifier.width(54.dp).height(78.dp), compact = true, coverPath = detail.coverPath)
                    Text(detail.title, color = Paper, fontFamily = FontFamily.Serif, fontSize = 22.sp, modifier = Modifier.weight(1f))
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!detail.subtitle.isNullOrBlank()) Text(detail.subtitle, color = Rose, fontSize = 14.sp)
                    if (!detail.author.isNullOrBlank()) Text("By ${detail.author}", color = Paper.copy(alpha = 0.85f), fontSize = 13.sp)
                    if (!detail.publisher.isNullOrBlank()) Text(detail.publisher, color = Muted, fontSize = 12.sp)
                    Text(detail.description?.takeIf { it.isNotBlank() } ?: "A book in your personal Crimson library.", color = Muted)
                    Text("${detail.format}  ·  ${detail.originalFilename}", color = Paper.copy(alpha = 0.75f), fontSize = 12.sp)
                    val isAudioDetail = detail.format in setOf("MP3", "M4A", "M4B", "AAC", "FLAC", "OGG", "WAV")
                    if (isAudioDetail) {
                        val listenProgress = ((detail.listeningProgress ?: 0f).coerceIn(0f, 1f) * 100).toInt()
                        Text(if (detail.listeningProgress != null) "$listenProgress% listened" else "Not listened yet", color = Rose, fontSize = 11.sp)
                    } else {
                        LinearProgressIndicator(progress = (detail.readingProgress ?: 0f).coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth(), color = Rose, trackColor = Wine)
                        Text("${((detail.readingProgress ?: 0f).coerceIn(0f, 1f) * 100).toInt()}% read", color = Rose, fontSize = 11.sp)
                    }
                    val workEditions = rows.filter { it.workId == detail.workId }.distinctBy { it.editionId }
                    if (workEditions.size > 1) {
                        Divider(color = Wine.copy(alpha = 0.8f))
                        Text("AVAILABLE EDITIONS", color = Rose, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                        workEditions.forEach { edition ->
                            val audioEdition = edition.format in setOf("MP3", "M4A", "M4B", "AAC", "FLAC", "OGG", "WAV")
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(edition.format, color = Paper, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(edition.originalFilename, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val editionProgress = if (audioEdition) edition.listeningProgress else edition.readingProgress
                                    Text(
                                        if (editionProgress == null) "Not started" else "${(editionProgress.coerceIn(0f, 1f) * 100).toInt()}% ${if (audioEdition) "listened" else "read"}",
                                        color = Muted,
                                        fontSize = 10.sp
                                    )
                                }
                                TextButton(onClick = {
                                    detailRow = null
                                    if (audioEdition) onPlayAudio(edition) else onOpen(edition)
                                }) { Text(if (audioEdition) "Listen" else "Read", color = Rose) }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { assigningRow = detail; detailRow = null }) { Text("Add to collection", color = Rose) }
                        TextButton(onClick = { onImportEdition(detail, false); picker.launch(arrayOf("*/*")); detailRow = null }) { Text("Add reading edition", color = Rose) }
                        TextButton(onClick = { onImportEdition(detail, true); audioPicker.launch(arrayOf("audio/*")); detailRow = null }) { Text("Add audiobook", color = Rose) }
                        TextButton(onClick = { editingRow = detail; editTitle = detail.title; editSubtitle = detail.subtitle.orEmpty(); editDescription = detail.description.orEmpty(); editAuthor = detail.author.orEmpty(); editPublisher = detail.publisher.orEmpty(); detailRow = null }) { Text("Edit details", color = Rose) }
                    }
                }
            },
            confirmButton = {
                val isAudio = detail.format in setOf("MP3", "M4A", "M4B", "AAC", "FLAC", "OGG", "WAV")
                val readerAvailable = detail.format in setOf("TXT", "EPUB", "PDF")
                TextButton(
                    onClick = { detailRow = null; if (isAudio) onPlayAudio(detail) else onOpen(detail) },
                    enabled = isAudio || readerAvailable
                ) {
                    Text(if (isAudio) "Listen now" else if (readerAvailable) "Read now" else "Reader coming next")
                }
            },
            dismissButton = { TextButton(onClick = { detailRow = null }) { Text("Close", color = Muted) } }
        )
    }
    if (editingRow != null) {
        AlertDialog(
            onDismissRequest = { editingRow = null },
            containerColor = Plum,
            title = { Text("Edit book details", color = Paper, fontFamily = FontFamily.Serif) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = editTitle, onValueChange = { editTitle = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = editSubtitle, onValueChange = { editSubtitle = it }, label = { Text("Subtitle (optional)") }, singleLine = true)
                    OutlinedTextField(value = editAuthor, onValueChange = { editAuthor = it }, label = { Text("Author") }, singleLine = true)
                    OutlinedTextField(value = editPublisher, onValueChange = { editPublisher = it }, label = { Text("Publisher") }, singleLine = true)
                    OutlinedTextField(value = editDescription, onValueChange = { editDescription = it }, label = { Text("Description (optional)") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    editingRow?.let { onEditMetadata(it, editTitle, editSubtitle, editDescription, editAuthor, editPublisher) }
                    editingRow = null
                }) { Text("Save", color = Rose) }
            },
            dismissButton = { TextButton(onClick = { editingRow = null }) { Text("Cancel", color = Muted) } }
        )
    }
    Scaffold(
        containerColor = Ink,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("CRIMSON", color = Paper, fontSize = 12.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                        Text("Your private library", color = Muted, fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Plum) {
                val labels = listOf("Library", "Listen", "Journal", "Profile")
                val icons = listOf(Icons.Outlined.LocalLibrary, Icons.Outlined.Headphones, Icons.Outlined.MenuBook, Icons.Outlined.Book)
                labels.forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(icons[index], contentDescription = label) },
                        label = { Text(label) }
                    )
                }
            }
        },
        floatingActionButton = {
            if (selectedTab == 0 || selectedTab == 1) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (selectedTab == 0) picker.launch(arrayOf("*/*"))
                        else audioPicker.launch(arrayOf("audio/*"))
                    },
                    containerColor = Rose,
                    contentColor = Ink,
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text(if (selectedTab == 0) "Import book" else "Import audiobook") }
                )
            }
        }
    ) { padding ->
        if (selectedTab == 1) {
            val audioRows = rows
                .filter { it.format in setOf("MP3", "M4A", "M4B", "AAC", "FLAC", "OGG", "WAV") }
                .groupBy { it.workId }
                .values
                .map { editions ->
                    editions.firstOrNull { (it.listeningProgress ?: 0f) > 0f } ?: editions.first()
                }
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(18.dp))
                Text("THE LISTENING ROOM", color = Rose, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Text("Stories for your ears.", color = Paper, fontSize = 27.sp, fontFamily = FontFamily.Serif)
                Spacer(Modifier.height(16.dp))
                if (nowPlayingTitle != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Wine),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("NOW PLAYING", color = Paper.copy(alpha = 0.72f), fontSize = 9.sp, letterSpacing = 1.5.sp)
                                Text(nowPlayingTitle, color = Paper, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(nowPlayingAuthor?.takeIf { it.isNotBlank() } ?: "Personal audiobook", color = Muted, fontSize = 11.sp, maxLines = 1)
                                val safeDuration = playbackDurationMs.coerceAtLeast(0L)
                                val progress = if (safeDuration > 0L) (playbackPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f) else 0f
                                var scrubProgress by remember { mutableStateOf(progress) }
                                var isScrubbing by remember { mutableStateOf(false) }
                                LaunchedEffect(progress) {
                                    if (!isScrubbing) scrubProgress = progress
                                }
                                Slider(
                                    value = scrubProgress,
                                    onValueChange = { fraction ->
                                        isScrubbing = true
                                        scrubProgress = fraction
                                    },
                                    onValueChangeFinished = {
                                        if (safeDuration > 0L) onSeekTo((safeDuration * scrubProgress).toLong())
                                        isScrubbing = false
                                    },
                                    enabled = safeDuration > 0L,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = Paper,
                                        activeTrackColor = Rose,
                                        inactiveTrackColor = Paper.copy(alpha = 0.25f)
                                    )
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(formatPlaybackTime(playbackPositionMs), color = Muted, fontSize = 9.sp)
                                    Text("-${formatPlaybackTime((safeDuration - playbackPositionMs).coerceAtLeast(0L))}", color = Muted, fontSize = 9.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                        TextButton(onClick = { onSetPlaybackSpeed(speed) }, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                                            Text("${speed}x", color = Paper, fontSize = 10.sp)
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("SLEEP", color = Paper.copy(alpha = 0.7f), fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterVertically))
                                    listOf(15, 30, 45, 60).forEach { minutes ->
                                        TextButton(onClick = { onSetSleepTimer(minutes) }, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                                            Text("${minutes}m", color = Rose, fontSize = 10.sp)
                                        }
                                    }
                                    TextButton(onClick = { onSetSleepTimer(null) }, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                                        Text("Off", color = Muted, fontSize = 10.sp)
                                    }
                                }
                            }
                            IconButton(onClick = onSeekBack) {
                                Icon(Icons.Outlined.Replay10, contentDescription = "Back 10 seconds", tint = Paper)
                            }
                            IconButton(onClick = onTogglePlayback) {
                                Icon(
                                    if (audioIsPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = if (audioIsPlaying) "Pause" else "Play",
                                    tint = Paper
                                )
                            }
                            IconButton(onClick = onSeekForward) {
                                Icon(Icons.Outlined.Forward10, contentDescription = "Forward 10 seconds", tint = Paper)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                if (audioRows.isEmpty()) {
                    Text("Your audiobook shelf is empty. Import an MP3, M4A, M4B, AAC, FLAC, OGG or WAV file to begin.", color = Muted)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(audioRows, key = { it.assetId }) { row ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Plum),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth().clickable { onPlayAudio(row) }
                            ) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Headphones, contentDescription = null, tint = Rose)
                                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                                        Text(row.title, color = Paper, fontWeight = FontWeight.SemiBold)
                                        if (!row.subtitle.isNullOrBlank()) Text(row.subtitle, color = Rose, fontSize = 12.sp)
                                        Text(row.format + " · " + row.originalFilename, color = Muted, fontSize = 12.sp)
                                        row.listeningProgress?.let { progress ->
                                            LinearProgressIndicator(
                                                progress = progress.coerceIn(0f, 1f),
                                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                                color = Rose,
                                                trackColor = Wine
                                            )
                                            Text("${(progress.coerceIn(0f, 1f) * 100).toInt()}% listened", color = Muted, fontSize = 10.sp)
                                        }
                                    }
                                    IconButton(onClick = { assigningRow = row }) { Icon(Icons.Outlined.Add, contentDescription = "Add to collection", tint = Rose) }
                                    IconButton(onClick = {
                                        editingRow = row
                                        editTitle = row.title
                                        editSubtitle = row.subtitle.orEmpty()
                                        editDescription = row.description.orEmpty()
                                        editAuthor = row.author.orEmpty()
                                        editPublisher = row.publisher.orEmpty()
                                    }) { Icon(Icons.Outlined.Edit, contentDescription = "Edit audiobook details", tint = Rose) }
                                    Text("PLAY", color = Rose, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        } else if (selectedTab != 0) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(labelsForTab(selectedTab), color = Paper, fontSize = 28.sp, fontFamily = FontFamily.Serif)
                Text("This section will use the same Crimson catalogue.", color = Muted)
            }
        } else {
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(176.dp)) {
                    CrimsonBlossomScene(Modifier.fillMaxSize())
                    Column(Modifier.align(Alignment.BottomStart).padding(bottom = 17.dp)) {
                        Text("CRIMSON", color = Paper, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                        Text("A quiet place for stories.", color = Paper.copy(alpha = .82f), fontSize = 22.sp, fontFamily = FontFamily.Serif)
                        Text("YOUR PRIVATE LIBRARY", color = Rose, fontSize = 9.sp, letterSpacing = 1.8.sp)
                    }
                }
                Text("THE READING ROOM", color = Rose, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Text("A library that travels with you.", color = Paper, fontSize = 27.sp, fontFamily = FontFamily.Serif)
                Spacer(Modifier.height(18.dp))
                featuredRow?.let { featured ->
                    Card(colors = CardDefaults.cardColors(containerColor = Wine), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth().clickable { detailRow = featured }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            CrimsonBookCover(featured.title, featured.author, Modifier.width(76.dp).height(112.dp), coverPath = featured.coverPath)
                            Column(Modifier.padding(start = 16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(if ((featured.readingProgress ?: 0f) > 0f) "PICK UP WHERE YOU LEFT OFF" else "FEATURED FROM YOUR LIBRARY", color = Rose, fontSize = 9.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Bold)
                                Text(featured.title, color = Paper, fontSize = 19.sp, fontFamily = FontFamily.Serif, maxLines = 2)
                                if (!featured.subtitle.isNullOrBlank()) Text(featured.subtitle, color = Paper.copy(alpha = 0.72f), fontSize = 11.sp, maxLines = 1)
                                LinearProgressIndicator(progress = (featured.readingProgress ?: 0f).coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth(), color = Rose, trackColor = Plum)
                                Text("OPEN BOOK  ›", color = Paper, fontSize = 9.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Your collection", color = Paper, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("${bookRows.size} books", color = Muted, fontSize = 12.sp)
                    TextButton(onClick = { showCreateCollection = true }) { Text("+ Collection", color = Rose, fontSize = 12.sp) }
                    TextButton(onClick = { showManageCollections = true }) { Text("Manage", color = Muted, fontSize = 12.sp) }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = shelfSearch,
                    onValueChange = { shelfSearch = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search titles, descriptions, files...", color = Muted) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search library", tint = Rose) },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Paper, unfocusedTextColor = Paper, focusedBorderColor = Rose, unfocusedBorderColor = Wine, cursorColor = Rose)
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("All Books", "Reading", "Saved") + collections.map { it.id }) { filter ->
                        val label = collections.firstOrNull { it.id == filter }?.name ?: filter
                        FilterChip(selected = shelfFilter == filter, onClick = { shelfFilter = filter }, label = { Text(label) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Wine, selectedLabelColor = Paper, labelColor = Muted))
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (bookRows.isEmpty()) {
                    Card(colors = CardDefaults.cardColors(containerColor = Plum), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Your shelves are waiting.", color = Paper, fontSize = 21.sp, fontFamily = FontFamily.Serif)
                            Text("Import an EPUB, PDF, TXT or another supported book file. Crimson keeps the file and its catalogue record in private app storage.", color = Muted)
                            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Import your first book") }
                        }
                    }
                } else if (visibleTextRows.isEmpty()) {
                    Text(if (shelfSearch.isNotBlank()) "No books match that search." else "Nothing on this shelf yet.", color = Muted, modifier = Modifier.padding(vertical = 20.dp))
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(visibleTextRows, key = { it.assetId }) { row ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Plum),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth().clickable { detailRow = row }
                            ) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CrimsonBookCover(row.title, row.author, Modifier.width(48.dp).height(72.dp), compact = true, coverPath = row.coverPath)
                                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                                        Text(row.title, color = Paper, fontWeight = FontWeight.SemiBold)
                                        if (!row.subtitle.isNullOrBlank()) Text(row.subtitle, color = Rose, fontSize = 12.sp)
                                        Text("${row.format} · ${row.originalFilename}", color = Muted, fontSize = 12.sp)
                                        if (!row.description.isNullOrBlank()) Text(row.description, color = Muted, fontSize = 12.sp, maxLines = 2)
                                        LinearProgressIndicator(progress = (row.readingProgress ?: 0f).coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth().padding(top = 7.dp), color = Rose, trackColor = Wine)
                                    }
                                    IconButton(onClick = { assigningRow = row }) { Icon(Icons.Outlined.Add, contentDescription = "Add to collection", tint = Rose) }
                                    IconButton(onClick = {
                                        editingRow = row
                                        editTitle = row.title
                                        editSubtitle = row.subtitle.orEmpty()
                                        editDescription = row.description.orEmpty()
                                        editAuthor = row.author.orEmpty()
                                        editPublisher = row.publisher.orEmpty()
                                    }) { Icon(Icons.Outlined.Edit, contentDescription = "Edit book details", tint = Rose) }
                                    Text("OPEN", color = Rose, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CrimsonBlossomScene(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "crimson-blossom-fall")
    val falling = (0 until 18).map { index ->
        transition.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6800 + (index % 6) * 900, delayMillis = index * 370, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "falling-petal-$index"
        ).value
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val trunk = Path().apply { moveTo(w * .78f, h * 1.08f); cubicTo(w * .72f, h * .82f, w * .79f, h * .54f, w * .75f, h * .22f) }
        drawPath(trunk, Color(0xFF713047), style = Stroke(width = 9.dp.toPx()))
        val branches = listOf(
            Path().apply { moveTo(w * .76f, h * .60f); cubicTo(w * .63f, h * .48f, w * .58f, h * .38f, w * .53f, h * .27f) },
            Path().apply { moveTo(w * .77f, h * .48f); cubicTo(w * .88f, h * .37f, w * .91f, h * .27f, w * .94f, h * .17f) },
            Path().apply { moveTo(w * .75f, h * .34f); cubicTo(w * .69f, h * .24f, w * .68f, h * .15f, w * .67f, h * .08f) },
            Path().apply { moveTo(w * .76f, h * .70f); cubicTo(w * .87f, h * .61f, w * .91f, h * .56f, w * .97f, h * .48f) }
        )
        branches.forEach { drawPath(it, Color(0xFF713047), style = Stroke(width = 4.dp.toPx())) }
        val clusters = listOf(Offset(.53f, .25f), Offset(.60f, .17f), Offset(.68f, .10f), Offset(.75f, .18f), Offset(.83f, .11f), Offset(.91f, .16f), Offset(.96f, .30f), Offset(.87f, .34f), Offset(.68f, .31f), Offset(.57f, .39f), Offset(.91f, .48f), Offset(.99f, .47f))
        clusters.forEachIndexed { index, point ->
            val cx = w * point.x; val cy = h * point.y
            val radius = (8 + (index % 4) * 2).dp.toPx()
            drawCircle(Color(0xFF8E2947).copy(alpha = .92f), radius, Offset(cx, cy))
            drawCircle(Color(0xFFC34D69).copy(alpha = .88f), radius * .66f, Offset(cx - radius * .48f, cy - radius * .25f))
            drawCircle(Color(0xFFD98A9C).copy(alpha = .82f), radius * .36f, Offset(cx + radius * .38f, cy + radius * .32f))
            drawCircle(Color(0xFFF0C5C9).copy(alpha = .9f), radius * .13f, Offset(cx, cy))
        }
        falling.forEachIndexed { index, progress ->
            val seedX = ((index * 37) % 100) / 100f
            val seedY = ((index * 23) % 100) / 100f
            val x = w * ((seedX + progress * .22f) % 1f)
            val y = h * ((seedY + progress) % 1f)
            val alpha = (.45f + .45f * kotlin.math.sin(progress * Math.PI).toFloat()).coerceIn(.25f, .9f)
            drawOval(color = if (index % 3 == 0) Color(0xFFE8A0AD).copy(alpha = alpha) else Color(0xFFB83D5C).copy(alpha = alpha), topLeft = Offset(x, y), size = Size((4 + index % 3).dp.toPx(), (7 + index % 4).dp.toPx()))
        }
        drawLine(Color(0xFF9B3A55).copy(alpha = .45f), Offset(w * .08f, h * .91f), Offset(w * .92f, h * .91f), strokeWidth = 1.dp.toPx())
    }
}
@Composable
private fun CrimsonBookCover(
    title: String,
    author: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    coverPath: String? = null
) {
    val coverBitmap = remember(coverPath) {
        coverPath?.let { path -> runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull() }
    }
    Box(modifier = modifier.background(Wine, RoundedCornerShape(topStart = 4.dp, topEnd = 11.dp, bottomEnd = 11.dp, bottomStart = 4.dp))) {
        if (coverBitmap != null) {
            Image(
                bitmap = coverBitmap,
                contentDescription = "$title cover",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(Modifier.width(3.dp).fillMaxHeight().background(Rose.copy(alpha = 0.8f)))
            Column(Modifier.fillMaxSize().padding(if (compact) 6.dp else 9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                Text("CRIMSON LIBRARY", color = Paper.copy(alpha = 0.72f), fontSize = if (compact) 5.sp else 7.sp, letterSpacing = 0.8.sp, maxLines = 1)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.width(if (compact) 17.dp else 25.dp).height(1.dp).background(Rose))
                    Text(title, color = Paper, fontFamily = FontFamily.Serif, fontSize = if (compact) 9.sp else 13.sp, lineHeight = if (compact) 10.sp else 15.sp, maxLines = if (compact) 4 else 5, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.width(if (compact) 17.dp else 25.dp).height(1.dp).background(Rose))
                }
                Text(author?.takeIf { it.isNotBlank() } ?: "PERSONAL EDITION", color = Paper.copy(alpha = 0.78f), fontSize = if (compact) 5.sp else 7.sp, maxLines = 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
private fun formatPlaybackTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1000L
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    val remainder = seconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, remainder) else "%d:%02d".format(minutes, remainder)
}

private fun labelsForTab(index: Int) = listOf("Library", "Listen", "Journal", "Profile").getOrElse(index) { "Library" }

@OptIn(FlowPreview::class)
@Composable
private fun TextReaderScreen(
    title: String,
    editionId: String,
    content: String,
    bookmarks: List<BookmarkEntity>,
    onAddBookmark: (line: Int, offset: Int) -> Unit,
    initialLine: Int,
    initialOffset: Int,
    onProgress: (line: Int, offset: Int, progress: Float) -> Unit,
    onBack: (line: Int, offset: Int, progress: Float) -> Unit
) {
    val lines = remember(content) { content.split('\n') }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val readerPrefs = remember { context.getSharedPreferences("crimson-reader-settings", android.content.Context.MODE_PRIVATE) }
    var fontSize by remember { mutableFloatStateOf(readerPrefs.getInt("fontSize", 18).toFloat()) }
    var lineHeight by remember { mutableFloatStateOf(fontSize * readerPrefs.getFloat("spacing", 1.65f)) }
    var readerTheme by remember { mutableStateOf(readerPrefs.getString("theme", "Sepia") ?: "Sepia") }
    var showChapters by remember { mutableStateOf(false) }
    var showNavigate by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var navigateLine by remember { mutableFloatStateOf(initialLine.toFloat()) }
    val chapterStops = remember(lines) { lines.mapIndexedNotNull { index, line -> if (line.trim().uppercase().let { it.startsWith("CHAPTER ") || it == "PROLOGUE" || it == "EPILOGUE" || it.startsWith("PART ") }) index to line.trim() else null } }
    val leaveReader = {
        val line = listState.firstVisibleItemIndex
        val offset = listState.firstVisibleItemScrollOffset
        val progress = if (lines.size <= 1) 1f else line.toFloat() / (lines.size - 1).toFloat()
        onBack(line, offset, progress.coerceIn(0f, 1f))
    }
    BackHandler { leaveReader() }
    LaunchedEffect(initialLine, initialOffset, lines.size) {
        val safeLine = initialLine.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        listState.scrollToItem(safeLine, initialOffset.coerceAtLeast(0))
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .debounce(700)
            .collect { (line, offset) ->
                val progress = if (lines.size <= 1) 1f else line.toFloat() / (lines.size - 1).toFloat()
                onProgress(line, offset, progress.coerceIn(0f, 1f))
            }
    }
    if (showChapters) AlertDialog(onDismissRequest = { showChapters = false }, containerColor = Plum, title = { Text("Chapters", color = Paper, fontFamily = FontFamily.Serif) }, text = { if (chapterStops.isEmpty()) Text("No chapter headings were detected in this text file.", color = Muted) else Column { chapterStops.forEach { (line, label) -> Text(label, color = Paper, modifier = Modifier.fillMaxWidth().clickable { scope.launch { listState.animateScrollToItem(line) }; showChapters = false }.padding(vertical = 9.dp)) } } }, confirmButton = { TextButton(onClick = { showChapters = false }) { Text("Close", color = Rose) } })
    if (showNavigate) AlertDialog(onDismissRequest = { showNavigate = false }, containerColor = Plum, title = { Text("Navigate", color = Paper, fontFamily = FontFamily.Serif) }, text = { Column { Text("Line ${navigateLine.toInt() + 1} of ${lines.size}", color = Paper); Slider(value = navigateLine.coerceIn(0f, (lines.size - 1).coerceAtLeast(0).toFloat()), onValueChange = { navigateLine = it }, valueRange = 0f..(lines.size - 1).coerceAtLeast(0).toFloat(), colors = SliderDefaults.colors(thumbColor = Rose, activeTrackColor = Rose)) } }, confirmButton = { TextButton(onClick = { scope.launch { listState.animateScrollToItem(navigateLine.toInt().coerceIn(0, lines.lastIndex.coerceAtLeast(0))) }; showNavigate = false }) { Text("Go", color = Rose) } }, dismissButton = { TextButton(onClick = { showNavigate = false }) { Text("Cancel", color = Muted) } })
    if (showAppearance) AlertDialog(
        onDismissRequest = { showAppearance = false },
        containerColor = Plum,
        title = { Text("Appearance", color = Paper, fontFamily = FontFamily.Serif) },
        text = {
            Column {
                Text("Text size · ${fontSize.toInt()} sp", color = Paper)
                Slider(value = fontSize, onValueChange = {
                    fontSize = it
                    readerPrefs.edit().putInt("fontSize", it.toInt()).apply()
                }, valueRange = 14f..28f, colors = SliderDefaults.colors(thumbColor = Rose, activeTrackColor = Rose))
                Text("Page", color = Paper)
                listOf("Sepia", "Light", "Dark").forEach { option ->
                    TextButton(onClick = {
                        readerTheme = option
                        readerPrefs.edit().putString("theme", option).apply()
                    }) { Text(if (readerTheme == option) "✓ $option" else option, color = Rose) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showAppearance = false }) { Text("Done", color = Rose) } }
    )
    if (showSettings) AlertDialog(onDismissRequest = { showSettings = false }, containerColor = Plum, title = { Text("Reader settings", color = Paper, fontFamily = FontFamily.Serif) }, text = { Column { Text("Line spacing · ${lineHeight.toInt()} dp", color = Paper); Slider(value = lineHeight, onValueChange = { lineHeight = it; readerPrefs.edit().putFloat("spacing", it / fontSize.coerceAtLeast(14f)).apply() }, valueRange = 23f..40f, colors = SliderDefaults.colors(thumbColor = Rose, activeTrackColor = Rose)); Text("Your reading position and bookmarks are saved to this book.", color = Muted, fontSize = 12.sp) } }, confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Done", color = Rose) } })
    if (showBookmarks) AlertDialog(onDismissRequest = { showBookmarks = false }, containerColor = Plum, title = { Text("Bookmarks", color = Paper, fontFamily = FontFamily.Serif) }, text = { if (bookmarks.isEmpty()) Text("No bookmarks saved yet.", color = Muted) else Column { bookmarks.forEach { bookmark -> Text(bookmark.label, color = Paper, modifier = Modifier.fillMaxWidth().clickable { val line = bookmark.locator.substringBefore(':').toIntOrNull() ?: 0; val offset = bookmark.locator.substringAfter(':').toIntOrNull() ?: 0; scope.launch { listState.animateScrollToItem(line, offset) }; showBookmarks = false }.padding(vertical = 9.dp)) } } }, confirmButton = { TextButton(onClick = { showBookmarks = false }) { Text("Close", color = Rose) } })
    val pageColor = when (readerTheme) { "Dark" -> Ink; "Light" -> Color(0xFFFAF8F3); else -> Color(0xFFF4EBDD) }
    val pageText = if (readerTheme == "Dark") Paper else Color(0xFF342C29)
    val titleText = if (readerTheme == "Dark") Paper else Color(0xFF2D2020)
    Column(Modifier.fillMaxSize().background(pageColor).padding(horizontal = 22.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("‹  LIBRARY", color = Wine, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = leaveReader))
        Spacer(Modifier.height(22.dp))
        Text(title, color = titleText, fontFamily = FontFamily.Serif, fontSize = 27.sp)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { onAddBookmark(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) },
                colors = ButtonDefaults.buttonColors(containerColor = Wine, contentColor = Paper)
            ) { Text("Save bookmark") }
            Spacer(Modifier.width(12.dp))
            Text("${bookmarks.size} saved", color = Wine, fontSize = 12.sp)
        }
        if (bookmarks.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(bookmarks, key = { it.id }) { bookmark ->
                    AssistChip(
                        onClick = {
                            val line = bookmark.locator.substringBefore(':').toIntOrNull() ?: 0
                            val offset = bookmark.locator.substringAfter(':').toIntOrNull() ?: 0
                            scope.launch { listState.animateScrollToItem(line, offset) }
                        },
                        label = { Text(bookmark.label, maxLines = 1) }
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = if (lines.size <= 1) 1f else listState.firstVisibleItemIndex.toFloat() / (lines.size - 1).toFloat(),
            modifier = Modifier.fillMaxWidth(),
            color = Rose,
            trackColor = Color(0xFFE1D3C8)
        )
        Spacer(Modifier.height(18.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(Modifier.fillMaxSize()) {
                val edge = 8.dp.toPx(); val border = Color(0xFFB86A7C).copy(alpha = .38f)
                drawLine(border, Offset(edge, 0f), Offset(edge, size.height), 1.dp.toPx())
                drawLine(border, Offset(size.width - edge, 0f), Offset(size.width - edge, size.height), 1.dp.toPx())
                listOf(Offset(edge + 7.dp.toPx(), 10.dp.toPx()), Offset(size.width - edge - 7.dp.toPx(), 10.dp.toPx()), Offset(edge + 7.dp.toPx(), size.height - 10.dp.toPx()), Offset(size.width - edge - 7.dp.toPx(), size.height - 10.dp.toPx())).forEach { point -> drawCircle(Color(0xFFB86A7C).copy(alpha = .48f), 3.dp.toPx(), point); drawCircle(Color(0xFFD79AA5).copy(alpha = .65f), 1.2.dp.toPx(), Offset(point.x + 4.dp.toPx(), point.y + 3.dp.toPx())) }
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                itemsIndexed(lines) { _, line -> Text(text = line.ifEmpty { " " }, color = pageText, fontFamily = FontFamily.Serif, fontSize = fontSize.sp, lineHeight = lineHeight.sp, modifier = Modifier.fillMaxWidth().padding(bottom = 5.dp)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            listOf("Chapters", "Navigate", "Appearance", "Settings", "Bookmarks", "Journal").forEach { label -> Text(label.uppercase(), color = Wine, fontSize = 8.sp, letterSpacing = .4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { when (label) { "Chapters" -> showChapters = true; "Navigate" -> { navigateLine = listState.firstVisibleItemIndex.toFloat(); showNavigate = true }; "Appearance" -> showAppearance = true; "Settings" -> showSettings = true; "Bookmarks" -> showBookmarks = true; "Journal" -> context.startActivity(android.content.Intent(context, ReadingJournalActivity::class.java).apply { putExtra(ReadingJournalActivity.EXTRA_EDITION_ID, editionId); putExtra(ReadingJournalActivity.EXTRA_TITLE, title); putExtra(ReadingJournalActivity.EXTRA_LOCATOR, "${listState.firstVisibleItemIndex}:${listState.firstVisibleItemScrollOffset}"); putExtra(ReadingJournalActivity.EXTRA_LOCATION_LABEL, "Line ${listState.firstVisibleItemIndex + 1}") }) } }.padding(vertical = 8.dp)) }
        }
    }
}

private fun readTextWithBom(file: File): String {
    val bytes = file.readBytes()
    return when {
        bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
            bytes.copyOfRange(3, bytes.size).toString(Charsets.UTF_8)
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
            bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
            bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16BE)
        else -> bytes.toString(Charsets.UTF_8)
    }
}


private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().toHex()
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
