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
@androidx.media3.common.util.UnstableApi
class AudioPlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dao by lazy { LibraryDatabase.get(applicationContext).library() }
    private val preferences by lazy { getSharedPreferences("audio-session", MODE_PRIVATE) }
    private var restoring = false
    private var pendingSelection = false
    private val sleepPrefs by lazy { getSharedPreferences("audio-sleep", MODE_PRIVATE) }
    private fun clearSleep() { sleepPrefs.edit().clear().apply() }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
        ).setHandleAudioBecomingNoisy(true).build()
        session = MediaSession.Builder(this, player).build()
        clearSleep() // a timer from a previous process or boot is not silently resumed
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem != null && !restoring) {
                    preferences.edit().putString("activeFile", AudioItems.sourceId(mediaItem.mediaId)).apply()
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) pendingSelection = true
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && sleepPrefs.getString("mode", null) == "track") { player.pause(); clearSleep() }
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) checkpoint()
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) checkpoint() }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                // A media-item transition can momentarily expose position zero before the saved
                // seek is applied. Only persist real seek events, not that transient transition.
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    val oldItem = oldPosition.mediaItem
                    if (oldItem != null) {
                        val id = AudioItems.sourceId(oldItem.mediaId)
                        val index = oldItem.mediaMetadata.extras?.getInt("crimsonTrackIndex") ?: 0
                        val count = oldItem.mediaMetadata.extras?.getInt("crimsonTrackCount") ?: 1
                        val endedAt = oldPosition.positionMs.coerceAtLeast(0)
                        val speed = player.playbackParameters.speed
                        val revision = PositionClock.next(System.currentTimeMillis() * 1000)
                        scope.launch(Dispatchers.IO) { saveSnapshot(id, endedAt, endedAt, speed, index == count - 1, revision, index) }
                    }
                }
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) { pendingSelection = false; checkpoint() }
            }
            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) { checkpoint() }
            override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) { checkpoint(); if (sleepPrefs.getString("mode", null) == "track") clearSleep() } }
        })
        scope.launch {
            val active = preferences.getString("activeFile", null)
            if (active != null) {
                val record = withContext(Dispatchers.IO) { dao.fileById(active) }
                val book = record?.let { withContext(Dispatchers.IO) { dao.getBook(it.bookId) } }
                val saved = withContext(Dispatchers.IO) { dao.listeningPosition(active) }
                if (saved != null) PositionClock.next(saved.revision)
                if (record?.format in listOf("AUDIO", "AUDIO_BUNDLE") && record != null && book != null && player.mediaItemCount == 0) {
                    val items = try { withContext(Dispatchers.IO) { AudioItems.create(applicationContext, book, record) } } catch (_: Exception) { emptyList() }
                    if (items.isNotEmpty() && player.mediaItemCount == 0) {
                        restoring = true
                        player.setMediaItems(items)
                        player.prepare()
                        player.seekTo((saved?.trackIndex ?: 0).coerceIn(0, items.lastIndex), saved?.positionMs?.coerceAtLeast(0) ?: 0)
                        player.setPlaybackSpeed(saved?.speed?.coerceIn(0.5f, 3f) ?: 1f)
                        restoring = false
                    }
                }
            }
        }
        scope.launch { while (isActive) { delay(10_000); if (player.isPlaying) checkpoint() } }
        scope.launch { while (isActive) {
            delay(500)
            val mode = sleepPrefs.getString("mode", null)
            if (mode == "time" && android.os.SystemClock.elapsedRealtime() >= sleepPrefs.getLong("deadline", Long.MAX_VALUE)) {
                player.pause(); clearSleep()
            } else if (mode == "chapter") {
                if (player.currentMediaItem?.mediaId != sleepPrefs.getString("mediaId", null)) clearSleep()
                else if (player.currentPosition >= sleepPrefs.getLong("chapterEnd", Long.MAX_VALUE)) { player.pause(); clearSleep() }
            }
        } }
    }

    private fun checkpoint() {
        if (restoring || pendingSelection || player.playerError != null) return
        val id = player.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }?.let(AudioItems::sourceId) ?: return
        val position = player.currentPosition.coerceAtLeast(0)
        val duration = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val speed = player.playbackParameters.speed
        val trackIndex = player.currentMediaItem?.mediaMetadata?.extras?.getInt("crimsonTrackIndex") ?: 0
        val completed = player.playbackState == Player.STATE_ENDED
        val revision = PositionClock.next(System.currentTimeMillis() * 1000)
        scope.launch(Dispatchers.IO) { saveSnapshot(id, position, duration, speed, completed, revision, trackIndex) }
    }
    private suspend fun saveSnapshot(id: String, position: Long, duration: Long, speed: Float, completed: Boolean, revision: Long, trackIndex: Int) {
        val file = dao.fileById(id) ?: return
        if (file.format !in listOf("AUDIO", "AUDIO_BUNDLE")) return
        dao.saveListeningPosition(ListeningPosition(id, position, duration, speed, System.currentTimeMillis(), completed, revision, trackIndex))
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
    override fun onDestroy() {
        val id = player.currentMediaItem?.mediaId?.let(AudioItems::sourceId)
        val position = player.currentPosition.coerceAtLeast(0)
        val duration = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val speed = player.playbackParameters.speed
        val trackIndex = player.currentMediaItem?.mediaMetadata?.extras?.getInt("crimsonTrackIndex") ?: 0
        val completed = player.playbackState == Player.STATE_ENDED
        if (id != null && !pendingSelection && player.playerError == null) runBlocking(Dispatchers.IO) { runCatching { saveSnapshot(id, position, duration, speed, completed, PositionClock.next(System.currentTimeMillis() * 1000), trackIndex) } }
        scope.cancel(); session?.release(); session = null; player.release()
        super.onDestroy()
    }
}
