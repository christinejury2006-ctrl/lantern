package com.crimson.library.playback

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.room.Room
import com.crimson.library.data.LibraryDatabase
import com.crimson.library.data.ListeningPositionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/**
 * Owns the audiobook player independently of the Activity so playback can
 * continue while Crimson is backgrounded or the screen is locked.
 */
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var playerInstance: ExoPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val database by lazy {
        Room.databaseBuilder(applicationContext, LibraryDatabase::class.java, "crimson-library.db")
            .addMigrations(
                LibraryDatabase.MIGRATION_1_2,
                LibraryDatabase.MIGRATION_2_3,
                LibraryDatabase.MIGRATION_3_4,
                LibraryDatabase.MIGRATION_4_5,
                LibraryDatabase.MIGRATION_5_6,
                LibraryDatabase.MIGRATION_6_7
            )
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()
        playerInstance = player
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) persistPosition(player)
            }

            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int
            ) {
                persistPosition(player)
            }
        })
        mediaSession = MediaSession.Builder(this, player).build()
        serviceScope.launch {
            while (isActive) {
                delay(5_000)
                if (player.isPlaying) persistPosition(player)
            }
        }
    }

    private fun persistPosition(player: ExoPlayer) {
        val item = player.currentMediaItem ?: return
        val editionId = item.mediaId.takeIf { it.isNotBlank() } ?: return
        // Snapshot ExoPlayer state on its application thread before switching to IO.
        val position = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf { it >= 0L } ?: 0L
        val speed = player.playbackParameters.speed
        val eventTime = System.currentTimeMillis()
        serviceScope.launch(Dispatchers.IO) {
            runCatching {
                database.libraryDao().saveListeningPosition(
                    ListeningPositionEntity(
                        editionId = editionId,
                        positionMs = position,
                        durationMs = duration,
                        updatedAt = eventTime,
                        playbackSpeed = speed
                    )
                )
            }
        }
    }

    private suspend fun persistPositionAndWait(player: ExoPlayer) {
        val item = player.currentMediaItem ?: return
        val editionId = item.mediaId.takeIf { it.isNotBlank() } ?: return
        val checkpoint = ListeningPositionEntity(
            editionId = editionId,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.takeIf { it >= 0L } ?: 0L,
            updatedAt = System.currentTimeMillis(),
            playbackSpeed = player.playbackParameters.speed
        )
        withContext(Dispatchers.IO) {
            database.libraryDao().saveListeningPosition(checkpoint)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        playerInstance?.let(::persistPosition)
        super.onTaskRemoved(rootIntent)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        playerInstance?.let { player ->
            // Finish the final checkpoint before releasing the player and database.
            runCatching { runBlocking { persistPositionAndWait(player) } }
        }
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        playerInstance = null
        serviceScope.cancel()
        database.close()
        super.onDestroy()
    }
}
