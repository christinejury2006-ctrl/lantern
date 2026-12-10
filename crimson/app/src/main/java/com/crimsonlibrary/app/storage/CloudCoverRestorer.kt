package com.crimsonlibrary.app.storage

import android.content.Context
import android.graphics.BitmapFactory
import com.crimsonlibrary.app.LibraryDao
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

/** Best-effort cover hydration for a metadata-only catalogue; never overwrites a local cover. */
internal class CloudCoverRestorer(private val context: Context, private val dao: LibraryDao, private val provider: CloudStorageProvider) {
    suspend fun restoreMissing(manifest: CloudLibraryManifest, listedCovers: List<RemoteObject>): Boolean =
        StorageMutationGate.mutex.withLock {
            val key = manifest.coverObjectKey ?: return@withLock false
            val hash = manifest.coverSha256 ?: return@withLock false
            val book = dao.getBook(manifest.bookId) ?: return@withLock false
            val previousCoverPath = book.coverPath
            val previousCover = com.crimsonlibrary.app.existingOwnedCover(context.filesDir, previousCoverPath)
            val staleCover = previousCover?.takeUnless { file ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                bounds.outWidth > 0 && bounds.outHeight > 0 &&
                    bounds.outWidth.toLong() * bounds.outHeight <= MAX_COVER_PIXELS
            }
            if (previousCover != null && staleCover == null) return@withLock false
            if (previousCoverPath != null && !previousCoverPath.matches(Regex("covers/[0-9a-fA-F-]{36}\\.(png|jpg|webp|gif)"))) {
                return@withLock false
            }
            if (dao.filesForBook(manifest.bookId).none {
                    it.sha256.equals(manifest.originalSha256, ignoreCase = true) && it.bytes == manifest.originalSizeBytes
                }) return@withLock false
            val remote = listedCovers.filter { it.objectKey == key }.singleOrNull() ?: return@withLock false
            if (remote.providerId != provider.providerId || remote.objectType != "cover" ||
                !remote.sha256.equals(hash, ignoreCase = true) || remote.sizeBytes !in 1L..MAX_COVER_BYTES) return@withLock false
            val extension = when (remote.mimeType) {
                "image/png" -> "png"
                "image/jpeg" -> "jpg"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                else -> return@withLock false
            }
            // Drive metadata can change after listing. Reserve the full maximum allowed
            // cover download, and do not prompt or cross the preferred budget in discovery.
            val admission = StorageMutationGate.coordinator(context.filesDir, context.cacheDir).reserve(MAX_COVER_BYTES)
            val reservation = (admission as? StorageCoordinator.Admission.Granted)?.reservation ?: return@withLock false
            var stage: File? = null
            var target: File? = null
            var published = false
            var linked = false
            try {
                val stagingRoot = File(context.cacheDir, "cloud-covers").canonicalFile
                check(stagingRoot.isDirectory || stagingRoot.mkdirs())
                val staging = File(stagingRoot, "${UUID.randomUUID()}.partial")
                stage = staging
                val downloaded = provider.download(remote.objectId, staging)
                validateDownloadedAuxiliary(remote, downloaded, "cover")
                require(staging.length() == remote.sizeBytes)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(staging.absolutePath, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0 &&
                    bounds.outWidth.toLong() * bounds.outHeight <= MAX_COVER_PIXELS) { "Invalid cloud cover image." }
                val root = File(context.filesDir, "covers").canonicalFile
                check(root.isDirectory || root.mkdirs())
                val cover = File(root, "${UUID.randomUUID()}.$extension").canonicalFile
                target = cover
                require(cover.parentFile == root)
                publishRestoredFile(staging, cover)
                linked = true
                // Don't delete an attached cover if cancellation arrives while the DB call returns.
                withContext(NonCancellable) {
                    val newPath = "covers/${cover.name}"
                    // A missing pointer fills only a NULL cover. A stale pointer is replaced only
                    // if it still holds the value we read, so a concurrent change is not overwritten.
                    published = if (previousCoverPath == null) {
                        dao.setCoverIfMissing(manifest.bookId, newPath) == 1
                    } else {
                        dao.replaceCoverIfUnchanged(manifest.bookId, previousCoverPath, newPath) == 1
                    }
                }
                published
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            } finally {
                stage?.delete()
                if (linked && !published) target?.delete()
                if (published) staleCover?.delete()
                reservation.close()
            }
        }

    companion object {
        private const val MAX_COVER_BYTES = 8L * 1024L * 1024L
        private const val MAX_COVER_PIXELS = 100_000_000L
    }
}
