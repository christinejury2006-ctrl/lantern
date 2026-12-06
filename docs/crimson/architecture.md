# Crimson architecture

> **Status:** working architecture record, based on repository inspection on 2026-12-05. This document describes the code on the `crimson/library-lifecycle-design` branch (which is stacked on `arena/a383a1e2-lantern`) and the documented state of the reader work. It is not a release-readiness declaration. Where code, assignment reports and older issue notes disagree, the discrepancy is called out instead of silently choosing the most optimistic claim.

## 1. Project boundaries and repository layout

Crimson is a separate Android application project nested inside the Lantern repository. Its Gradle root is `crimson/`. Do not run project-level Gradle commands from the repository root unless intentionally targeting another project.

- Repository: `christinejury2006-ctrl/lantern`
- Crimson Gradle root: `crimson/`
- Android application module: `crimson/app/`
- Namespace and application ID: `com.crimsonlibrary.app`
- Room database filename: `crimson-library.db`
- Launcher activity: `MainActivity`
- Main application package: `crimson/app/src/main/java/com/crimsonlibrary/app/`

Relevant source locations confirmed in the current branch:

| Area | Location |
|---|---|
| Gradle project configuration | `crimson/settings.gradle.kts`, `crimson/build.gradle.kts`, `crimson/app/build.gradle.kts` |
| Android manifest | `crimson/app/src/main/AndroidManifest.xml` |
| Main Compose activity and app-level flows | `crimson/app/src/main/java/com/crimsonlibrary/app/MainActivity.kt` |
| Room entities, DAO, database, migrations and local-library operations | `crimson/app/src/main/java/com/crimsonlibrary/app/LocalLibrary.kt` |
| EPUB reader | `crimson/app/src/main/java/com/crimsonlibrary/app/ReadiumReaderActivity.kt` |
| Audio playback service | `crimson/app/src/main/java/com/crimsonlibrary/app/AudioPlaybackService.kt` |
| Cloud provider contract and Drive adapter | `crimson/app/src/main/java/com/crimsonlibrary/app/storage/CloudStorageProvider.kt`, `GoogleDriveStorageProvider.kt` |
| Drive v3 transport | `crimson/app/src/main/java/com/crimsonlibrary/app/storage/GoogleDriveV3Gateway.kt` |
| Cloud manifest and temporary cloud payload cache | `crimson/app/src/main/java/com/crimsonlibrary/app/storage/CloudLibraryManifest.kt`, `CloudPayloadCache.kt` |
| Storage budget policy | `crimson/app/src/main/java/com/crimsonlibrary/app/storage/StorageBudgetPolicy.kt` |
| Google Books discovery | `crimson/app/src/main/java/com/crimsonlibrary/app/discovery/GoogleBooksClient.kt`, `GoogleBooksDiscoveryDialog.kt`, `DiscoveryEligibility.kt` |
| Library management and discovery notes | `docs/crimson/library-management-and-discovery.md` |
| Storage architecture and policy notes | `docs/crimson/storage-budget-and-cloud-architecture.md` |
| HTML Assignment 12 report (Arena / PR #7 branch) | `docs/crimson/assignment-12.md` |

The application is currently organized largely as a single Android app module. The source paths above are verified. Do not assume there are separate Gradle modules for each reader or a conventional version-catalog setup: `crimson/gradle/libs.versions.toml` was not present at the inspected path.

## 2. Technology stack

Versions below are taken from the checked-in Gradle files, not inferred from current upstream releases.

| Technology | Version / configuration | Responsibility |
|---|---|---|
| Android Gradle Plugin | 8.5.2 | Android build |
| Kotlin Android / KAPT | 1.9.22 | Application language and Room annotation processing |
| Compile SDK | 34 | Android compile target |
| Minimum SDK | 26 | Minimum supported Android API |
| Target SDK | 34 | Target Android API |
| Java bytecode | 17 | Java/Kotlin compatibility |
| Jetpack Compose | Compose BOM 2024.02.00 | UI toolkit |
| Material 3 | BOM-managed | UI components |
| Room | 2.6.1 | Local catalogue and reading state |
| Readium Kotlin Toolkit | 3.0.0 (streamer and navigator) | EPUB publication parsing and navigation |
| AndroidX Media3 | 1.3.1 (ExoPlayer and session) | Audiobook playback and media session |
| Jsoup | 1.17.2 | HTML parsing |
| Coil Compose | 2.6.0 | Image loading in Compose |
| Play Services Auth | 22.0.0 | Google account authorization |
| AndroidX Activity Compose | 1.8.2 | Activity/Compose integration |
| AndroidX Lifecycle | 2.6.2 | Lifecycle coroutine support |
| JUnit | 4.13.2 | JVM tests |
| kotlinx-coroutines-test | 1.7.3 | Coroutine tests |
| AndroidX test runner / JUnit extension | 1.5.2 / 1.1.5 | Instrumentation tests |
| UI Automator | 2.2.0 | Device UI journeys |

The app manifest declares Internet, foreground-service, media-playback foreground-service and notification permissions. The audio service is non-exported and declares the `mediaPlayback` foreground-service type. The manifest disables Android backup and cleartext traffic.

## 3. Local data model and database

### Database location and version

The database is created by `LibraryDatabase` in `LocalLibrary.kt`, using Room and the filename `crimson-library.db`. The inspected `crimson/library-lifecycle-design` branch declares Room schema **version 10** and `exportSchema = false`.

The migration chain is explicit:
- 1→2: inline migration in the database builder; adds `positionRevision` to books.
- 2→3: adds progress percentage and bookmarks.
- 3→4: adds EPUB scroll offset.
- 4→5: adds EPUB locator and bookmark locator.
- 5→6: adds series fields and collections/membership.
- 6→7: adds per-file listening positions.
- 7→8: adds ACTIVE/ARCHIVED/TRASHED lifecycle state and timestamps.
- 8→9: adds cloud-copy records.
- 9→10: adds ISBN, ASIN, publisher, publication date and language, plus ISBN/ASIN indexes.

All future Room schema changes must include a forward migration, migration tests, and updates to this document. Do not use destructive migration as a shortcut. Because schema export is disabled in the inspected configuration, do not refer to checked-in Room JSON snapshots unless that configuration is deliberately changed and the files are actually added.

### Entities

| Entity / table | Role and key relationships |
|---|---|
| `Book` / `books` | Catalogue identity and metadata: title, author, description, cover path, reading status/progress, last-opened/imported timestamps, EPUB position/locator, series/volume, lifecycle state/timestamps, ISBN, ASIN, publisher, publication date and language. |
| `BookFile` / `book_files` | One or more file records associated with a book: format, private relative path, byte count and SHA-256. Foreign key to Book; unique SHA-256 index. |
| `CloudCopy` / `cloud_copies` | Verified or unverified remote original reference: provider ID, provider object ID/key, display name, MIME type, size, checksum and update time. Foreign key to Book. |
| `Bookmark` / `bookmarks` | Per-book position, label, creation time and optional locator. Foreign key to Book. |
| `LibraryCollection` / `collections` | Named user collection; unique collection name. |
| `CollectionBook` / `collection_books` | Join table linking collections and books; composite primary key, cascading foreign keys. |
| `ListeningPosition` / `listening_positions` | Per-audio-file playback position, duration, speed, last-played time, completion and revision. Foreign key to BookFile. |

The current model is book/file centric. Listening state is keyed by audio file. Do not assume a unified Work/Edition model or independent progress across multiple editions of one work: the inspected assignment notes explicitly identify that as outstanding.

### DAO and transaction rules

`LibraryDao` is declared in `LocalLibrary.kt`. It owns catalogue queries and writes, lifecycle changes, collections, bookmarks, file records and listening checkpoints. Bulk lifecycle updates use SQL updates. Collection membership can be set for multiple books in a Room transaction. Book-plus-file and cloud-restoration insertion paths use transactions.

Archive and Trash are reversible catalogue states. These actions do not physically delete the original book payload, bookmarks, progress or collection membership. Permanent deletion and automatic Trash expiry are not established as implemented.

## 4. Import, local files and metadata

The ordinary local import path stores originals under app-private `filesDir/originals`; covers are under `filesDir/covers`. The Room database stores metadata and relative file paths. HTML bundle extraction and temporary reader/cloud payloads use app cache. Storage accounting includes originals, covers, database/WAL/SHM, cache and recovery material as implemented by the storage overview.

Import and file handling should preserve these invariants:
- Treat the selected Android document as a source, not as proof of a completed backup.
- Keep imported files in Crimson-owned private storage; resolve paths canonically and prevent traversal outside the intended root.
- Retain a checksum and byte count for file identity/integrity.
- Do not delete a source or local original merely because an upload was attempted.
- Clean incomplete staging and partial files safely, without deleting the last valid copy.
- Never infer full format compatibility from a catalogue format label.

Metadata behavior documented in the current implementation notes:
- EPUB reads package-document metadata, including identifiers and edition fields where available.
- Standalone HTML and TXT use bounded, best-effort extraction (2 MiB prefix).
- HTML recognizes common standard/Open Graph metadata, title/author/description and edition fields.
- TXT can use a short first non-empty line as a possible title and following text as description.
- DOCX reads core title/author properties; reader support is simplified rather than full Word fidelity.
- PDF first-page cover generation exists; embedded PDF title/author metadata extraction remains outstanding.
- MOBI/AZW3 metadata extraction remains outstanding.
- ISBN normalization/check-digit validation and ASIN normalization are implemented as catalogue rules, but extraction is not complete for every format.

Cover replacement is bounded: current notes specify an 8 MiB input limit, raster decoding, an 80-megapixel ceiling and downsampling to at most 1200×1800 before storing a Crimson-owned cover.

## 5. Reader and audiobook architecture

Reader code is in the Crimson app package. The verified reader engines and current limitations are not uniform:

| Format | Engine / current state | Important qualification |
|---|---|---|
| EPUB | Readium 3.0.0 via `ReadiumReaderActivity` | Progress and bookmarks are persisted. Complex EPUB layouts and exact image-only progression have known limits. |
| PDF | Android `PdfRenderer` | Page rendering/navigation/bookmarks exist. The Assignment 08J report describes button zoom using a bounded raster, not tiled high-resolution or pinch zoom. |
| DOCX | Local simplified Open XML text extraction/reader | Not full Word fidelity. Rich formatting, complex numbering, footnotes, tracked changes and other OOXML features are limited or unsupported. |
| MOBI | Assignment 09 report describes a limited legacy KF7 reader | Unencrypted PalmDOC/uncompressed text path only; KF8/AZW3, HUFF/CDIC and DRM are not supported. Verify the current source and focused tests before extending this claim. |
| AZW3 | Not established as supported | Do not claim support. |
| HTML/HTM | Assignment 12 partial implementation | Standalone HTML and ZIP-bundled HTML have separate paths. Shared controls include bookmarks, text sizing and light/dark/system appearance. ZIP resource isolation is implemented; sibling-resource import and navigation between HTML documents remain gaps in the report. |
| TXT | Bounded metadata extraction is documented | A complete polished TXT reader journey is not established by the evidence inspected for this document. |
| Audiobooks | Media3 ExoPlayer + MediaSessionService | Local playback and per-file listening checkpoints exist. Only WAV has end-to-end emulator playback evidence in the cited reports. Do not promise all candidate codecs or grouped multi-track book support. |

### Audio flow

`AudioPlaybackService` owns the ExoPlayer and MediaSession. The shelf/player UI and Android media notification interact with that service. Listening checkpoints are stored in `ListeningPosition` by `BookFile.id`; the service periodically checkpoints while playing and saves on relevant playback transitions and service destruction. The current service restoration path resolves a local audio file from `filesDir/originals`.

Known audio gaps from the project reports include codec diversity beyond WAV, multi-file/grouped audiobooks, embedded chapter navigation, sleep timer, API 33+ notification behavior and cloud-only audio playback. Cloud-first audiobook backup/restore is explicitly held until the grouped-track model is ready.

### HTML Assignment 12

The Arena-owned PR #7 branch contains `docs/crimson/assignment-12.md`, titled “HTML reader — partial”. That report is not present on the PR #9 base branch used for this documentation branch; consult it on `arena/a383a1e2-lantern` or PR #7. It records shared HTML bookmarks/text zoom/appearance controls, isolated per-book ZIP extraction and safety restrictions. It also records that standalone HTML sibling resources are not imported and links to other HTML documents are blocked. The report records a focused API 29 run for generated fixtures, including force-stop/relaunch bookmark restoration; that is not physical-device acceptance or general compatibility proof. Consult the report for exact run IDs and remaining cases.

## 6. Cloud storage and device-storage policy

### Product policy

- Default device-resident library payload budget: **200 MiB**.
- Protection threshold: **1 GiB**.
- Crossing 200 MiB requires explicit user confirmation.
- Projected payload at or above 1 GiB is blocked for the guarded import/restore/download paths.
- These values concern user library payload, not the installed APK/runtime footprint.

The policy is centralized in `StorageBudgetPolicy`. Do not bypass it in new import, restore, cache or offline-download paths. The architecture target is not to keep a full second library on the phone. Local files are for explicit offline use or bounded transient reading/cache needs.

Important implementation qualification: the PR #9 notes say the policy currently gates document-picker imports and explicit cloud restore; reader cache, audio downloads and every storage path are not yet fully integrated. Do not claim the entire app has a universal 1 GiB enforcement layer until that work and tests are complete.

### Provider boundary and Google Drive

The provider-neutral contract is `CloudStorageProvider`. The first provider is `GoogleDriveStorageProvider`, backed by `GoogleDriveV3Gateway`. Google Drive is the approved first provider; a second provider is deferred.

The inspected Drive gateway uses Drive v3 HTTP, the narrow `drive.file` scope, a Crimson-owned folder and appProperties for stable Crimson object metadata. Uploads use resumable chunks (8 MiB in the gateway), compare local and remote size, and stream/re-hash remote bytes with SHA-256 before marking the object verified. The access token is supplied by the authorization layer and is not persisted by the gateway. Upload-session URI recovery state is kept in app-private preferences.

Room `CloudCopy` records provider identity, remote object identity/key, size, checksum and verification state. Cloud manifests are separate JSON objects rather than embedded book payloads.

### Manifest

`CloudLibraryManifest` is a versioned portable catalogue record. Current schema version is 2; parser compatibility includes version 1. It can represent:
- Book/file identity and remote original key, checksum, size, display name, MIME type and format.
- Title, author, description, language and identifiers.
- ISBN, ASIN, publisher and publication date.
- Optional cover object key/checksum.
- Series and series number.
- Collections, bookmarks, reading progress and listening progress.
- Update timestamp.

Manifest validation checks schema version, required identity fields, checksum shape, size, cover key/checksum pairing and remote-object identity/size/checksum/format consistency.

### Cloud import, restore, cloud-only open and offload

The current PR #9 documentation/code describes:
- A separate cloud-first document-picker path that stages a seekable temporary file, uploads and verifies the remote original, uploads/verifies a manifest and optional cover, then creates a cloud-only catalogue entry.
- Explicit restore downloads the original, verifies size and SHA-256, applies storage-budget gates and inserts local book/file/cloud-copy state transactionally.
- Cloud-only document open resolves a checksum-verified temporary full-file cache under app cache; this is not true range-based streaming.
- Safe local-copy offload requires a verified remote original and a separately uploaded/verified latest manifest before the local original can be deleted. The local original must be rechecked before deletion.
- Audio cloud-first import/offload/restore is not yet supported as a grouped audiobook lifecycle.

No live authorized Google Drive end-to-end acceptance is recorded in the inspected PR description. Drive account authorization, upload, discovery, restore, cloud-only opening, offload and second-device recovery must be exercised before describing the provider as production-validated. True remote range streaming, durable transfer queue/retry UI, cache eviction policy and explicit offline pin/unpin controls remain outstanding in the storage design notes.

## 7. Library catalogue and Reading Nook

Catalogue search/filter/sort is local and designed to work offline. Current documented search fields include title, author, description, series, format, ISBN, ASIN, publisher, publication date and language. Filters include format, reading state and collection. Sorts include import date, last opened, title, author, series/volume, progress, publisher and language.

Duplicate candidates are advisory. Validated ISBN/ASIN matches take priority. Title/author matching is a fallback only when neither record has a valid edition identifier. Crimson must not merge, overwrite or delete candidates automatically. The current documentation identifies a detailed duplicate-review screen with exact evidence as remaining work.

Collections are named local groups over book IDs. They do not copy or move original files. Bulk archive/restore/trash and collection assignment/removal use Room bulk updates/transactions.

Reading Nook uses the public Google Books volumes API. It is subject/genre-based discovery, not personalized recommendations. It targets up to 12 eligible visible results where enough are available. Saved wishlist items and dismissed IDs are stored locally and remain distinct from owned catalogue books. Online and cached/offline candidates use shared eligibility filtering to exclude owned titles, saved items and dismissed items, and to collapse duplicate Google Books volume IDs. Google Books preview links are not download entitlements.

## 8. Branch and pull-request discipline

As inspected on 2026-12-05:

| Workstream | Branch / PR | State and ownership |
|---|---|---|
| Reader, HTML and audiobook foundation | `arena/a383a1e2-lantern`, PR #7 | Open and draft. Arena-owned. Assignment 12 is partial. Do not merge while its acceptance work remains open. |
| Library lifecycle, cloud and discovery | `crimson/library-lifecycle-design`, PR #9 | Open and draft. Separate from PR #7 and stacked on the Arena branch. Do not merge or rewrite its base casually. |
| This architecture document | `docs/crimson-architecture` | Documentation-only branch created from the PR #9 branch head. It does not modify either workstream branch. |

Keep PR #7 and PR #9 separate and open/draft. Do not merge either without the user's explicit approval and the required acceptance work. Do not edit Lore. Avoid concurrent edits to shared files such as `MainActivity.kt` and `LocalLibrary.kt`; coordinate branch ownership before asking another agent to modify them.

The intended eventual integration order, only after the relevant work is complete and approved, is to finish and integrate the reader foundation first, then rebase/validate the library lifecycle work on the resulting mainline. This document branch is not an instruction to merge anything.

## 9. Known gaps, evidence discipline and next work

### Confirmed gaps / not yet proven
- Assignment 12 HTML work is explicitly partial; sibling-resource import, cross-document HTML navigation and remaining security/font/selection cases require completion or verification.
- Overall offline acceptance remains **FAIL** in the reader reports. API 29 emulator fixture tests do not establish physical-device or broad real-world compatibility.
- EPUB locator/progress and audiobook restoration have had intermittent historical test failures; later passing runs do not prove the root causes are eliminated.
- Audio playback evidence is limited to WAV; other codecs and grouped audiobook behavior are unverified.
- AZW3 reader support is not established.
- PDF zoom is bounded raster scaling; high magnification can soften. Pinch zoom and tiled rendering are not established.
- DOCX is simplified, not a complete Word renderer.
- PDF/MOBI/AZW3 edition metadata extraction remains incomplete.
- Duplicate review detail view remains outstanding.
- Live Google Drive account journey and second-device recovery are not established.
- Durable transfer queue/retry UI, range-based cloud streaming, explicit offline pin/unpin, universal storage-budget enforcement and cloud audiobook support remain outstanding.
- Work/Edition grouping is not established in the current Room model.

### Evidence rules for future contributors
Every implementation claim should be classified as one of:
1. **Implemented:** source code exists.
2. **Unit-tested:** named JVM test covers the behavior.
3. **Instrumented:** named emulator/device test exercised it.
4. **Manually verified:** a person completed the scenario on a named physical device/account.
5. **Unverified / planned:** no adequate evidence yet.

A successful compile is not a successful user journey. A generated fixture is not broad file-format compatibility. An emulator is not a physical-device test. A remote upload request is not a verified backup. Do not upgrade a claim's status without the matching test run, artifact or manual evidence.

### Safe next independent work
1. Finish Assignment 12 on the Arena-owned PR #7 branch without touching PR #9 or Lore.
2. Keep expanding library management/discovery and edition metadata on PR #9, but coordinate shared-file changes and keep schema work migration-tested.
3. Add explicit duplicate-review detail and finish catalogue/Reading Nook emulator acceptance.
4. Complete Drive live-account acceptance and storage lifecycle tests before promising cloud-first reliability.
5. Reconcile older `known-issues.md` entries with newer assignment reports. The current known-issues file contains stale statements (for example, older DOCX/MOBI/HTML status); update it only after inspecting the corresponding current code and evidence.

## 10. Source-of-truth documents

- `docs/crimson/storage-budget-and-cloud-architecture.md`: product storage targets and desired cloud-first lifecycle.
- `docs/crimson/library-management-and-discovery.md`: current catalogue, metadata, duplicate, collection and Reading Nook behavior plus remaining work.
- `docs/crimson/assignment-12.md` on `arena/a383a1e2-lantern` (PR #7): partial HTML implementation and focused verification evidence.
- `docs/crimson/assignment-08j.md`: PDF zoom and simplified DOCX reader evidence/limitations.
- `docs/crimson/known-issues.md`: historical issue register; some entries are older than newer assignment reports and must be reconciled before treating them as current truth.

When this document conflicts with source code, the current source and its tests take precedence. When source code exists without a passing focused test, describe the behavior as implemented but unverified. Update this document when the tech stack, schema, storage lifecycle, branch topology or reader engines materially change.
