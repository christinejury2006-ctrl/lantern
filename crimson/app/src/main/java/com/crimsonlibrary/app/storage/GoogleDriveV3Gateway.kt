package com.crimsonlibrary.app.storage

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Versioned device-wide library snapshots are recovery points and must not be pruned by upload.
 * Other object types retain their existing replacement cleanup behavior.
 */
internal fun shouldDeletePreviousDriveCopy(objectType: String): Boolean =
    objectType != GoogleDriveStorageProvider.LIBRARY_STATE_TYPE

/**
 * The MainActivity restore flow selects state by Drive creation time. Use that same unambiguous
 * head when deciding whether an upload is already represented; an older matching snapshot must
 * not suppress a new backup when a newer snapshot contains different state.
 */
internal fun reusableLatestLibraryStateSnapshot(states: List<RemoteObject>): RemoteObject? {
    val valid = states.filter {
        it.objectKey == GoogleDriveStorageProvider.LIBRARY_STATE_KEY &&
            it.objectType == GoogleDriveStorageProvider.LIBRARY_STATE_TYPE &&
            it.sizeBytes in 1L..CloudLibraryState.MAX_BYTES &&
            it.sha256?.matches(Regex("(?i)^[a-f0-9]{64}$")) == true
    }
    if (valid.isEmpty()) return null
    val newestTime = valid.mapNotNull { it.createdAtEpochMillis }.maxOrNull()
    val newest = if (newestTime == null) valid else valid.filter { it.createdAtEpochMillis == newestTime }
    val payloads = newest.map { it.sizeBytes to requireNotNull(it.sha256).lowercase() }.distinct()
    return newest.firstOrNull().takeIf { payloads.size == 1 }
}

/**
 * Drive v3 implementation using the narrow drive.file scope.
 * Resumable upload sessions are chunked and queried after interrupted chunks.
 * Access tokens are supplied by the activity and are never persisted here.
 */
class GoogleDriveV3Gateway(
    context: Context,
    private val accessToken: () -> String
) : GoogleDriveGateway {
    private val preferences = context.applicationContext.getSharedPreferences("crimson_drive", Context.MODE_PRIVATE)

    override suspend fun upload(
        file: File,
        objectKey: String,
        displayName: String,
        mimeType: String,
        expectedSha256: String,
        bookFormat: String?,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit,
        objectType: String
    ): RemoteObject = withContext(Dispatchers.IO) {
        require(file.isFile && file.length() > 0L)
        val actual = sha256(file)
        require(actual.equals(expectedSha256, ignoreCase = true)) { "The local file changed before upload." }
        val folderId = ensureFolder()
        val previousCopy = if (objectType == GoogleDriveStorageProvider.LIBRARY_STATE_TYPE &&
            objectKey == GoogleDriveStorageProvider.LIBRARY_STATE_KEY) {
            reusableLatestLibraryStateSnapshot(listLibraryStates())
        } else {
            findByObjectKey(objectKey)
        }
        if (previousCopy != null && previousCopy.sizeBytes == file.length() &&
            previousCopy.sha256.equals(actual, ignoreCase = true) &&
            remoteSha256(previousCopy.objectId).equals(actual, ignoreCase = true)) {
            return@withContext previousCopy.copy(verified = true)
        }
        val sessionKey = uploadSessionKey(objectKey, actual)
        var session = preferences.getString(sessionKey, null)
        var offset = 0L
        var remoteId: String? = null
        val savedSession = session
        if (savedSession != null) {
            val resumed = runCatching { queryUploadSession(savedSession, file.length()) }.getOrNull()
            if (resumed != null) { offset = resumed.first; remoteId = resumed.second } else session = null
        }
        val metadata = JSONObject().apply {
            put("name", displayName)
            put("mimeType", mimeType.ifBlank { "application/octet-stream" })
            put("parents", org.json.JSONArray().put(folderId))
            put("appProperties", JSONObject().apply {
                put("crimsonObjectKey", objectKey)
                put("crimsonSha256", actual)
                put("crimsonFormat", objectType)
                put("crimsonBookFormat", bookFormat.orEmpty())
            })
        }
        if (session == null) {
            session = beginResumableUpload(metadata, file.length(), mimeType.ifBlank { "application/octet-stream" })
            preferences.edit().putString(sessionKey, session).apply()
            offset = 0L
            remoteId = null
        }
        val activeSession = session ?: error("Google Drive upload session could not be created.")
        java.io.RandomAccessFile(file, "r").use { input ->
            val buffer = ByteArray(CHUNK_BYTES)
            while (offset < file.length()) {
                input.seek(offset)
                val wanted = minOf(buffer.size.toLong(), file.length() - offset).toInt()
                val read = input.read(buffer, 0, wanted)
                check(read == wanted) { "The local file ended during upload." }
                val next = sendChunk(activeSession, buffer, read, offset, file.length())
                offset = next.first
                remoteId = next.second ?: remoteId
                onProgress(offset, file.length())
            }
        }
        val id = remoteId ?: queryUploadSession(activeSession, file.length()).second
            ?: error("Google Drive did not confirm the completed upload.")
        val remote = fetchMetadata(id) ?: error("Uploaded file could not be found in Google Drive.")
        check(remote.sizeBytes == file.length()) { "Google Drive stored a different file size." }
        check(remoteSha256(id).equals(actual, ignoreCase = true)) {
            "The uploaded copy failed SHA-256 verification. The local original has been retained."
        }
        preferences.edit().remove(sessionKey).apply()
        if (previousCopy != null && previousCopy.objectId != remote.objectId &&
            shouldDeletePreviousDriveCopy(objectType)) deleteRemote(previousCopy.objectId)
        remote.copy(sha256 = actual, verified = true)
    }

    override suspend fun download(
        objectId: String,
        destination: File,
        onProgress: (bytesReceived: Long, totalBytes: Long?) -> Unit
    ): RemoteObject = withContext(Dispatchers.IO) {
        val remote = fetchMetadata(objectId) ?: error("This Google Drive book no longer exists.")
        val expectedSize = BoundedCloudDownload.validatedSize(remote.objectType, remote.sizeBytes)
        destination.parentFile?.mkdirs()
        downloadBytes(objectId, destination, expectedSize, onProgress)
        remote
    }

    override suspend fun downloadSnapshot(
        expected: RemoteObject, destination: File, onProgress: (Long, Long?) -> Unit
    ): RemoteObject = withContext(Dispatchers.IO) {
        val current = fetchMetadata(expected.objectId) ?: error("This Google Drive book no longer exists.")
        validateOriginalMetadataSnapshot(expected, current)
        val expectedSize = BoundedCloudDownload.validatedSize("original", expected.sizeBytes)
        destination.parentFile?.mkdirs()
        // Enforce the budgeted length while streaming, even if the object changes
        // after metadata inspection; the provider also re-hashes the result.
        downloadBytes(expected.objectId, destination, expectedSize, onProgress)
        current
    }

    override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject = withContext(Dispatchers.IO) {
        require(expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        val remote = fetchMetadata(objectId) ?: error("The Google Drive object no longer exists.")
        require(remote.sha256.equals(expectedSha256, ignoreCase = true)) { "Drive metadata does not match the saved catalogue checksum." }
        val actual = remoteSha256(objectId)
        check(actual.equals(expectedSha256, ignoreCase = true)) { "The remote Drive payload failed SHA-256 verification." }
        check(remote.sizeBytes > 0L) { "The remote Drive object is empty." }
        remote.copy(sha256 = actual, verified = true)
    }

    override suspend fun inspect(objectId: String): RemoteObject? = withContext(Dispatchers.IO) {
        fetchMetadata(objectId)
    }

    /**
     * Discovers the remote catalogue without downloading book payloads. Drive's
     * page token is followed until exhaustion so large libraries are not silently
     * truncated to the first page.
     */
    override suspend fun listObjects(): List<RemoteObject> = withContext(Dispatchers.IO) {
        val folderId = ensureFolder()
        val discovered = mutableListOf<RemoteObject>()
        var pageToken: String? = null
        do {
            val query = "'" + folderId + "' in parents and trashed=false"
            val fields = "nextPageToken,files(id,name,mimeType,size,createdTime,appProperties)"
            val url = API + "/files?q=" + encode(query) + "&pageSize=1000&fields=" + encode(fields) +
                (pageToken?.let { "&pageToken=" + encode(it) } ?: "")
            val connection = open("GET", url)
            val response = try {
                requireSuccess(connection)
                JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally { connection.disconnect() }
            val files = response.optJSONArray("files")
            if (files != null) for (index in 0 until files.length()) {
                val item = files.optJSONObject(index) ?: continue
                val properties = item.optJSONObject("appProperties")
                val key = properties?.optString("crimsonObjectKey").orEmpty()
                val format = properties?.optString("crimsonFormat").orEmpty()
                // Ignore unrelated files placed in the folder manually.
                if (key.isBlank() || format != "original") continue
                discovered += RemoteObject(
                    providerId = GoogleDriveStorageProvider.PROVIDER_ID,
                    objectId = item.getString("id"),
                    objectKey = key,
                    displayName = item.optString("name"),
                    mimeType = item.optString("mimeType", "application/octet-stream"),
                    sizeBytes = item.optString("size").toLongOrNull() ?: 0L,
                    sha256 = properties?.optString("crimsonSha256")?.takeIf { it.isNotBlank() },
                    verified = false,
                    createdAtEpochMillis = item.optString("createdTime").takeIf { it.isNotBlank() }?.let {
                        runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
                    },
                    bookFormat = properties?.optString("crimsonBookFormat")?.takeIf { it.isNotBlank() }
                )
            }
            pageToken = response.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
        discovered
    }

    override suspend fun listManifests(): List<RemoteObject> = withContext(Dispatchers.IO) {
        val folderId = ensureFolder()
        val discovered = mutableListOf<RemoteObject>()
        var pageToken: String? = null
        do {
            val query = "'" + folderId + "' in parents and trashed=false"
            val fields = "nextPageToken,files(id,name,mimeType,size,createdTime,appProperties)"
            val url = API + "/files?q=" + encode(query) + "&pageSize=1000&fields=" + encode(fields) +
                (pageToken?.let { "&pageToken=" + encode(it) } ?: "")
            val connection = open("GET", url)
            val response = try {
                requireSuccess(connection)
                JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally { connection.disconnect() }
            val files = response.optJSONArray("files")
            if (files != null) for (index in 0 until files.length()) {
                val item = files.optJSONObject(index) ?: continue
                val properties = item.optJSONObject("appProperties") ?: continue
                if (properties.optString("crimsonFormat") != "manifest") continue
                val key = properties.optString("crimsonObjectKey").orEmpty()
                if (!key.startsWith("manifest:")) continue
                discovered += RemoteObject(
                    providerId = GoogleDriveStorageProvider.PROVIDER_ID,
                    objectId = item.getString("id"),
                    objectKey = key,
                    displayName = item.optString("name"),
                    mimeType = item.optString("mimeType", "application/json"),
                    sizeBytes = item.optString("size").toLongOrNull() ?: 0L,
                    sha256 = properties.optString("crimsonSha256").takeIf { it.isNotBlank() },
                    verified = false,
                    createdAtEpochMillis = item.optString("createdTime").takeIf { it.isNotBlank() }?.let {
                        runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
                    },
                    bookFormat = properties.optString("crimsonBookFormat").takeIf { it.isNotBlank() },
                    objectType = "manifest"
                )
            }
            pageToken = response.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
        discovered
    }

    override suspend fun listLibraryStates(): List<RemoteObject> = withContext(Dispatchers.IO) {
        val folderId = ensureFolder()
        val discovered = mutableListOf<RemoteObject>()
        var pageToken: String? = null
        do {
            val query = "'" + folderId + "' in parents and trashed=false"
            val fields = "nextPageToken,files(id,name,mimeType,size,createdTime,appProperties)"
            val url = API + "/files?q=" + encode(query) + "&pageSize=1000&fields=" + encode(fields) +
                (pageToken?.let { "&pageToken=" + encode(it) } ?: "")
            val connection = open("GET", url)
            val response = try {
                requireSuccess(connection)
                JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally { connection.disconnect() }
            val files = response.optJSONArray("files")
            if (files != null) for (index in 0 until files.length()) {
                val item = files.optJSONObject(index) ?: continue
                val properties = item.optJSONObject("appProperties") ?: continue
                if (properties.optString("crimsonFormat") != "library_state") continue
                val key = properties.optString("crimsonObjectKey").orEmpty()
                if (key != GoogleDriveStorageProvider.LIBRARY_STATE_KEY) continue
                discovered += RemoteObject(
                    providerId = GoogleDriveStorageProvider.PROVIDER_ID,
                    objectId = item.getString("id"),
                    objectKey = key,
                    displayName = item.optString("name"),
                    mimeType = item.optString("mimeType", "application/json"),
                    sizeBytes = item.optString("size").toLongOrNull() ?: 0L,
                    sha256 = properties.optString("crimsonSha256").takeIf { it.isNotBlank() },
                    verified = false,
                    createdAtEpochMillis = item.optString("createdTime").takeIf { it.isNotBlank() }?.let {
                        runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
                    },
                    bookFormat = properties.optString("crimsonBookFormat").takeIf { it.isNotBlank() },
                    objectType = GoogleDriveStorageProvider.LIBRARY_STATE_TYPE
                )
            }
            pageToken = response.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
        discovered
    }

    override suspend fun listAudioQueues(): List<RemoteObject> = withContext(Dispatchers.IO) {
        val folderId = ensureFolder()
        val discovered = mutableListOf<RemoteObject>()
        var pageToken: String? = null
        do {
            val query = "'" + folderId + "' in parents and trashed=false"
            val fields = "nextPageToken,files(id,name,mimeType,size,createdTime,appProperties)"
            val url = API + "/files?q=" + encode(query) + "&pageSize=1000&fields=" + encode(fields) +
                (pageToken?.let { "&pageToken=" + encode(it) } ?: "")
            val connection = open("GET", url)
            val response = try {
                requireSuccess(connection)
                JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally { connection.disconnect() }
            val files = response.optJSONArray("files")
            if (files != null) for (index in 0 until files.length()) {
                val item = files.optJSONObject(index) ?: continue
                val properties = item.optJSONObject("appProperties") ?: continue
                if (properties.optString("crimsonFormat") != "audio_queue") continue
                val key = properties.optString("crimsonObjectKey").orEmpty()
                if (!key.startsWith("audio-queue:")) continue
                discovered += RemoteObject(
                    providerId = GoogleDriveStorageProvider.PROVIDER_ID,
                    objectId = item.getString("id"),
                    objectKey = key,
                    displayName = item.optString("name"),
                    mimeType = item.optString("mimeType", "application/json"),
                    sizeBytes = item.optString("size").toLongOrNull() ?: 0L,
                    sha256 = properties.optString("crimsonSha256").takeIf { it.isNotBlank() },
                    verified = false,
                    createdAtEpochMillis = item.optString("createdTime").takeIf { it.isNotBlank() }?.let {
                        runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
                    },
                    bookFormat = properties.optString("crimsonBookFormat").takeIf { it.isNotBlank() },
                    objectType = "audio_queue"
                )
            }
            pageToken = response.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
        discovered
    }

    override suspend fun listCovers(): List<RemoteObject> = withContext(Dispatchers.IO) {
        val folderId = ensureFolder()
        val discovered = mutableListOf<RemoteObject>()
        var pageToken: String? = null
        do {
            val query = "'" + folderId + "' in parents and trashed=false"
            val fields = "nextPageToken,files(id,name,mimeType,size,createdTime,appProperties)"
            val url = API + "/files?q=" + encode(query) + "&pageSize=1000&fields=" + encode(fields) +
                (pageToken?.let { "&pageToken=" + encode(it) } ?: "")
            val connection = open("GET", url)
            val response = try {
                requireSuccess(connection)
                JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally { connection.disconnect() }
            val files = response.optJSONArray("files")
            if (files != null) for (index in 0 until files.length()) {
                val item = files.optJSONObject(index) ?: continue
                val properties = item.optJSONObject("appProperties") ?: continue
                if (properties.optString("crimsonFormat") != "cover") continue
                val key = properties.optString("crimsonObjectKey").orEmpty()
                if (!key.startsWith("cover:")) continue
                discovered += RemoteObject(
                    providerId = GoogleDriveStorageProvider.PROVIDER_ID,
                    objectId = item.getString("id"),
                    objectKey = key,
                    displayName = item.optString("name"),
                    mimeType = item.optString("mimeType", "application/octet-stream"),
                    sizeBytes = item.optString("size").toLongOrNull() ?: 0L,
                    sha256 = properties.optString("crimsonSha256").takeIf { it.isNotBlank() },
                    verified = false,
                    createdAtEpochMillis = item.optString("createdTime").takeIf { it.isNotBlank() }?.let {
                        runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
                    },
                    bookFormat = properties.optString("crimsonBookFormat").takeIf { it.isNotBlank() },
                    objectType = "cover"
                )
            }
            pageToken = response.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
        discovered
    }

    override suspend fun delete(objectId: String) = withContext(Dispatchers.IO) {
        val connection = open("DELETE", API + "/files/" + encode(objectId))
        try {
            val code = connection.responseCode
            if (code !in 200..299 && code != 404) throw driveError(connection, code)
        } finally { connection.disconnect() }
    }

    override suspend fun stream(objectId: String, sink: OutputStream) = withContext(Dispatchers.IO) {
        val connection = open("GET", API + "/files/" + encode(objectId) + "?alt=media")
        try {
            requireSuccess(connection)
            connection.inputStream.use { source -> source.copyTo(sink) }
            sink.flush()
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun sha256(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun ensureFolder(): String {
        preferences.getString("folder_id", null)?.let { cached ->
            if (fetchMetadata(cached) != null) return cached
        }
        val query = "name='Crimson Library' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        val search = open("GET", API + "/files?q=" + encode(query) + "&spaces=drive&fields=files(id,name)")
        val existing = try {
            requireSuccess(search)
            JSONObject(search.inputStream.bufferedReader().use { it.readText() })
                .optJSONArray("files")?.optJSONObject(0)?.optString("id")
        } finally { search.disconnect() }?.takeIf { it.isNotBlank() }
        if (existing != null) {
            preferences.edit().putString("folder_id", existing).apply()
            return existing
        }
        val body = JSONObject().put("name", "Crimson Library")
            .put("mimeType", "application/vnd.google-apps.folder")
        val created = request("POST", API + "/files?fields=id", body.toString().toByteArray(), "application/json")
        val id = try {
            requireSuccess(created)
            JSONObject(created.inputStream.bufferedReader().use { it.readText() }).getString("id")
        } finally { created.disconnect() }
        preferences.edit().putString("folder_id", id).apply()
        return id
    }

    private fun beginResumableUpload(metadata: JSONObject, size: Long, mimeType: String): String {
        val connection = open("POST", UPLOAD + "/files?uploadType=resumable&fields=id,name,mimeType,size,createdTime,appProperties", true)
        try {
            connection.setRequestProperty("X-Upload-Content-Type", mimeType)
            connection.setRequestProperty("X-Upload-Content-Length", size.toString())
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.doOutput = true
            connection.outputStream.use { it.write(metadata.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) throw driveError(connection, code)
            return connection.getHeaderField("Location") ?: error("Google Drive did not return an upload session.")
        } finally {
            connection.disconnect()
        }
    }

    private fun sendChunk(session: String, bytes: ByteArray, count: Int, offset: Long, total: Long): Pair<Long, String?> {
        val connection = open("PUT", session, true)
        try {
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            connection.setRequestProperty("Content-Length", count.toString())
            connection.setRequestProperty("Content-Range", "bytes " + offset + "-" + (offset + count - 1) + "/" + total)
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(count)
            connection.outputStream.use { it.write(bytes, 0, count) }
            val code = connection.responseCode
            if (code == 308) {
                val acknowledged = DriveUploadProgress.acknowledgedOffset(
                    connection.getHeaderField("Range"), total
                )
                return acknowledged to null
            }
            if (code in 200..299) {
                val id = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optString("id")
                return total to id
            }
            throw driveError(connection, code)
        } catch (failure: Exception) {
            val status = queryUploadSession(session, total)
            if (status.first > offset || status.second != null) return status
            throw failure
        } finally {
            connection.disconnect()
        }
    }

    private fun queryUploadSession(session: String, total: Long): Pair<Long, String?> {
        val connection = open("PUT", session, true)
        try {
            connection.setRequestProperty("Content-Range", "bytes */" + total)
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(0)
            connection.outputStream.close()
            val code = connection.responseCode
            if (code == 308) {
                return DriveUploadProgress.acknowledgedOffset(
                    connection.getHeaderField("Range"), total
                ) to null
            }
            if (code in 200..299) {
                val id = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optString("id")
                return total to id
            }
            throw driveError(connection, code)
        } finally {
            connection.disconnect()
        }
    }

    private fun findByObjectKey(objectKey: String): RemoteObject? {
        val escaped = objectKey.replace("\\", "\\\\").replace("'", "\\'")
        val query = "appProperties has { key='crimsonObjectKey' and value='" + escaped + "' } and trashed=false"
        val connection = open("GET", API + "/files?q=" + encode(query) + "&spaces=drive&pageSize=2&fields=files(id)")
        val id = try {
            requireSuccess(connection)
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optJSONArray("files")?.optJSONObject(0)?.optString("id")
        } finally { connection.disconnect() }
        return id?.takeIf { it.isNotBlank() }?.let { fetchMetadata(it) }
    }

    private fun deleteRemote(id: String) {
        val connection = open("DELETE", API + "/files/" + encode(id))
        try { val code = connection.responseCode; if (code !in 200..299 && code != 404) throw driveError(connection, code) }
        finally { connection.disconnect() }
    }
    private fun fetchMetadata(id: String): RemoteObject? {
        val connection = open("GET", API + "/files/" + encode(id) + "?fields=id,name,mimeType,size,createdTime,appProperties")
        try {
            if (connection.responseCode == 404) return null
            requireSuccess(connection)
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val properties = json.optJSONObject("appProperties")
            return RemoteObject(
                providerId = GoogleDriveStorageProvider.PROVIDER_ID,
                objectId = json.getString("id"),
                objectKey = properties?.optString("crimsonObjectKey").orEmpty(),
                displayName = json.optString("name"),
                mimeType = json.optString("mimeType", "application/octet-stream"),
                sizeBytes = json.optString("size").toLongOrNull() ?: 0L,
                sha256 = properties?.optString("crimsonSha256")?.takeIf { it.isNotBlank() },
                verified = false,
                createdAtEpochMillis = json.optString("createdTime").takeIf { it.isNotBlank() }?.let {
                    runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
                },
                bookFormat = properties?.optString("crimsonBookFormat")?.takeIf { it.isNotBlank() },
                objectType = properties?.optString("crimsonFormat")?.takeIf { it.isNotBlank() } ?: "original"
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun remoteSha256(id: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val connection = open("GET", API + "/files/" + encode(id) + "?alt=media")
        try {
            requireSuccess(connection)
            connection.inputStream.use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
        } finally {
            connection.disconnect()
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun downloadBytes(id: String, destination: File, expectedSize: Long, progress: ((Long, Long?) -> Unit)?) {
        val connection = open("GET", API + "/files/" + encode(id) + "?alt=media")
        try {
            requireSuccess(connection)
            val total = connection.getHeaderField("Content-Length")?.toLongOrNull()
            if (total != null) check(total == expectedSize) { "Cloud response size does not match the object metadata." }
            connection.inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    BoundedCloudDownload.copy(input, output, expectedSize) { received ->
                        progress?.invoke(received, total ?: expectedSize)
                    }
                    output.fd.sync()
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun request(method: String, url: String, body: ByteArray?, contentType: String?): HttpURLConnection {
        val connection = open(method, url, body != null)
        if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
        if (body != null) connection.outputStream.use { it.write(body) }
        return connection
    }

    private fun open(method: String, url: String, output: Boolean = false): HttpURLConnection {
        val token = accessToken().takeIf { it.isNotBlank() } ?: error("Reconnect Google Drive to continue.")
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = output
            setRequestProperty("Authorization", "Bearer " + token)
            setRequestProperty("Accept", "application/json")
        }
    }

    private fun requireSuccess(connection: HttpURLConnection) {
        val code = connection.responseCode
        if (code !in 200..299) throw driveError(connection, code)
    }

    private fun driveError(connection: HttpURLConnection, code: Int): IllegalStateException {
        val detail = runCatching { connection.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
        return IllegalStateException(
            when (code) {
                401 -> "Google Drive authorization expired. Reconnect Drive and retry."
                403 -> "Google Drive denied access or the account has insufficient quota."
                404 -> "The Google Drive item could not be found."
                429 -> "Google Drive rate limit reached. Try again shortly."
                else -> "Google Drive request failed (HTTP " + code + "). " + detail.orEmpty().take(240)
            }
        )
    }

    private fun uploadSessionKey(objectKey: String, checksum: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest((objectKey + ":" + checksum).toByteArray(Charsets.UTF_8))
        return "upload_session_" + digest.joinToString("") { "%02x".format(it) }
    }

    private fun encode(value: String): String = Uri.encode(value)

    companion object {
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        private const val CHUNK_BYTES = 8 * 1024 * 1024
    }
}
