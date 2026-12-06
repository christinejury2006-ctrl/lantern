# BookFusion 2.25.1 APK: Independent Static Cross-check

**Status:** Independent static inspection, not a complete reverse-engineering report  
**Specimen:** `BookFusion+-+EPUB+&+PDF+Reader_2.25.1_APKPure.apk` (user-provided APKPure edition)  
**Package:** `com.bookfusion.android.reader`  
**Manifest version:** `2.25.1` (`versionCode=225011`)  
**SHA-256:** `0f3b47d4be3c882c9c91637025441fb264e64e764eec4c9c54647b9cd2b0b275`  
**Build metadata revision string:** `e76b8cccb71109da13af6ed66e3a182465617dcc`  
**Inspection date:** 2026-12-06

This document records findings independently verified from the supplied APK's ZIP contents, binary Android manifest, DEX string pools/class definitions, embedded SQL DDL, and signing certificate. It does not reproduce decompiled source code or proprietary assets.

## 1. Specimen and trust boundary

- The manifest identifies package `com.bookfusion.android.reader`, version `2.25.1`, version code `225011`, min SDK 26, target SDK 37 and compile SDK 37.
- The archive contains four DEX files and native libraries for both `arm64-v8a` and `armeabi-v7a`.
- The embedded VCS metadata contains revision `e76b8cccb71109da13af6ed66e3a182465617dcc`. This is build metadata, not proof that the supplied APK came from BookFusion's official release pipeline.
- The APK's embedded certificate is self-issued with subject/issuer `CN=Peng`, RSA 1024-bit, SHA-1 certificate signature. Its SHA-256 certificate fingerprint is `C5:33:C2:8C:C1:A7:2A:B4:98:50:A4:FD:4F:54:E8:E4:10:E0:2B:5D:5F:10:88:E0:91:6B:35:0E:7B:26:D3:07`.
- The certificate identity has not been matched against an independently obtained official Play Store artifact. Treat this APK as an analysis specimen, not an authenticated official build.
- No installation, runtime execution, network interception, account login, DRM bypass or server probing was performed.

## 2. Two distinct local database layers are visible

An important correction to a narrow reading of the three files under `assets/sql/`: the APK also embeds a much broader app-level Room database schema in DEX strings.

### 2.1 App-level Room database

The DEX contains `com.bookfusion.reader.data.local.AppDatabase` and generated `AppDatabase_Impl` classes. The generated implementation contains SQL table creation, index, foreign-key and migration strings. The following domain tables are represented:

| Area | Observed tables / records | What the schema establishes |
|---|---|---|
| Identity | `users`, `user_settings` | Local user identity and per-user app preferences |
| Library items | `books` | Local book metadata, `path` field (file-path semantics still need call-site tracing), cover path, remote identifiers, content type, file sizes, digest, status, progress, last-read/sync timestamps |
| Upload lifecycle | `book_uploads` | Per-book creation token, upload key, filename, state, status code and status message |
| Shelves | `bookshelves`, `bookshelves_books` | Shelves, many-to-many membership, smart flag/query and grouping; membership has sync state |
| Series | `series`, `series_books` | Series and ordered book membership (`indexx`), with sync state |
| Reading state | `books_positions` | Chapter index, in-chapter position, timestamp, percentage, offset, media-overlay reference, EPUB CFI and sync state |
| Bookmarks | `books_bookmarks` | User/book, external ID, chapter name/index, position, CFI and sync state |
| Highlights | `books_highlights` | Quote and HTML, comment, external ID, offsets, prefix/suffix anchors, chapter path/title, positional percentage/coordinates, color, tags, image metadata, timestamps and sync state |
| Highlight sync/deletion | `books_highlights_sync`, `books_highlights_deleted` | Per-book incremental sync cursor/time and deletion tombstones |
| Reading/listening analytics | `reading_time_summary`, `reading_time_tracker` | Per-user/book totals and event records including duration, timestamp, online/foreground flags and a `listening` field |
| Reader configuration | `reader_settings`, `readers` | Named reader presets, reader type and settings relationship |
| Fonts and appearance | `book_font`, `book_highlights_colors` | User fonts and recently used highlight colors |
| Metadata taxonomy | `books_authors`, `books_authors_ref`, `book_tags`, `book_categories`, `books_highlights_tags` | Author relationships and user-scoped tags/categories |
| Book settings / redirects | `book_settings`, `book_redirects` | Per-book settings records and from/to book ID redirects |
| Web snapshots | `web_snapshots`, `web_snapshot_resources`, `web_snapshot_downloads` | Offline web-article package version, entry URL, pending-upload state and ordered resource manifest with URL, digest, MIME, redirect and content-disposition fields |
| Smart-query context | `smart_query_context` | User smart-shelf/family-sharing context |

The `books` row is a particularly useful architectural reference. It separates local identifiers and paths from server identifiers and upload/download references. It also tracks metadata and file facts such as `contentType`, `originalFileContentType`, `originalFileSize`, `size`, `digest`, `coverFilePath`, `coverUrl`, `webSnapshotSize`, `metadataVersion`, `bookStatus` and `syncStatus`.

### 2.2 Sync-state design visible in the schema

Sync state is not represented only by a single library-wide flag. Fields named `syncStatus` appear on books, positions, bookmarks, highlights, shelves, shelf membership, series, series membership and reader settings. Upload state is separately represented by `book_uploads`.

Highlights have additional reconciliation structures:
- `books_highlights_sync` stores a per-book `since` value and `syncedAt`.
- `books_highlights_deleted` stores external highlight ID, book ID and deletion time.
- `books_highlights` has both local and external IDs, `addSentAt`, `addedAt` and `updatedAt`.

**Crimson lesson:** model file transfer, metadata sync and annotation sync as related but separate workflows. Use explicit per-record sync states, idempotent remote IDs, incremental cursors and deletion tombstones. Do not infer that one successful book-file upload means its metadata, reading position and annotations are all synchronized.

### 2.3 Indexes and relationships

The DEX contains indexes including:
- Books: `(userId, bookId)`, `(userId, bookStatus)`, `(userId, syncStatus, bookId)`, and `externalId`.
- Positions: `bookId`, `syncStatus`, `userId`.
- Bookmarks: `(userId, bookId)` and `(userId, syncStatus, bookmarkId)`.
- Highlights: `(userId, bookId)`, `(userId, syncStatus, highlightId)`, and `externalId`.
- Shelf membership: indexes on `bookshelfId` and `bookId`; shelves indexed by `(userId, bookshelfId)`.
- Reading-time records: indexes on `bookId` and `userId`.
- Web snapshot resources: `digest`.

Foreign keys tie book-owned rows to `books`, and many user-owned rows to `users`. Several book-child relationships cascade on book deletion. Shelf and series membership use composite primary keys.

### 2.4 Migration evidence and limitations

The DEX contains numerous `ALTER TABLE` and table-rebuild statements, including additions to books, positions, bookmarks, highlights, shelves, series, reader settings and user settings. Examples include adding EPUB CFI to positions/bookmarks, upload identifiers/status fields to books, smart-shelf query/grouping fields, highlight anchor/tag/image fields and media-overlay settings.

The inspected DEX contains many SQL statements from multiple bundled databases and libraries (including WorkManager and analytics). Do not treat the raw count of SQL strings as the number of BookFusion application migrations. The complete ordered Room migration graph and exact current database version still need to be recovered from the generated implementation and class annotations.

## 3. A second, embedded SQL DDL set

The APK also includes three standalone SQL DDL assets:

- `assets/sql/bookmark.ddl`: `Bookmark` rows include book code, chapter index, page positions, description/date and page-count/index fields.
- `assets/sql/highlight.ddl`: `Highlight` rows include chapter, start/end indices and offsets, color, text, note, style, page index and rectangle coordinates.
- `assets/sql/paging.ddl`: `Paging` rows include chapter, page count, font name/size, line spacing, dimensions, gap ratios, portrait and double-page flags.

These are distinct from the Room tables above. Their precise runtime owner and lifecycle have not yet been established. Do not collapse the three DDL assets and Room schema into one database model.

## 4. Upload, download and sync surfaces

The manifest and DEX expose:
- `BookUploadWorker` and `DownloadWorker`, both extending AndroidX WorkManager's `CoroutineWorker`.
- Separate `WebSnapshotUploadWorker` and `WebSnapshotDownloadWorker`.
- Upload API route strings `/api/user/uploads/init` and `/api/user/uploads/finalize`.
- Book routes `/api/user/books/search`, `/api/user/books/{id}`, `/api/user/books/{id}/replace`, and `/api/user/books/{id}/web_snapshot`.
- Position route `/api/user/books/{number}/reading_position`.
- Annotation routes `/api/user/highlights`, `/api/user/highlights/sync`, `/api/user/highlights/{id}`, and highlight export routes.
- `/api/user/reading/track`, shelf routes, series routes, reader preset routes and `/api/user/web_resource_blobs/init`.

These are route strings recovered from DEX. The HTTP method, request/response shape, exact retry policy and end-to-end execution order have not been established by this inspection alone. They require call-site/annotation tracing and, if permitted, controlled runtime observation.

**Strong architectural inference:** upload initialization/finalization, durable workers, local upload state and independent download workers indicate an asynchronous transfer lifecycle rather than a single synchronous upload call. This is an inference from the combined static evidence, not a fully traced sequence.

## 5. Reader and audiobook integration

- The APK packages an EPUB-oriented JavaScript asset set, including `assets/scripts/futurepress/epub.js`, `epubcfi.js`, `cfi.js`, `highlights.js`, `shared.js`, `search.js`, `font.js`, `fixed.js` and `audio.js`.
- The DEX contains `com.radaee.*` PDF classes, and the APK contains `librdpdf.so` plus `libbookfusion-ndk.so`. This supports a distinct native PDF integration, not a claim that the EPUB and PDF readers share one rendering engine.
- The manifest declares `AutoReadPlaybackService` with the AndroidX Media3 `MediaSessionService` action and foreground media-playback service type. The APK also contains `libopus_jni.so` and a remote TTS client class.
- The `reading_time_tracker.listening` field and media-overlay position reference show that listening/media-overlay activity is considered in the app's data model.

**Crimson lesson:** keep document rendering, PDF rendering, audiobook playback and EPUB media-overlay/TTS as distinct engine capabilities, while sharing the library identity, progress/position contracts, offline file manager and sync infrastructure where semantics genuinely match.

## 6. Manifest observations

- The manifest declares `allowBackup=false`, `usesCleartextTraffic=true`, a network security config resource, camera access, biometric permissions, notification permission, foreground data-sync and media-playback service permissions, and storage permissions limited by Android version.
- The app declares document-opening and sharing flows. The explicit MIME filters inspected include PDF and EPUB; this alone does not prove the complete set of import formats supported by all in-app flows.
- `HomeActivity` and the external-content activity are exported. The splash activity handles the app's custom `bookfusion://auth` callback.
- The exported server activity is protected by `android.permission.DUMP`.

These are manifest facts only. The presence of `usesCleartextTraffic=true` should be checked against the referenced network security configuration and actual endpoints before drawing a transport-security conclusion.

## 7. What remains open

1. Recover the complete Room database version, entity list, DAO query contracts and ordered migration graph.
2. Map obfuscated DAO/repository classes to the schema and identify which operations are exposed by each database accessor.
3. Trace upload init → transfer → finalize → metadata reconciliation, including retry, cancellation and duplicate-upload behavior.
4. Trace download scheduling, partial-file handling, verification/digest checks, local path assignment and offline-open fallback.
5. Trace position and highlight synchronization, including cursor advancement, conflict policy and tombstone acknowledgement.
6. Establish the ownership and lifecycle of the three `assets/sql/*.ddl` databases.
7. Determine the exact EPUB/PDF/audio format and feature boundaries from code paths, not from package names alone.
8. Compare the signing certificate against an independently acquired official Play Store APK before treating the specimen as an authentic release.

## 8. Evidence and method

- Archive inventory and SHA-256 computed locally from the user-provided APK.
- Binary Android manifest decoded from the APK's `AndroidManifest.xml`.
- DEX string pools and class definitions inspected from all four DEX files.
- Embedded SQL assets read directly from the APK.
- Signing certificate extracted from `META-INF/CERT.RSA` and inspected with OpenSSL.
- No proprietary decompiled source files or APK contents were committed to this repository.

**Confidence:** High for manifest fields, archive inventory, literal SQL strings, literal route strings, class definitions and embedded assets. Medium for architectural interpretation based on those artifacts. Low/unknown for runtime ordering, server behavior, complete migration chronology, conflict resolution and authenticity of the APKPure-signed specimen.
