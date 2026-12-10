package com.crimsonlibrary.app.audiocloud

import org.json.JSONArray
import org.json.JSONObject

/** Portable queue identity uses book ID and source digest, never device paths or file IDs. */
internal data class PortableQueueTrack(val bookId: String, val sha256: String, val bytes: Long, val format: String, val track: Int)
internal data class PortableAudioQueue(val tracks: List<PortableQueueTrack>, val current: Int, val positionMs: Long,
    val speed: Float, val repeat: Int, val shuffle: Boolean, val savedAt: Long)

internal object PortableAudioQueueCodec {
    const val MAX_BYTES = 2 * 1024 * 1024
    fun encode(queue: PortableAudioQueue): String {
        validate(queue)
        return JSONObject().put("version", 1).put("current", queue.current).put("position", queue.positionMs)
            .put("speed", queue.speed.toDouble()).put("repeat", queue.repeat).put("shuffle", queue.shuffle).put("savedAt", queue.savedAt)
            .put("tracks", JSONArray().apply { queue.tracks.forEach { t -> put(JSONObject().put("book", t.bookId)
                .put("sha256", t.sha256).put("bytes", t.bytes).put("format", t.format).put("track", t.track)) } }).toString()
            .also { require(it.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) }
    }

    fun decode(text: String): PortableAudioQueue {
        require(text.toByteArray(Charsets.UTF_8).size in 1..MAX_BYTES)
        val root = JSONObject(text)
        fun JSONObject.integer(key: String): Long = get(key).let { require(it is Int || it is Long); (it as Number).toLong() }
        fun JSONObject.small(key: String): Int = integer(key).also { require(it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) }.toInt()
        fun JSONObject.text(key: String): String = get(key) as? String ?: error("Invalid queue field: $key")
        require(root.small("version") == 1)
        val rows = root.getJSONArray("tracks")
        require(rows.length() in 1..2000)
        val tracks = (0 until rows.length()).map { i -> rows.getJSONObject(i).let {
            PortableQueueTrack(it.text("book"), it.text("sha256"), it.integer("bytes"), it.text("format"), it.small("track"))
        } }
        val speed = root.get("speed"); val shuffle = root.get("shuffle")
        require(speed is Number && shuffle is Boolean)
        return PortableAudioQueue(tracks, root.small("current"), root.integer("position"), speed.toFloat(), root.small("repeat"), shuffle, root.integer("savedAt")).also(::validate)
    }

    private fun validate(queue: PortableAudioQueue) {
        require(queue.tracks.size in 1..2000 && queue.current in queue.tracks.indices && queue.positionMs >= 0 &&
            queue.speed.isFinite() && queue.speed in .5f..3f && queue.repeat in 0..2 && queue.savedAt >= 0)
        queue.tracks.forEach {
            require(it.bookId.matches(Regex("^[A-Za-z0-9_-]{1,128}$")) && it.sha256.matches(Regex("(?i)^[a-f0-9]{64}$")) &&
                it.bytes in 1L until 1024L * 1024 * 1024 && it.format in setOf("AUDIO", "AUDIO_BUNDLE") &&
                it.track in 0..199 && (it.format != "AUDIO" || it.track == 0))
        }
    }
}
