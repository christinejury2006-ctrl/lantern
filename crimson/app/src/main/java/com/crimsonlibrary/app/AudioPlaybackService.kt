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
import com.crimsonlibrary.app.storage.BookAccess
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** A local Media3 session, shared by the shelf UI and system media notification. */
@androidx.media3.common.util.UnstableApi
class AudioPlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dao by lazy { LibraryDatabase.get(applicationContext).library() }
    private val preferences by lazy { getSharedPreferences("audio-session", MODE_PRIVATE) }
    private var restoring = true
    private var pendingSelection = false
    private val queueRecovery = QueueRecoveryGuard()
    // Every source represented in the live queue stays leased, not just the current track.
    // This prevents a background queue item from being offloaded before it is played.
    private val audioReadLeases = mutableMapOf<String, com.crimsonlibrary.app.storage.StorageCoordinator.Lease>()
    private val blockedQueueBooks = mutableSetOf<String>()
    private fun syncQueueReadLeases() {
        val requested = (0 until player.mediaItemCount).mapNotNull { index ->
            player.getMediaItemAt(index).mediaMetadata.extras?.getString("crimsonBookId")
        }.toSet()
        (requested - audioReadLeases.keys).forEach { bookId ->
            val lease = BookAccess.read(applicationContext, bookId)
            if (lease == null) blockedQueueBooks.add(bookId)
            else {
                audioReadLeases[bookId] = lease
                blockedQueueBooks.remove(bookId)
            }
        }
        (audioReadLeases.keys - requested).toList().forEach { bookId ->
            audioReadLeases.remove(bookId)?.close()
        }
        blockedQueueBooks.retainAll(requested)
        if (blockedQueueBooks.isNotEmpty()) {
            player.pause()
            preferences.edit().putString("queueWarning",
                "A queued audiobook is being safely offloaded. Its track was paused; reopen the book after the storage operation finishes.").apply()
        }
    }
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
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) pendingSelection = true
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && sleepPrefs.getString("mode", null) == "track") { player.pause(); clearSleep() }
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) checkpoint()
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) checkpoint(); persistQueue() }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                syncQueueReadLeases()
                persistQueue()
            }
            override fun onRepeatModeChanged(repeatMode: Int) { persistQueue() }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { persistQueue() }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                val requestedBook = player.currentMediaItem?.mediaMetadata?.extras?.getString("crimsonBookId")
                if (playWhenReady && requestedBook != null && requestedBook in blockedQueueBooks) {
                    player.pause()
                    preferences.edit().putString("queueWarning",
                        "This audiobook is temporarily unavailable because its verified cloud copy is being offloaded. Reopen it after the operation finishes.").apply()
                    return
                }
                if (playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                    pendingSelection = false
                    if (!restoring) queueRecovery.userContinued()
                }
                persistQueue()
            }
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
                        val bookId = oldItem.mediaMetadata.extras?.getString("crimsonBookId")
                        if (bookId != null && bookId !in blockedQueueBooks) {
                            // The queue lease may be released by a simultaneous queue edit.
                            // Hold a second lease until this asynchronous completion write ends.
                            val checkpointLease = BookAccess.read(applicationContext, bookId)
                            if (checkpointLease != null) {
                                scope.launch(Dispatchers.IO) {
                                    try { saveSnapshot(id, endedAt, endedAt, speed, index == count - 1, revision, index, trackCompleted = true) }
                                    finally { checkpointLease.close() }
                                }.invokeOnCompletion { checkpointLease.close() }
                            }
                        }
                    }
                }
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                    pendingSelection = false
                    if (!restoring) queueRecovery.userContinued()
                    checkpoint()
                }
                persistQueue()
            }
            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) { checkpoint() }
            override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) { checkpoint(); if (sleepPrefs.getString("mode", null) == "track") clearSleep() } }
        })
        preferences.edit().putBoolean("queueRestoring", true).apply()
        scope.launch {
            try {
                // Restore only if no controller has populated the player while IO was in flight.
                val snapshot = preferences.getString("queue", null)
                val legacy = preferences.getString("activeFile", null)
                val result = withContext(Dispatchers.IO) { restoreItems(snapshot, legacy) }
                val adoptedSnapshot = player.mediaItemCount == 0
                queueRecovery.restored(result.missing, adoptedSnapshot)
                if (adoptedSnapshot && result.items.isNotEmpty()) {
                    player.setMediaItems(result.items, result.index, result.position)
                    syncQueueReadLeases()
                    player.repeatMode = result.repeatMode
                    player.shuffleModeEnabled = result.shuffle
                    player.setPlaybackSpeed(result.speed)
                    player.prepare()
                    player.pause() // explicit user action is required after process restoration
                    if (result.missingCurrent) pendingSelection = true
                }
                if (result.missing) preferences.edit().putString("queueWarning", if (result.missingCurrent) "The current track is unavailable. The first available track is selected and paused; choose a track or press play to continue." else "Some audiobook tracks could not be restored because their files are unavailable.").apply()
                // Do not erase an unavailable active item by writing a replacement checkpoint.
                if (player.mediaItemCount > 0) persistQueue()
            } finally {
                restoring = false
                preferences.edit().putBoolean("queueRestoring", false).apply()
            }
        }
        scope.launch { while (isActive) { delay(2_000); if (player.isPlaying) { checkpoint(); persistQueue() } } }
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

    private data class RestoredQueue(val items: List<MediaItem>, val index: Int = 0, val position: Long = 0,
        val speed: Float = 1f, val repeatMode: Int = Player.REPEAT_MODE_OFF, val shuffle: Boolean = false, val missing: Boolean = false, val missingCurrent: Boolean = false)

    /** Queue snapshot is the only queue source of truth; Room retains independent listening checkpoints. */
    private fun persistQueue() {
        if (restoring || !queueRecovery.mayPersist() || player.playerError != null) return
        if (player.mediaItemCount == 0) {
            // An explicit queue clear must not resurrect the previous queue after process death.
            preferences.edit().remove("queue").remove("activeFile").apply()
            return
        }
        val entries = JSONArray()
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            entries.put(JSONObject().put("id", item.mediaId).put("track", item.mediaMetadata.extras?.getString("crimsonTrackTitle") ?: ""))
        }
        val state = JSONObject().put("version", 1).put("items", entries)
            .put("current", player.currentMediaItem?.mediaId ?: "").put("index", player.currentMediaItemIndex)
            .put("position", player.currentPosition.coerceAtLeast(0)).put("updatedAt", System.currentTimeMillis()).put("speed", player.playbackParameters.speed.toDouble())
            .put("repeat", player.repeatMode).put("shuffle", player.shuffleModeEnabled)
        preferences.edit().putString("queue", state.toString()).remove("activeFile").apply()
    }

    private suspend fun restoreItems(raw: String?, legacy: String?): RestoredQueue {
        if (raw == null && legacy == null) return RestoredQueue(emptyList())
        return try {
            val state = raw?.let(::JSONObject)
            val entries = state?.getJSONArray("items") ?: JSONArray().put(JSONObject().put("id", legacy))
            require(entries.length() in 1..4096 && (state == null || state.optInt("version") == 1))
            val current = state?.optString("current") ?: legacy.orEmpty()
            val rebuilt = mutableListOf<MediaItem>()
            val cache = mutableMapOf<String, List<MediaItem>>()
            var missing = false
            for (i in 0 until entries.length()) {
                val entry = entries.getJSONObject(i); val id = entry.getString("id")
                require(id.isNotBlank() && id.length <= 200)
                val sourceId = AudioItems.sourceId(id)
                val items = cache.getOrPut(sourceId) {
                    runCatching {
                        val record = dao.fileById(sourceId) ?: error("Missing book file")
                        val book = dao.getBook(record.bookId) ?: error("Missing book")
                        AudioItems.create(applicationContext, book, record)
                    }.getOrDefault(emptyList())
                }
                if (state == null) { rebuilt.addAll(items); if (items.isEmpty()) missing = true; continue }
                val item = items.firstOrNull { it.mediaId == id && it.mediaMetadata.extras?.getString("crimsonTrackTitle").orEmpty() == entry.optString("track") }
                if (item == null) missing = true else rebuilt.add(item)
            }
            val saved = if (state == null && legacy != null) dao.listeningPosition(legacy) else null
            if (saved != null) PositionClock.next(saved.revision)
            val index = if (state == null) (saved?.trackIndex ?: 0).coerceIn(0, (rebuilt.size - 1).coerceAtLeast(0)) else rebuilt.indexOfFirst { it.mediaId == current }
            val matched = index >= 0
            // Queue snapshots and Room checkpoints are written independently. If the final
            // checkpoint landed after the queue snapshot (for example during force-stop),
            // prefer Room's newer position for the same current track instead of rewinding.
            val currentCheckpoint = if (state != null && matched) dao.listeningPosition(AudioItems.sourceId(current)) else saved
            val queueSavedAt = state?.optLong("updatedAt", 0L) ?: 0L
            val currentTrack = rebuilt.getOrNull(index)?.mediaMetadata?.extras?.getInt("crimsonTrackIndex") ?: 0
            val checkpointIsNewer = currentCheckpoint != null && currentCheckpoint.trackIndex == currentTrack &&
                (state == null || currentCheckpoint.lastPlayed > queueSavedAt)
            val restoredPosition = if (checkpointIsNewer) currentCheckpoint!!.positionMs else state?.optLong("position") ?: currentCheckpoint?.positionMs ?: 0L
            val restoredSpeed = if (checkpointIsNewer) currentCheckpoint!!.speed else state?.optDouble("speed", 1.0)?.toFloat() ?: currentCheckpoint?.speed ?: 1f
            RestoredQueue(rebuilt, index.coerceAtLeast(0), if (matched) restoredPosition.coerceAtLeast(0) else 0,
                restoredSpeed.takeIf { it.isFinite() }?.coerceIn(.5f,3f) ?: 1f,
                state?.optInt("repeat")?.takeIf { it in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL } ?: Player.REPEAT_MODE_OFF,
                state?.optBoolean("shuffle") ?: false, missing || !matched, !matched)
        } catch (_: Exception) { RestoredQueue(emptyList(), missing = true) }
    }

    private fun checkpoint() {
        if (restoring || pendingSelection || player.playerError != null) return
        val currentBookId = player.currentMediaItem?.mediaMetadata?.extras?.getString("crimsonBookId") ?: return
        if (currentBookId in blockedQueueBooks) return
        val id = player.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }?.let(AudioItems::sourceId) ?: return
        val position = player.currentPosition.coerceAtLeast(0)
        val duration = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val speed = player.playbackParameters.speed
        val trackIndex = player.currentMediaItem?.mediaMetadata?.extras?.getInt("crimsonTrackIndex") ?: 0
        val completed = player.playbackState == Player.STATE_ENDED
        val revision = PositionClock.next(System.currentTimeMillis() * 1000)
        // A checkpoint is a storage reader too. Keep its lease until the Room write finishes,
        // even if the queue is edited and its long-lived lease is released in the meantime.
        val checkpointLease = BookAccess.read(applicationContext, currentBookId) ?: return
        scope.launch(Dispatchers.IO) {
            try { saveSnapshot(id, position, duration, speed, completed, revision, trackIndex) }
            finally { checkpointLease.close() }
        }.invokeOnCompletion { checkpointLease.close() }
    }
    private suspend fun saveSnapshot(id: String, position: Long, duration: Long, speed: Float, completed: Boolean, revision: Long, trackIndex: Int, trackCompleted: Boolean = completed) {
        val file = dao.fileById(id) ?: return
        if (file.format !in listOf("AUDIO", "AUDIO_BUNDLE")) return
        dao.saveListeningPosition(ListeningPosition(id, position, duration, speed, System.currentTimeMillis(), completed, revision, trackIndex), trackCompleted)
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
    override fun onDestroy() {
        val id = player.currentMediaItem?.mediaId?.let(AudioItems::sourceId)
        val position = player.currentPosition.coerceAtLeast(0)
        val duration = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val speed = player.playbackParameters.speed
        val trackIndex = player.currentMediaItem?.mediaMetadata?.extras?.getInt("crimsonTrackIndex") ?: 0
        val completed = player.playbackState == Player.STATE_ENDED
        val currentBookId = player.currentMediaItem?.mediaMetadata?.extras?.getString("crimsonBookId")
        if (id != null && currentBookId != null && currentBookId !in blockedQueueBooks && !pendingSelection && player.playerError == null) {
            val checkpointLease = BookAccess.read(applicationContext, currentBookId)
            if (checkpointLease != null) runBlocking(Dispatchers.IO) {
                try { runCatching { saveSnapshot(id, position, duration, speed, completed, PositionClock.next(System.currentTimeMillis() * 1000), trackIndex) } }
                finally { checkpointLease.close() }
            }
        }
        persistQueue()
        scope.cancel()
        preferences.edit().putBoolean("queueRestoring", false).apply()
        audioReadLeases.values.forEach { it.close() }
        audioReadLeases.clear()
        session?.release(); session = null; player.release()
        super.onDestroy()
    }
}
