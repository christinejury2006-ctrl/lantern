package com.crimsonlibrary.app

import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
class AudioClient(private val context: Context) {
    var controller by mutableStateOf<MediaController?>(null); private set
    var title by mutableStateOf<String?>(null); private set
    var artworkPath by mutableStateOf<String?>(null); private set
    var playing by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var speed by mutableFloatStateOf(1f); private set
    var error by mutableStateOf<String?>(null); private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val future: ListenableFuture<MediaController> = MediaController.Builder(context, SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))).buildAsync()
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { update(player) }
        override fun onPlayerError(e: androidx.media3.common.PlaybackException) { error = "Unable to play this audiobook: ${e.message ?: "unsupported audio"}" }
    }
    init {
        future.addListener({
            try { val c = future.get(); controller = c; c.addListener(listener); update(c) }
            catch (e: Exception) { error = "Could not connect to the audiobook player." }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
        scope.launch { while (isActive) { delay(500); controller?.let { update(it) } } }
    }
    private fun update(p: Player) {
        title = p.currentMediaItem?.mediaMetadata?.title?.toString()
        artworkPath = p.currentMediaItem?.mediaMetadata?.artworkUri?.path
        playing = p.isPlaying; position = p.currentPosition.coerceAtLeast(0)
        duration = p.duration.takeIf { it > 0 } ?: 0; speed = p.playbackParameters.speed
    }
    fun open(book: ShelfItem) {
        scope.launch {
            val p = controller ?: run { error = "Player is still connecting. Please try again."; return@launch }
            val dao = LibraryDatabase.get(context).library()
            val file = withContext(Dispatchers.IO) { dao.audioForBook(book.id) }
            val local = file?.let { File(context.filesDir, "originals/${it.relativePath}") }
            if (file == null || local?.isFile != true) { error = "The local audiobook file is unavailable."; return@launch }
            error = null
            if (p.currentMediaItem?.mediaId != file.id) {
                p.pause()
                val saved = withContext(Dispatchers.IO) { dao.listeningPosition(file.id) }
                if (saved != null) PositionClock.next(saved.revision)
                p.setMediaItem(MediaItem.Builder().setMediaId(file.id).setUri(android.net.Uri.fromFile(local))
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(book.title).setArtist(book.author)
                        .setArtworkUri(book.coverPath?.let { android.net.Uri.fromFile(File(context.filesDir, it)) }).build()).build())
                p.prepare(); p.seekTo(saved?.positionMs ?: 0); p.setPlaybackSpeed(saved?.speed ?: 1f)
            }
            p.play()
        }
    }
    fun toggle() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun seek(ms: Long) { controller?.seekTo(ms.coerceIn(0, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)) }
    fun cycleSpeed() { controller?.let { val rates = listOf(0.75f, 1f, 1.25f, 1.5f, 2f); val next = rates.firstOrNull { rate -> rate > it.playbackParameters.speed + .01f } ?: rates.first(); it.setPlaybackSpeed(next) } }
    fun close() { scope.cancel(); controller?.removeListener(listener); MediaController.releaseFuture(future) }
}

private fun clock(ms: Long): String { val seconds = ms / 1000; return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60) }

@Composable
fun AudioNowPlaying(client: AudioClient, expanded: Boolean, onExpand: () -> Unit, onClose: () -> Unit) {
    if (client.title == null && client.error == null) return
    if (expanded) {
        Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = Color(0xFF1A1221)) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        TextButton(onClick = onClose) { Text("← Library", color = Color(0xFFE1A0AA)) }
                    }
                    Spacer(Modifier.weight(0.4f))
                    val cover by produceState<android.graphics.Bitmap?>(null, client.artworkPath) {
                        value = withContext(Dispatchers.IO) { client.artworkPath?.let { path -> android.graphics.BitmapFactory.decodeFile(path) } }
                    }
                    Box(Modifier.size(width = 220.dp, height = 250.dp).background(Color(0xFF512C42), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        val image = cover
                        if (image != null) Image(image.asImageBitmap(), contentDescription = "Audiobook cover", modifier = Modifier.fillMaxSize())
                        else Text("✿", color = Color(0xFFE1A0AA), style = MaterialTheme.typography.displayMedium)
                    }
                    Spacer(Modifier.height(20.dp))
                    Text("✿  NOW LISTENING", color = Color(0xFFE1A0AA), style = MaterialTheme.typography.labelSmall)
                    Text(client.title ?: "Audiobook", fontFamily = FontFamily.Serif, style = MaterialTheme.typography.headlineSmall, maxLines = 2)
                    client.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
                    TextButton(onClick = client::cycleSpeed) { Text("Speed ${client.speed}×") }
                    Spacer(Modifier.weight(0.6f))
                }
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
