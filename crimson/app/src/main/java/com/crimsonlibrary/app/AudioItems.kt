package com.crimsonlibrary.app

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File

@androidx.media3.common.util.UnstableApi
object AudioItems {
    /** Call on an IO dispatcher. Cached track files live for at least the current media session. */
    fun create(context: Context, book: Book, record: BookFile): List<MediaItem> {
        val root = File(context.filesDir, "originals").canonicalFile
        val local = File(root, record.relativePath).canonicalFile
        require(local.parentFile == root) { "Invalid audiobook path" }
        // Cloud-only single-file audio may reuse the exact verified download after process restart.
        // Grouped cloud playback stays blocked until its mapping and extraction lifecycle are coordinated.
        val source = if (local.isFile) local else if (record.format == "AUDIO")
            com.crimsonlibrary.app.storage.cachedAudioFile(context.cacheDir, book.id, record.sha256, record.bytes)
        else null
        require(source != null && ImportJournal.matches(source, PendingImport(record.id, "", record.format, record.bytes, record.sha256.lowercase()))) {
            "Audiobook source is unavailable or failed verification; restore it first."
        }
        val tracks = when (record.format) {
            "AUDIO" -> listOf(AudioBundle.Track(book.title, source))
            "AUDIO_BUNDLE" -> AudioBundle.prepare(context, source, record.id)
            else -> throw IllegalArgumentException("Not an audiobook")
        }
        return tracks.mapIndexed { index, track ->
            val chapters = AudioChapters.read(track.file)
            val extras = Bundle().apply {
                putString("crimsonTrackTitle", track.title); putInt("crimsonTrackIndex", index); putInt("crimsonTrackCount", tracks.size)
                putLongArray("crimsonChapterStarts", chapters.map { it.startMs }.toLongArray())
                putStringArray("crimsonChapterTitles", chapters.map { it.title }.toTypedArray())
            }
            MediaItem.Builder().setMediaId(if (record.format == "AUDIO") record.id else "${record.id}:$index").setUri(Uri.fromFile(track.file))
                .setMediaMetadata(MediaMetadata.Builder().setTitle(book.title).setArtist(book.author).setExtras(extras)
                    .setArtworkUri(book.coverPath?.let { Uri.fromFile(File(context.filesDir, it)) }).build()).build()
        }
    }
    fun sourceId(mediaId: String) = mediaId.substringBefore(':')
}
