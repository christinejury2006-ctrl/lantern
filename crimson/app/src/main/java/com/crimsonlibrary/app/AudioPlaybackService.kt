package com.crimsonlibrary.app

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.*
import java.io.File

/** A local Media3 session, shared by the shelf UI and system media notification. */
class AudioPlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dao by lazy { LibraryDatabase.get(applicationContext).library() }
    private val preferences by lazy { getSharedPreferences("audio-session", MODE_PRIVATE) }
    private var restoring = false

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
        ).setHandleAudioBecomingNoisy(true).build()
        session = MediaSession.Builder(this, player).build()
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem != null && !restoring) preferences.edit().putString("activeFile", mediaItem.mediaId).apply()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) checkpoint() }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                // A media-item transition can momentarily expose position zero before the saved
                // seek is applied. Only persist real seek events, not that transient transition.
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) checkpoint()
            }
            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) { checkpoint() }
            override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) checkpoint() }
        })
        scope.launch {
            val active = preferences.getString("activeFile", null)
            if (active != null) {
                val record = withContext(Dispatchers.IO) { dao.fileById(active) }
                val book = record?.let { withContext(Dispatchers.IO) { dao.getBook(it.bookId) } }
                val saved = withContext(Dispatchers.IO) { dao.listeningPosition(active) }
                if (saved != null) PositionClock.next(saved.revision)
                val local = record?.let { File(filesDir, "originals/${it.relativePath}") }
                if (record?.format == "AUDIO" && book != null && local?.isFile == true && player.mediaItemCount == 0) {
                    restoring = true
                    player.setMediaItem(MediaItem.Builder().setMediaId(record.id).setUri(android.net.Uri.fromFile(local))
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(book.title).setArtist(book.author)
                            .setArtworkUri(book.coverPath?.let { android.net.Uri.fromFile(File(filesDir, it)) }).build()).build())
                    player.prepare()
                    player.seekTo(saved?.positionMs?.coerceAtLeast(0) ?: 0)
                    player.setPlaybackSpeed(saved?.speed?.coerceIn(0.5f, 3f) ?: 1f)
                    restoring = false
                }
            }
        }
        scope.launch { while (isActive) { delay(10_000); if (player.isPlaying) checkpoint() } }
    }

    private fun checkpoint() {
        if (restoring || player.playerError != null) return
        val id = player.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() } ?: return
        val position = player.currentPosition.coerceAtLeast(0)
        val duration = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val speed = player.playbackParameters.speed
        val completed = player.playbackState == Player.STATE_ENDED
        val revision = PositionClock.next(System.currentTimeMillis() * 1000)
        scope.launch(Dispatchers.IO) { saveSnapshot(id, position, duration, speed, completed, revision) }
    }
    private suspend fun saveSnapshot(id: String, position: Long, duration: Long, speed: Float, completed: Boolean, revision: Long) {
        val file = dao.fileById(id) ?: return
        if (file.format != "AUDIO") return
        dao.saveListeningPosition(ListeningPosition(id, position, duration, speed, System.currentTimeMillis(), completed, revision))
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
    override fun onDestroy() {
        val id = player.currentMediaItem?.mediaId
        val position = player.currentPosition.coerceAtLeast(0)
        val duration = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val speed = player.playbackParameters.speed
        val completed = player.playbackState == Player.STATE_ENDED
        if (id != null && player.playerError == null) runBlocking(Dispatchers.IO) { runCatching { saveSnapshot(id, position, duration, speed, completed, PositionClock.next(System.currentTimeMillis() * 1000)) } }
        scope.cancel(); session?.release(); session = null; player.release()
        super.onDestroy()
    }
}
