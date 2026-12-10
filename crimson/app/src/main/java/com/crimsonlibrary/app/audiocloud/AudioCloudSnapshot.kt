package com.crimsonlibrary.app.audiocloud

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Portable proposal for bundle track mapping, independent checkpoints and queue state.
 * This codec is not the existing Drive manifest and is not wired to uploads or restore.
 * It contains no credentials, access tokens or resumable-upload URLs.
 */
internal data class AudioCloudTrack(val index: Int, val entryName: String, val sizeBytes: Long, val sha256: String)
internal data class AudioCloudProgress(
    val trackIndex: Int, val positionMs: Long, val durationMs: Long,
    val speed: Double, val completed: Boolean, val revision: Long, val lastPlayedEpochMillis: Long
)
internal data class AudioCloudBundle(
    val bookId: String, val originalObjectKey: String, val archiveSha256: String, val archiveSizeBytes: Long,
    val tracks: List<AudioCloudTrack>, val progress: List<AudioCloudProgress>
)
internal data class AudioCloudQueueEntry(val bookId: String, val trackIndex: Int)
internal data class AudioCloudQueue(
    val entries: List<AudioCloudQueueEntry>, val currentIndex: Int?, val positionMs: Long,
    val speed: Double, val revision: Long
)
internal data class AudioCloudSnapshot(val bundles: List<AudioCloudBundle>, val queue: AudioCloudQueue?)

internal object AudioCloudSnapshotCodec {
    private const val VERSION = 1
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_BUNDLES = 100
    private const val MAX_TRACKS = 200
    private const val MAX_QUEUE = 2000
    private const val MAX_ARCHIVE = 512L * 1024 * 1024
    private const val MAX_TRACK = 256L * 1024 * 1024
    private const val MAX_TOTAL = 768L * 1024 * 1024
    private val audioExtensions = setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "wav")
    private val digest = Regex("(?i)^[a-f0-9]{64}$")
    private val bookId = Regex("^[A-Za-z0-9_-]{1,128}$")

    fun encode(snapshot: AudioCloudSnapshot): String {
        validate(snapshot)
        val text = JSONObject().apply {
            put("version", VERSION)
            put("bundles", JSONArray().apply { snapshot.bundles.forEach { bundle ->
                put(JSONObject().apply {
                    put("bookId", bundle.bookId); put("originalObjectKey", bundle.originalObjectKey)
                    put("archiveSha256", bundle.archiveSha256.lowercase(Locale.ROOT)); put("archiveSizeBytes", bundle.archiveSizeBytes)
                    put("tracks", JSONArray().apply { bundle.tracks.forEach { track ->
                        put(JSONObject().put("index", track.index).put("entryName", track.entryName)
                            .put("sizeBytes", track.sizeBytes).put("sha256", track.sha256.lowercase(Locale.ROOT)))
                    } })
                    put("progress", JSONArray().apply { bundle.progress.forEach { progress ->
                        put(JSONObject().put("trackIndex", progress.trackIndex).put("positionMs", progress.positionMs)
                            .put("durationMs", progress.durationMs).put("speed", progress.speed).put("completed", progress.completed)
                            .put("revision", progress.revision).put("lastPlayed", progress.lastPlayedEpochMillis))
                    } })
                })
            } })
            put("queue", snapshot.queue?.let { queue -> JSONObject().apply {
                put("entries", JSONArray().apply { queue.entries.forEach { entry ->
                    put(JSONObject().put("bookId", entry.bookId).put("trackIndex", entry.trackIndex))
                } })
                put("currentIndex", queue.currentIndex ?: JSONObject.NULL)
                put("positionMs", queue.positionMs); put("speed", queue.speed); put("revision", queue.revision)
            } } ?: JSONObject.NULL)
        }.toString()
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Audio cloud snapshot exceeds its size limit." }
        return text
    }

    private fun JSONObject.strictLong(key: String): Long {
        val value = get(key)
        require(value is Int || value is Long) { "Expected integer for $key." }
        return (value as Number).toLong()
    }

    private fun JSONObject.strictInt(key: String): Int {
        val value = strictLong(key)
        require(value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) { "Integer out of range for $key." }
        return value.toInt()
    }

    private fun JSONObject.strictString(key: String): String {
        val value = get(key)
        require(value is String) { "Expected string for $key." }
        return value
    }

    private fun JSONObject.strictBoolean(key: String): Boolean {
        val value = get(key)
        require(value is Boolean) { "Expected boolean for $key." }
        return value
    }

    private fun JSONObject.strictDouble(key: String): Double {
        val value = get(key)
        require(value is Number) { "Expected number for $key." }
        return value.toDouble()
    }

    fun decode(text: String): AudioCloudSnapshot {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Audio cloud snapshot exceeds its size limit." }
        val root = JSONObject(text)
        require(root.strictInt("version") == VERSION) { "Unsupported audio cloud snapshot version." }
        val bundleJson = root.getJSONArray("bundles")
        require(bundleJson.length() <= MAX_BUNDLES)
        val bundles = (0 until bundleJson.length()).map { index ->
            val item = bundleJson.getJSONObject(index)
            val trackJson = item.getJSONArray("tracks")
            val progressJson = item.getJSONArray("progress")
            require(trackJson.length() <= MAX_TRACKS && progressJson.length() <= MAX_TRACKS)
            AudioCloudBundle(
                item.strictString("bookId"), item.strictString("originalObjectKey"), item.strictString("archiveSha256"), item.strictLong("archiveSizeBytes"),
                (0 until trackJson.length()).map { i -> trackJson.getJSONObject(i).let {
                    AudioCloudTrack(it.strictInt("index"), it.strictString("entryName"), it.strictLong("sizeBytes"), it.strictString("sha256"))
                } },
                (0 until progressJson.length()).map { i -> progressJson.getJSONObject(i).let {
                    AudioCloudProgress(it.strictInt("trackIndex"), it.strictLong("positionMs"), it.strictLong("durationMs"),
                        it.strictDouble("speed"), it.strictBoolean("completed"), it.strictLong("revision"), it.strictLong("lastPlayed"))
                } }
            )
        }
        require(root.has("queue")) { "Missing audio queue state." }
        val queue = (if (root.isNull("queue")) null else root.getJSONObject("queue"))?.let { item ->
            val entries = item.getJSONArray("entries")
            require(entries.length() <= MAX_QUEUE)
            require(item.has("currentIndex")) { "Missing audio queue current index." }
            AudioCloudQueue((0 until entries.length()).map { i -> entries.getJSONObject(i).let {
                AudioCloudQueueEntry(it.strictString("bookId"), it.strictInt("trackIndex"))
            } }, if (item.isNull("currentIndex")) null else item.strictInt("currentIndex"),
                item.strictLong("positionMs"), item.strictDouble("speed"), item.strictLong("revision"))
        }
        return AudioCloudSnapshot(bundles, queue).also(::validate)
    }

    /** Reject mismatched archives or reordered/changed track mappings before any state is applied. */
    fun validateArchiveMapping(bundle: AudioCloudBundle, index: AudioBundleArchiveIndex.Index) {
        validate(AudioCloudSnapshot(listOf(bundle), null))
        require(bundle.archiveSha256.equals(index.archiveSha256, ignoreCase = true) && bundle.archiveSizeBytes == index.archiveSizeBytes) {
            "The audiobook archive does not match the saved cloud snapshot."
        }
        require(bundle.tracks.size == index.tracks.size && bundle.tracks.zip(index.tracks).all { (saved, actual) ->
            saved.index == actual.index && saved.entryName == actual.entryName && saved.sizeBytes == actual.sizeBytes &&
                saved.sha256.equals(actual.sha256, ignoreCase = true)
        }) { "The audiobook track mapping changed; listening state was not applied." }
    }

    private fun validate(snapshot: AudioCloudSnapshot) {
        require(snapshot.bundles.size <= MAX_BUNDLES)
        require(snapshot.bundles.map { it.bookId }.distinct().size == snapshot.bundles.size) { "Duplicate audiobook identity." }
        snapshot.bundles.forEach { bundle ->
            require(bookId.matches(bundle.bookId) && bundle.originalObjectKey == bundle.bookId) { "Invalid audiobook identity." }
            require(digest.matches(bundle.archiveSha256) && bundle.archiveSizeBytes in 1..MAX_ARCHIVE)
            require(bundle.tracks.size in 1..MAX_TRACKS)
            require(bundle.tracks.map { it.index } == bundle.tracks.indices.toList()) { "Audiobook track indices must be contiguous and ordered." }
            val names = mutableSetOf<String>()
            var totalBytes = 0L
            bundle.tracks.forEach { track ->
                val parts = track.entryName.split('/')
                require(track.entryName.isNotBlank() && track.entryName.length <= 1024 && !track.entryName.startsWith('/') &&
                    !track.entryName.contains('\\') && parts.all { it.isNotEmpty() && it != "." && it != ".." && ':' !in it && it.none { c -> c.code < 32 } })
                require(names.add(track.entryName.lowercase(Locale.ROOT))) { "Duplicate audiobook track path." }
                require(track.entryName.substringAfterLast('.', "").lowercase(Locale.ROOT) in audioExtensions)
                require(track.sizeBytes in 0..MAX_TRACK && digest.matches(track.sha256))
                totalBytes += track.sizeBytes
                require(totalBytes <= MAX_TOTAL) { "Audiobook tracks exceed the extraction limit." }
            }
            require(bundle.progress.size <= MAX_TRACKS && bundle.progress.map { it.trackIndex }.distinct().size == bundle.progress.size)
            bundle.progress.forEach { p ->
                require(p.trackIndex in bundle.tracks.indices && p.positionMs >= 0 && p.durationMs >= 0 &&
                    p.speed.isFinite() && p.speed > 0 && p.revision >= 0 && p.lastPlayedEpochMillis >= 0)
            }
        }
        snapshot.queue?.let { queue ->
            require(queue.entries.size <= MAX_QUEUE && queue.positionMs >= 0 && queue.speed.isFinite() && queue.speed > 0 && queue.revision >= 0)
            require(if (queue.entries.isEmpty()) queue.currentIndex == null else queue.currentIndex != null && queue.currentIndex in queue.entries.indices)
            val byBook = snapshot.bundles.associateBy { it.bookId }
            queue.entries.forEach { entry ->
                val bundle = requireNotNull(byBook[entry.bookId]) { "Queue references a missing audiobook." }
                require(entry.trackIndex in bundle.tracks.indices) { "Queue references a missing track." }
            }
        }
    }
}
