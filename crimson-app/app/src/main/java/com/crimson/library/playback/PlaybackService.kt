package com.crimson.library.playback

import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.room.Room
import com.crimson.library.data.LibraryDatabase
import com.crimson.library.data.ListeningPositionEntity
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Owns playback and its sleep timer independently of the Activity. Playback,
 * timer countdown and listening checkpoints survive Activity destruction.
 */
class PlaybackService : MediaSessionService() {
    companion object {
        const val COMMAND_SET_SLEEP_TIMER = "com.crimson.library.SET_SLEEP_TIMER"
        const val EXTRA_SLEEP_TIMER_MINUTES = "sleep_timer_minutes"
    }

    private var mediaSession: MediaSession? = null
    private var playerInstance: ExoPlayer? = null
    private var sleepTimerJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val databaseDelegate = lazy {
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
    private val database by databaseDelegate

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
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) persistPosition(player)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                persistPosition(player)
            }
        })
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val defaults = super.onConnect(session, controller)
                    val commands = defaults.availableSessionCommands.buildUpon()
                        .add(SessionCommand(COMMAND_SET_SLEEP_TIMER, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(commands)
                        .setAvailablePlayerCommands(defaults.availablePlayerCommands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction == COMMAND_SET_SLEEP_TIMER) {
                        val minutes = args.getInt(EXTRA_SLEEP_TIMER_MINUTES, 0)
                        setSleepTimer(minutes.takeIf { it > 0 })
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
                }
            })
            .build()
        serviceScope.launch {
            while (isActive) {
                delay(5_000)
                if (player.isPlaying) persistPosition(player)
            }
        }
    }

    private fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null) return
        if (minutes !in setOf(5, 10, 15, 20, 30, 45, 60, 90)) return
        sleepTimerJob = serviceScope.launch {
            delay(minutes * 60_000L)
            playerInstance?.pause()
            sleepTimerJob = null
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
        sleepTimerJob?.cancel()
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
        if (databaseDelegate.isInitialized()) runCatching { database.close() }
        super.onDestroy()
    }
}
