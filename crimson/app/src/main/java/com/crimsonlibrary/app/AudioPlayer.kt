package com.crimsonlibrary.app

import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import java.io.File

/** The controller is independent of the visible player; playback stays in the service. */
@androidx.media3.common.util.UnstableApi
class AudioClient(private val context: Context) {
    var controller by mutableStateOf<MediaController?>(null); private set
    var title by mutableStateOf<String?>(null); private set
    var artworkPath by mutableStateOf<String?>(null); private set
    var playing by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var speed by mutableFloatStateOf(1f); private set
    var error by mutableStateOf<String?>(null); private set
    var trackIndex by mutableIntStateOf(0); private set
    var trackTitles by mutableStateOf<List<String>>(emptyList()); private set
    var chapterTitles by mutableStateOf<List<String>>(emptyList()); private set
    var chapterStarts by mutableStateOf<List<Long>>(emptyList()); private set
    var chapterIndex by mutableIntStateOf(0); private set
    var sleepMode by mutableStateOf<String?>(null); private set
    var loading by mutableStateOf(false); private set
    var queueRestoring by mutableStateOf(false); private set
    private var openGeneration = 0
    private var trackSelectionGeneration = 0
    private val sleepPrefs = context.getSharedPreferences("audio-sleep", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val future: ListenableFuture<MediaController> = MediaController.Builder(context, SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))).buildAsync()
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { update(player) }
        override fun onPlayerError(e: androidx.media3.common.PlaybackException) { error = "Unable to play this audiobook: ${e.message ?: "unsupported audio"}" }
    }
    init {
        future.addListener({
            try { val c = future.get(); controller = c; c.addListener(listener); update(c)
                val prefs = context.getSharedPreferences("audio-session", Context.MODE_PRIVATE)
                prefs.getString("queueWarning", null)?.let { error = it; prefs.edit().remove("queueWarning").apply() }
            }
            catch (e: Exception) { error = "Could not connect to the audiobook player." }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
        scope.launch { while (isActive) { delay(500); controller?.let { update(it) } } }
    }
    private fun update(p: Player) {
        title = p.currentMediaItem?.mediaMetadata?.title?.toString()
        artworkPath = p.currentMediaItem?.mediaMetadata?.artworkUri?.path
        playing = p.isPlaying; position = p.currentPosition.coerceAtLeast(0)
        duration = p.duration.takeIf { it > 0 } ?: 0; speed = p.playbackParameters.speed
        trackIndex = p.currentMediaItemIndex.coerceAtLeast(0)
        trackTitles = (0 until p.mediaItemCount).map { i ->
            val metadata = p.getMediaItemAt(i).mediaMetadata
            val name = metadata.extras?.getString("crimsonTrackTitle") ?: "Track ${i + 1}"
            val album = metadata.title?.toString().orEmpty()
            if (album.isNotBlank() && album != name) "$album · $name" else name
        }
        val extras = p.currentMediaItem?.mediaMetadata?.extras
        chapterStarts = extras?.getLongArray("crimsonChapterStarts")?.toList().orEmpty()
        chapterTitles = extras?.getStringArray("crimsonChapterTitles")?.toList().orEmpty()
        chapterIndex = chapterStarts.indexOfLast { it <= position }.coerceAtLeast(0)
        sleepMode = sleepPrefs.getString("mode", null)
        val sessionPrefs = context.getSharedPreferences("audio-session", Context.MODE_PRIVATE)
        queueRestoring = sessionPrefs.getBoolean("queueRestoring", false)
        sessionPrefs.getString("queueWarning", null)?.let { error = it; sessionPrefs.edit().remove("queueWarning").apply() }
    }
    fun open(book: ShelfItem, cloudFileAvailable: Boolean = false, confirmedOverPreferred: Boolean = false) {
        val request = ++openGeneration
        trackSelectionGeneration++
        scope.launch {
            // The controller is connected asynchronously when MainActivity creates this client.
            // A user can reach the audiobook detail action before MediaSessionService finishes
            // binding (more often on slower API 33 emulator boots). Wait for that connection
            // rather than turning a normal startup race into a permanent "Player error" state.
            val p = controller ?: withTimeoutOrNull(10_000) {
                while (controller == null && error == null) delay(25)
                controller
            }
            if (p == null) {
                error = error ?: "Could not connect to the audiobook player. Please try again."
                return@launch
            }
            val dao = LibraryDatabase.get(context).library()
            val file = withContext(Dispatchers.IO) { dao.audioForBook(book.id) }
            val local = file?.let { File(context.filesDir, "originals/${it.relativePath}") }
            if (file == null || (local?.isFile != true && !(cloudFileAvailable && file.format in listOf("AUDIO", "AUDIO_BUNDLE")))) { error = "The audiobook file is unavailable."; return@launch }
            error = null
            val currentItem = p.currentMediaItem
            val currentSource = currentItem?.localConfiguration?.uri?.path?.let(::File)
            val currentSourceAvailable = currentSource?.isFile == true
            val currentBookId = currentItem?.mediaMetadata?.extras?.getString("crimsonBookId")
            // A queued item can outlive a local-to-cloud offload if the service was
            // reconnecting during that operation. Matching IDs alone must not reuse a
            // stale file URI after the original has been removed.
            val currentSourceHash = currentItem?.mediaMetadata?.extras?.getString("crimsonSourceSha256")
            val currentSourceBytes = currentItem?.mediaMetadata?.extras?.getLong("crimsonSourceBytes", -1L) ?: -1L
            if (currentItem?.mediaId?.let(AudioItems::sourceId) != file.id ||
                currentBookId != book.id || !currentSourceAvailable ||
                !currentSourceHash.equals(file.sha256, true) || currentSourceBytes != file.bytes) {
                loading = true
                try {
                    val saved = withContext(Dispatchers.IO) { dao.listeningPosition(file.id) }
                    if (saved != null) PositionClock.next(saved.revision)
                    val itemBook = withContext(Dispatchers.IO) { dao.getBook(book.id) } ?: error("Book no longer exists")
                    val items = withContext(Dispatchers.IO) { AudioItems.create(context, itemBook, file, confirmedOverPreferred) }
                    if (request != openGeneration) return@launch
                    p.pause(); p.setMediaItems(items); p.prepare()
                    p.seekTo((saved?.trackIndex ?: 0).coerceIn(0, items.lastIndex), saved?.positionMs ?: 0)
                    p.setPlaybackSpeed(saved?.speed ?: 1f)
                } catch (e: CancellationException) { throw e }
                  catch (e: Exception) { error = "Unable to open audiobook: ${e.message ?: "invalid audio"}"; return@launch }
                finally { if (request == openGeneration) loading = false }
            }
            if (request == openGeneration) p.play()
        }
    }
    fun enqueue(book: ShelfItem) {
        scope.launch {
            val p = controller ?: run { error = "Player is still connecting. Please try again."; return@launch }
            val dao = LibraryDatabase.get(context).library()
            val record = withContext(Dispatchers.IO) { dao.audioForBook(book.id) } ?: run { error = "The audiobook file is unavailable."; return@launch }
            if ((0 until p.mediaItemCount).any { AudioItems.sourceId(p.getMediaItemAt(it).mediaId) == record.id }) { error = "This audiobook is already in the queue."; return@launch }
            loading = true
            try {
                val itemBook = withContext(Dispatchers.IO) { dao.getBook(book.id) } ?: error("Book no longer exists")
                val items = withContext(Dispatchers.IO) { AudioItems.create(context, itemBook, record) }
                if ((0 until p.mediaItemCount).any { AudioItems.sourceId(p.getMediaItemAt(it).mediaId) == record.id }) { error = "This audiobook is already in the queue."; return@launch }
                val empty = p.mediaItemCount == 0
                p.addMediaItems(items); if (empty) { p.prepare(); p.seekTo(0, 0) }
                error = null
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) { error = "Could not add audiobook to queue: ${e.message ?: "invalid audio"}" }
            finally { loading = false }
        }
    }
    internal suspend fun portableQueue(): com.crimsonlibrary.app.audiocloud.PortableAudioQueue {
        val p = controller ?: error("The audiobook player is still connecting.")
        require(p.mediaItemCount in 1..2000) { "The listening queue is empty." }
        val mediaItems = (0 until p.mediaItemCount).map { p.getMediaItemAt(it) }
        val ids = mediaItems.map { it.mediaId }
        val tracks = mediaItems.map { item ->
            requireNotNull(item.mediaMetadata.extras) { "A queued audiobook track has no identity metadata." }
                .getInt("crimsonTrackIndex", -1)
        }
        val sourceHashes = mediaItems.map { item ->
            item.mediaMetadata.extras?.getString("crimsonSourceSha256")
                ?: error("A queued audiobook track has no original checksum identity.")
        }
        val sourceBytes = mediaItems.map { item ->
            item.mediaMetadata.extras?.getLong("crimsonSourceBytes", -1L) ?: -1L
        }
        val itemBooks = mediaItems.map { item ->
            item.mediaMetadata.extras?.getString("crimsonBookId")
                ?: error("A queued audiobook track has no book identity.")
        }
        val index = p.currentMediaItemIndex
        require(index in ids.indices)
        val position = p.currentPosition.coerceAtLeast(0); val speed = p.playbackParameters.speed
        val repeat = p.repeatMode; val shuffle = p.shuffleModeEnabled
        val dao = LibraryDatabase.get(context).library()
        val entries = withContext(Dispatchers.IO) {
            ids.mapIndexed { i, id ->
                val sourceId = AudioItems.sourceId(id)
                val file = dao.fileById(sourceId) ?: error("A queued audiobook is no longer in the library.")
                val track = tracks[i]
                com.crimsonlibrary.app.audiocloud.validateQueueTrackIdentity(
                    id, itemBooks[i], file.bookId, file.format, track,
                    sourceHashes[i], file.sha256, sourceBytes[i], file.bytes
                )
                com.crimsonlibrary.app.audiocloud.PortableQueueTrack(file.bookId, file.sha256, file.bytes, file.format, track)
            }
        }
        val currentItems = (0 until p.mediaItemCount).map { p.getMediaItemAt(it) }
        require(controller === p && p.currentMediaItemIndex == index &&
            ids == currentItems.map { it.mediaId } &&
            itemBooks == currentItems.map { it.mediaMetadata.extras?.getString("crimsonBookId").orEmpty() } &&
            tracks == currentItems.map { it.mediaMetadata.extras?.getInt("crimsonTrackIndex", -1) ?: -1 } &&
            sourceHashes == currentItems.map { it.mediaMetadata.extras?.getString("crimsonSourceSha256").orEmpty() } &&
            sourceBytes == currentItems.map { it.mediaMetadata.extras?.getLong("crimsonSourceBytes", -1L) ?: -1L }) {
            "The queue changed during backup; try again."
        }
        return com.crimsonlibrary.app.audiocloud.PortableAudioQueue(entries, index, position, speed, repeat, shuffle, System.currentTimeMillis())
    }

    internal data class QueueIdentity(val player: MediaController, val ids: List<String>, val books: List<String>,
        val tracks: List<Int>, val sourceHashes: List<String>, val sourceBytes: List<Long>,
        val index: Int, val speed: Float, val repeat: Int, val shuffle: Boolean,
        val playWhenReady: Boolean, val selection: Int, val opening: Int)

    internal fun queueIdentity(): QueueIdentity {
        val p = controller ?: error("The audiobook player is still connecting.")
        val items = (0 until p.mediaItemCount).map { p.getMediaItemAt(it) }
        return QueueIdentity(p, items.map { it.mediaId },
            items.map { it.mediaMetadata.extras?.getString("crimsonBookId").orEmpty() },
            items.map { it.mediaMetadata.extras?.getInt("crimsonTrackIndex", -1) ?: -1 },
            items.map { it.mediaMetadata.extras?.getString("crimsonSourceSha256").orEmpty() },
            items.map { it.mediaMetadata.extras?.getLong("crimsonSourceBytes", -1L) ?: -1L },
            p.currentMediaItemIndex, p.playbackParameters.speed, p.repeatMode, p.shuffleModeEnabled,
            p.playWhenReady, trackSelectionGeneration, openGeneration)
    }

    /** A failed/missing restore never replaces the live queue; restored playback stays paused. */
    internal suspend fun restorePortableQueue(snapshot: com.crimsonlibrary.app.audiocloud.PortableAudioQueue, expected: QueueIdentity) {
        require(queueIdentity() == expected) { "The listening queue changed during download; it was retained." }
        com.crimsonlibrary.app.audiocloud.PortableAudioQueueCodec.encode(snapshot)
        val p = controller ?: error("The audiobook player is still connecting.")
        val previousItems = (0 until p.mediaItemCount).map { p.getMediaItemAt(it) }
        val previousIds = previousItems.map { it.mediaId }
        val previousIndex = p.currentMediaItemIndex
        val previousSpeed = p.playbackParameters.speed
        val previousRepeat = p.repeatMode
        val previousShuffle = p.shuffleModeEnabled
        val request = ++trackSelectionGeneration
        val opening = openGeneration
        val dao = LibraryDatabase.get(context).library()
        val createdDirectories = mutableListOf<File>()
        var published = false
        try {
            val items = withContext(Dispatchers.IO) {
                val byBook = mutableMapOf<String, List<MediaItem>>()
                snapshot.tracks.map { row ->
                    val file = dao.audioForBook(row.bookId) ?: error("A queued audiobook is missing. Restore its original first.")
                    val book = dao.getBook(row.bookId) ?: error("A queued audiobook is missing from the library.")
                    require(file.format == row.format && file.bytes == row.bytes && file.sha256.equals(row.sha256, true)) {
                        "A queued audiobook does not match the backup."
                    }
                    val prepared = byBook.getOrPut(row.bookId) {
                        val root = File(context.filesDir, "originals").canonicalFile
                        val source = File(root, file.relativePath).canonicalFile
                        require(source.parentFile == root) { "Invalid audiobook path." }
                        val local = source.isFile
                        if (local) require(ImportJournal.matches(source, PendingImport(file.id, "", file.format, file.bytes, file.sha256.lowercase()))) {
                            "A queued local audiobook failed verification."
                        }
                        // A previously opened cloud audiobook may be reused offline. AudioItems
                        // rehashes its cache and, for bundles, verifies mapping and reserves extraction.
                        if (!local) {
                            AudioItems.create(context, book, file, confirmedOverPreferred = true).also { result ->
                                if (file.format == "AUDIO_BUNDLE") result.firstOrNull()?.localConfiguration?.uri?.path?.let { createdDirectories.add(File(it).parentFile!!) }
                            }
                        } else if (file.format == "AUDIO_BUNDLE") {
                            val index = com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex.build(source, file.sha256)
                            val bytes = index.tracks.sumOf { it.sizeBytes }.coerceAtLeast(1L)
                            val admission = com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(context.filesDir, context.cacheDir).reserve(bytes, true)
                            require(admission is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted) {
                                "Restoring the queue would reach the 1 GiB storage protection limit."
                            }
                            try { AudioItems.create(context, book, file).also { result ->
                                result.firstOrNull()?.localConfiguration?.uri?.path?.let { createdDirectories.add(File(it).parentFile!!) }
                            } } finally { admission.reservation.close() }
                        } else AudioItems.create(context, book, file)
                    }
                    prepared.firstOrNull { (it.mediaMetadata.extras?.getInt("crimsonTrackIndex") ?: 0) == row.track }
                        ?: error("A saved audiobook track is unavailable.")
                }
            }
            require(controller === p && request == trackSelectionGeneration && opening == openGeneration &&
                previousIndex == p.currentMediaItemIndex &&
                previousIds == (0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaId } &&
                expected.books == (0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaMetadata.extras?.getString("crimsonBookId").orEmpty() } &&
                expected.tracks == (0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaMetadata.extras?.getInt("crimsonTrackIndex", -1) ?: -1 } &&
                p.playbackParameters.speed == expected.speed && p.repeatMode == expected.repeat &&
                p.shuffleModeEnabled == expected.shuffle && p.playWhenReady == expected.playWhenReady) {
                "The queue changed during restore; it was retained."
            }
            val previousPosition = p.currentPosition.coerceAtLeast(0)
            val previousPlayWhenReady = p.playWhenReady
            p.pause()
            // Media3 playlist mutation is not treated as an all-or-nothing transaction.
            // Keep the old in-memory playlist and restore it if any publication step fails.
            published = true
            try {
                p.setMediaItems(items, snapshot.current, snapshot.positionMs)
                p.repeatMode = snapshot.repeat; p.shuffleModeEnabled = snapshot.shuffle; p.setPlaybackSpeed(snapshot.speed)
                p.prepare(); p.pause()
            } catch (failure: Throwable) {
                try {
                    if (previousItems.isEmpty()) p.clearMediaItems()
                    else p.setMediaItems(previousItems, previousIndex.coerceIn(previousItems.indices), previousPosition)
                    p.repeatMode = previousRepeat
                    p.shuffleModeEnabled = previousShuffle
                    p.setPlaybackSpeed(previousSpeed)
                    if (previousItems.isNotEmpty()) p.prepare()
                    if (previousPlayWhenReady && previousItems.isNotEmpty()) p.play() else p.pause()
                    published = false
                } catch (rollbackFailure: Throwable) {
                    failure.addSuppressed(rollbackFailure)
                    // Keep prepared files: a partially published player may still reference them.
                }
                throw failure
            }
            error = null
        } finally {
            if (!published) withContext(NonCancellable + Dispatchers.IO) { createdDirectories.forEach { it.deleteRecursively() } }
        }
    }

    fun previousChapter() { trackSelectionGeneration++; controller?.let { p ->
        val starts = (p.currentMediaItem?.mediaMetadata?.extras?.getLongArray("crimsonChapterStarts") ?: longArrayOf())
        val current = starts.indexOfLast { it <= p.currentPosition }
        if (current > 0) p.seekTo(starts[current - 1]) else if (p.currentMediaItemIndex > 0) p.seekTo(p.currentMediaItemIndex - 1, 0) else p.seekTo(0)
    } }
    fun nextChapter() { trackSelectionGeneration++; controller?.let { p ->
        val starts = (p.currentMediaItem?.mediaMetadata?.extras?.getLongArray("crimsonChapterStarts") ?: longArrayOf())
        val next = starts.firstOrNull { it > p.currentPosition + 200 }
        if (next != null) p.seekTo(next) else if (p.currentMediaItemIndex < p.mediaItemCount - 1) p.seekTo(p.currentMediaItemIndex + 1, 0)
    } }
    fun selectChapter(index: Int) { trackSelectionGeneration++; controller?.let { p -> p.currentMediaItem?.mediaMetadata?.extras?.getLongArray("crimsonChapterStarts")?.getOrNull(index)?.let { p.seekTo(it) } } }
    fun selectTrack(index: Int) {
        val p = controller ?: return
        val request = ++trackSelectionGeneration
        if (index !in 0 until p.mediaItemCount || index == p.currentMediaItemIndex) return
        val target = p.getMediaItemAt(index)
        val sourceId = AudioItems.sourceId(target.mediaId)
        val track = target.mediaMetadata.extras?.getInt("crimsonTrackIndex") ?: 0
        val previousId = p.currentMediaItem?.mediaId
        scope.launch {
            try {
                val position = withContext(Dispatchers.IO) {
                    LibraryDatabase.get(context).library().audioTrackPositions(sourceId)
                        .firstOrNull { it.trackIndex == track }
                }
                if (request != trackSelectionGeneration || controller !== p ||
                    p.currentMediaItem?.mediaId != previousId || index !in 0 until p.mediaItemCount ||
                    p.getMediaItemAt(index).mediaId != target.mediaId) return@launch
                p.seekTo(index, audioTrackResumePosition(position))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error = "Could not resume this track. Please try again." }
        }
    }
    fun sleepAfter(minutes: Int) { sleepPrefs.edit().putString("mode", "time").putLong("deadline", android.os.SystemClock.elapsedRealtime() + minutes * 60_000L).apply(); sleepMode = "time" }
    fun sleepAtChapterEnd() {
        val player = controller ?: return
        val next = player.currentMediaItem?.mediaMetadata?.extras?.getLongArray("crimsonChapterStarts")?.firstOrNull { it > player.currentPosition + 200 }
        if (next != null) {
            sleepPrefs.edit().putString("mode", "chapter").putString("mediaId", player.currentMediaItem?.mediaId).putLong("chapterEnd", next).apply(); sleepMode = "chapter"
        } else { sleepPrefs.edit().putString("mode", "track").remove("deadline").apply(); sleepMode = "track" }
    }
    fun cancelSleep() { sleepPrefs.edit().clear().apply(); sleepMode = null }
    fun toggle() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun seek(ms: Long) { trackSelectionGeneration++; controller?.seekTo(ms.coerceIn(0, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)) }
    fun cycleSpeed() { controller?.let { val rates = listOf(0.75f, 1f, 1.25f, 1.5f, 2f); val next = rates.firstOrNull { rate -> rate > it.playbackParameters.speed + .01f } ?: rates.first(); it.setPlaybackSpeed(next) } }
    fun close() { scope.cancel(); controller?.removeListener(listener); MediaController.releaseFuture(future) }
}

private fun clock(ms: Long): String { val seconds = ms / 1000; return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60) }

@Composable
@androidx.media3.common.util.UnstableApi
fun AudioNowPlaying(client: AudioClient, expanded: Boolean, onExpand: () -> Unit, onClose: () -> Unit) {
    if (client.title == null && client.error == null && !client.loading) return
    if (expanded) {
        Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = Color(0xFF1A1221)) {
                var showTracks by remember { mutableStateOf(false) }
                var showSleep by remember { mutableStateOf(false) }
                var showChapters by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        TextButton(onClick = onClose) { Text("← Library", color = Color(0xFFE1A0AA)) }
                    }
                    Spacer(Modifier.height(4.dp))
                    val cover by produceState<android.graphics.Bitmap?>(null, client.artworkPath) {
                        value = withContext(Dispatchers.IO) { client.artworkPath?.let { path -> android.graphics.BitmapFactory.decodeFile(path) } }
                    }
                    Box(Modifier.size(width = 170.dp, height = 190.dp).background(Color(0xFF512C42), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        val image = cover
                        if (image != null) Image(image.asImageBitmap(), contentDescription = "Audiobook cover", modifier = Modifier.fillMaxSize())
                        else Text("✿", color = Color(0xFFE1A0AA), style = MaterialTheme.typography.displayMedium)
                    }
                    Spacer(Modifier.height(20.dp))
                    Text("✿  NOW LISTENING", color = Color(0xFFE1A0AA), style = MaterialTheme.typography.labelSmall)
                    Text(client.title ?: "Audiobook", fontFamily = FontFamily.Serif, style = MaterialTheme.typography.headlineSmall, maxLines = 2)
                    client.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (client.loading) Text("Preparing offline tracks…")
                    if (client.chapterTitles.isNotEmpty()) Text("Chapter ${client.chapterIndex + 1} · ${client.chapterTitles.getOrNull(client.chapterIndex).orEmpty()}", style = MaterialTheme.typography.bodySmall)
                    if (client.trackTitles.isNotEmpty()) Text("${client.trackIndex + 1} / ${client.trackTitles.size} · ${client.trackTitles.getOrNull(client.trackIndex).orEmpty()}", style = MaterialTheme.typography.bodySmall, maxLines = 2, modifier = Modifier.testTag("audio-track"))
                    Spacer(Modifier.height(20.dp))
                    var dragging by remember { mutableStateOf(false) }
                    var seekValue by remember { mutableFloatStateOf(0f) }
                    Slider(value = if (dragging) seekValue else client.position.toFloat().coerceAtMost(client.duration.toFloat().coerceAtLeast(1f)),
                        onValueChange = { dragging = true; seekValue = it }, onValueChangeFinished = { client.seek(seekValue.toLong()); dragging = false },
                        valueRange = 0f..client.duration.toFloat().coerceAtLeast(1f), enabled = client.duration > 0)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(clock(client.position), Modifier.testTag("audio-position")); Text(clock(client.duration)) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(onClick = { client.seek(client.position - 15_000) }) { Text("−15s") }
                        Button(onClick = client::toggle) { Text(if (client.playing) "Pause" else "Play") }
                        TextButton(onClick = { client.seek(client.position + 15_000) }) { Text("+15s") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(onClick = client::previousChapter) { Text("Previous chapter") }
                        TextButton(onClick = client::nextChapter, enabled = client.trackIndex < client.trackTitles.lastIndex || client.chapterIndex < client.chapterStarts.lastIndex) { Text("Next chapter") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(onClick = client::cycleSpeed) { Text("Speed ${client.speed}×") }
                        TextButton(onClick = { showTracks = true }) { Text("Queue") }
                        if (client.chapterTitles.isNotEmpty()) TextButton(onClick = { showChapters = true }) { Text("Chapters") }
                        TextButton(onClick = { showSleep = true }) { Text(if (client.sleepMode == null) "Sleep" else "Sleep on") }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                if (showTracks) AlertDialog(onDismissRequest = { showTracks = false }, title = { Text("Listening queue") }, text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        client.trackTitles.forEachIndexed { index, name -> TextButton(onClick = { client.selectTrack(index); showTracks = false }) { Text("${index + 1}. $name") } }
                    }
                }, confirmButton = { TextButton(onClick = { showTracks = false }) { Text("Close") } })
                if (showChapters) AlertDialog(onDismissRequest = { showChapters = false }, title = { Text("Chapters") }, text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        client.chapterTitles.forEachIndexed { index, name -> TextButton(onClick = { client.selectChapter(index); showChapters = false }) { Text("${index + 1}. $name") } }
                    }
                }, confirmButton = { TextButton(onClick = { showChapters = false }) { Text("Close") } })
                if (showSleep) AlertDialog(onDismissRequest = { showSleep = false }, title = { Text("Sleep timer") }, text = {
                    Column {
                        TextButton(onClick = { client.sleepAfter(15); showSleep = false }) { Text("15 minutes") }
                        TextButton(onClick = { client.sleepAfter(30); showSleep = false }) { Text("30 minutes") }
                        TextButton(onClick = { client.sleepAtChapterEnd(); showSleep = false }) { Text("End of chapter") }
                        Text("When chapters aren't embedded, each track is treated as a chapter.", style = MaterialTheme.typography.bodySmall)
                    }
                }, confirmButton = { TextButton(onClick = { client.cancelSleep(); showSleep = false }) { Text("Cancel timer") } }, dismissButton = { TextButton(onClick = { showSleep = false }) { Text("Close") } })
            }
        }
    } else {
        Surface(color = Color(0xFF512C42), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onExpand, modifier = Modifier.weight(1f)) { Text("✿  ${client.title ?: "Player error"}", maxLines = 1) }
                TextButton(onClick = client::toggle) { Text(if (client.playing) "Pause" else "Play") }
            }
        }
    }
}

@androidx.media3.common.util.UnstableApi
@Composable
fun AudiobookDetails(book: ShelfItem, dao: LibraryDao, filesDir: File) {
    data class Details(val tracks: List<String>, val progress: ListeningPosition?, val offline: Boolean, val chapters: Boolean = false)
    val details by produceState<Details?>(null, book.id) {
        value = withContext(Dispatchers.IO) {
            val file = dao.audioForBook(book.id)
            if (file == null) Details(emptyList(), null, false) else {
                val original = File(filesDir, "originals/${file.relativePath}")
                val embedded = if (file.format == "AUDIO" && original.isFile) AudioChapters.read(original) else emptyList()
                val tracks = if (embedded.isNotEmpty()) embedded.map { it.title } else if (file.format == "AUDIO_BUNDLE" && original.isFile) runCatching { AudioBundle.listNames(original) }.getOrDefault(emptyList()) else listOf("Full audiobook")
                Details(tracks, dao.listeningPosition(file.id), original.isFile, embedded.isNotEmpty())
            }
        }
    }
    details?.let { data ->
        Text(if (data.offline) "Available offline" else "Local file unavailable", color = Color(0xFFE1A0AA), style = MaterialTheme.typography.labelSmall)
        data.progress?.let { saved -> Text("Track ${saved.trackIndex + 1} · ${clock(saved.positionMs)} / ${clock(saved.durationMs)} · ${saved.speed}×" + if (saved.completed) " · Finished" else "", style = MaterialTheme.typography.bodySmall) }
        Text("${if (data.chapters) "Chapters" else "Tracks"} (${data.tracks.size})", style = MaterialTheme.typography.labelSmall)
        Column(Modifier.heightIn(max = 80.dp).verticalScroll(rememberScrollState())) {
            data.tracks.forEachIndexed { i, name -> Text("${i + 1}. $name", style = MaterialTheme.typography.bodySmall, maxLines = 1) }
        }
    }
}
