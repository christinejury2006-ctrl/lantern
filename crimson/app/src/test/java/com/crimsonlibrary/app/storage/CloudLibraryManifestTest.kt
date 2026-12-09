package com.crimsonlibrary.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudLibraryManifestTest {
    private fun sample() = CloudLibraryManifest(
        bookId = "book-1", originalObjectKey = "book-1",
        originalSha256 = "a".repeat(64), originalSizeBytes = 4096L,
        displayName = "Example.epub", mimeType = "application/epub+zip", format = "EPUB",
        title = "Example", author = "A. Writer", description = "A description",
        language = "en", identifiers = mapOf("isbn" to "9780000000000"),
        isbn = "9780000000000", asin = "B012345678", publisher = "Example Press", publicationDate = "2024-03-12",
        coverObjectKey = "cover:book-1", coverSha256 = "b".repeat(64),
        series = "The Examples", seriesNumber = 2,
        collections = listOf(ManifestCollection("c1", "Favorites")),
        bookmarks = listOf(ManifestBookmark("m1", 12, "A note", 100L, "epubcfi(/6/4)")),
        annotations = listOf(ManifestAnnotation("h1", "{\"href\":\"chapter.xhtml\"}", "A selected passage", 0x66F2C94C, 1, 110L, 120L)),
        readingProgress = ManifestReadingProgress(12, 35, 1200, "epubcfi(/6/4)", "READING", 200L, 3L),
        listeningProgress = listOf(ManifestListeningProgress("audio-1", 3000, 9000, 1.25f, 250L, false, 4L)),
        updatedAtEpochMillis = 500L
    )

    @Test fun roundTripPreservesCatalogueAndProgress() {
        val restored = CloudLibraryManifest.fromJson(sample().toJson())
        assertEquals(sample(), restored)
    }


    @Test fun editionIdentityRequiresVersionSixAndRoundTrips() {
        val id = "0e66e625-b5e5-4a29-b57f-f727d466caa7"
        val linked = sample().copy(schemaVersion = CloudLibraryManifest.EDITIONS_VERSION, workId = id)
        assertEquals(linked, CloudLibraryManifest.fromJson(linked.toJson()))
        val unlinked = linked.copy(workId = null)
        assertEquals(unlinked, CloudLibraryManifest.fromJson(unlinked.toJson()))
        assertThrows(IllegalArgumentException::class.java) { sample().copy(workId = id) }
        assertThrows(IllegalArgumentException::class.java) { linked.copy(workId = "../not-a-uuid") }
        assertThrows(IllegalArgumentException::class.java) { CloudLibraryManifest.fromJson(linked.toJson().replace(id, "")) }
    }

    @Test fun versionOneManifestRemainsReadableWithoutEditionFields() {
        val legacy = sample().copy(schemaVersion = 1, annotations = emptyList()).toJson()
            .replace(",\"annotations\":[]", "")
            .replace(",\"isbn\":\"9780000000000\"", "")
            .replace(",\"asin\":\"B012345678\"", "")
            .replace(",\"publisher\":\"Example Press\"", "")
            .replace(",\"publicationDate\":\"2024-03-12\"", "")
        val restored = CloudLibraryManifest.fromJson(legacy)
        assertNull(restored.isbn)
        assertNull(restored.asin)
        assertNull(restored.publisher)
        assertNull(restored.publicationDate)
    }
    @Test fun listeningTrackIndexRoundTripsAndLegacyRecordsDefaultToZero() {
        val audio = sample().copy(listeningProgress = listOf(
            ManifestListeningProgress("file", 3000, 9000, 1.5f, 250, false, 4, trackIndex = 7)
        ))
        assertEquals(7, CloudLibraryManifest.fromJson(audio.toJson()).listeningProgress.single().trackIndex)
        val legacy = audio.toJson().replace(",\"trackIndex\":7", "")
        assertEquals(0, CloudLibraryManifest.fromJson(legacy).listeningProgress.single().trackIndex)
        assertThrows(IllegalArgumentException::class.java) {
            audio.copy(listeningProgress = listOf(audio.listeningProgress.single().copy(trackIndex = -1)))
        }
    }

    @Test fun nullableFieldsRemainNull() {
        val original = sample().copy(language = null, isbn = null, asin = null, publisher = null,
            publicationDate = null, coverObjectKey = null, coverSha256 = null,
            seriesNumber = null, collections = emptyList(), bookmarks = emptyList(),
            readingProgress = null, listeningProgress = emptyList())
        val restored = CloudLibraryManifest.fromJson(original.toJson())
        assertNull(restored.language)
        assertNull(restored.isbn)
        assertNull(restored.asin)
        assertNull(restored.publisher)
        assertNull(restored.publicationDate)
        assertNull(restored.coverObjectKey)
        assertNull(restored.readingProgress)
        assertEquals(emptyList<ManifestBookmark>(), restored.bookmarks)
    }

    @Test fun versionTwoManifestWithoutAnnotationsRemainsReadable() {
        val legacy = sample().copy(schemaVersion = 2, annotations = emptyList()).toJson()
            .replace(",\"annotations\":[]", "")
        val restored = CloudLibraryManifest.fromJson(legacy)
        assertEquals(emptyList<ManifestAnnotation>(), restored.annotations)
    }

    @Test fun rejectsAnnotationsOnNonEpubOriginal() {
        val pdf = sample().copy(format = "PDF")
        val remote = matchingRemote().copy(mimeType = "application/pdf", bookFormat = "PDF")
        assertThrows(IllegalArgumentException::class.java) { pdf.validateFor(remote) }
    }

    @Test fun rejectsUnknownSchemaVersion() {
        val json = sample().toJson().replace("\"schemaVersion\":3", "\"schemaVersion\":99")
        assertThrows(IllegalArgumentException::class.java) { CloudLibraryManifest.fromJson(json) }
    }

    @Test fun rejectsIncompleteCoverReference() {
        assertThrows(IllegalArgumentException::class.java) { sample().copy(coverObjectKey = null) }
        assertThrows(IllegalArgumentException::class.java) { sample().copy(coverObjectKey = "not-a-cover-key") }
    }

    private fun matchingRemote(
        objectKey: String = "book-1",
        size: Long = 4096L,
        checksum: String = "a".repeat(64)
    ) = RemoteObject(
        providerId = "google_drive", objectId = "drive-1", objectKey = objectKey,
        displayName = "Example.epub", mimeType = "application/epub+zip",
        sizeBytes = size, sha256 = checksum, verified = true,
        createdAtEpochMillis = 500L, bookFormat = "EPUB", objectType = "original"
    )

    @Test fun validatesManifestAgainstExactRemoteOriginal() {
        assertEquals(sample(), sample().validateFor(matchingRemote()))
    }

    @Test fun rejectsManifestForAnotherBookOrChangedRemotePayload() {
        assertThrows(IllegalArgumentException::class.java) { sample().validateFor(matchingRemote(objectKey = "book-2")) }
        assertThrows(IllegalArgumentException::class.java) { sample().validateFor(matchingRemote(size = 4097L)) }
        assertThrows(IllegalArgumentException::class.java) { sample().validateFor(matchingRemote(checksum = "c".repeat(64))) }
    }

    @Test fun acceptsComicFormatsAndRejectsRetiredFormats() {
        listOf(
            Triple("COMIC_CBZ", "Example.cbz", "application/vnd.comicbook+zip"),
            Triple("COMIC_CBR", "Example.cbr", "application/x-cbr")
        ).forEach { (format, name, mime) ->
            val comic = sample().copy(format = format, displayName = name, mimeType = mime, annotations = emptyList())
            val remote = matchingRemote().copy(displayName = name, mimeType = mime, bookFormat = format)
            assertEquals(comic, comic.validateFor(remote))
        }
        listOf("DOCX", "TXT", "HTML", "HTML_BUNDLE", "AZW3", "KF8").forEach { retired ->
            assertThrows(IllegalArgumentException::class.java) {
                sample().copy(format = retired).validateFor(matchingRemote())
            }
        }
    }

    @Test fun rejectsUnsupportedFormatInOtherwiseMatchingManifest() {
        assertThrows(IllegalArgumentException::class.java) {
            sample().copy(format = "UNKNOWN").validateFor(matchingRemote())
        }
    }

    @Test fun rejectsInvalidChecksum() {
        assertThrows(IllegalArgumentException::class.java) { sample().copy(originalSha256 = "not-a-hash") }
    }
}
