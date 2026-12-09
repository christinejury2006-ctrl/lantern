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
    fun create(context: Context, book: Book, record: BookFile, confirmedOverPreferred: Boolean = false): List<MediaItem> {
        val root = File(context.filesDir, "originals").canonicalFile
        val local = File(root, record.relativePath).canonicalFile
        require(local.parentFile == root) { "Invalid audiobook path" }
        // Cached cloud bytes are rehashed on every session rebuild; Android may clear them.
        val cloudSource = !local.isFile
        val source = if (!cloudSource) local else
            com.crimsonlibrary.app.storage.cachedAudioFile(context.cacheDir, book.id, record.sha256, record.bytes)
        require(source != null && ImportJournal.matches(source, PendingImport(record.id, "", record.format, record.bytes, record.sha256.lowercase()))) {
            "Audiobook source is unavailable or failed verification; restore it first."
        }
        var bundleIndex: com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex.Index? = null
        val tracks = when (record.format) {
            "AUDIO" -> listOf(AudioBundle.Track(book.title, source))
            "AUDIO_BUNDLE" -> {
                if (cloudSource) {
                    com.crimsonlibrary.app.storage.AudioBundleProof.verify(context.cacheDir, book.id, record.sha256, record.bytes, source)
                }
                // Local archives need the same extraction admission as cloud-only archives.
                // Extraction writes every decoded track into cache, so bypassing the shared
                // reservation here could exceed the phone's hard storage protection threshold.
                val index = com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex.build(source, record.sha256)
                bundleIndex = index
                val required = index.tracks.sumOf { it.sizeBytes }.coerceAtLeast(1L)
                val admission = com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(context.filesDir, context.cacheDir)
                    .reserve(required, confirmedOverPreferred)
                require(admission is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted) {
                    "Audiobook tracks need more temporary storage. Open the book from the library to confirm, or free space."
                }
                try { AudioBundle.prepare(context, source, record.id) } finally { admission.reservation.close() }
            }
            else -> throw IllegalArgumentException("Not an audiobook")
        }
        return tracks.mapIndexed { index, track ->
            val chapters = AudioChapters.read(track.file)
            val extras = Bundle().apply {
                val indexedTrack = bundleIndex?.tracks?.getOrNull(index)
                putString("crimsonBookId", book.id); putString("crimsonTrackTitle", track.title); putInt("crimsonTrackIndex", index); putInt("crimsonTrackCount", tracks.size)
                putString("crimsonSourceSha256", record.sha256.lowercase())
                putLong("crimsonSourceBytes", record.bytes)
                putString("crimsonTrackSha256", indexedTrack?.sha256 ?: record.sha256.lowercase())
                putString("crimsonTrackEntryName", indexedTrack?.entryName ?: record.relativePath)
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
