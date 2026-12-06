# BookFusion Android 2.25.1: static research, preliminary

**Status: incomplete investigation, not an implementation directive.** See the [Phase 2 recovery](phase-2-architecture.md), [decompiler error audit](decompiler-error-audit.md), and [index/migration inventory](database-indexes-migrations.md) for newer evidence, including the recovered Radaee connection and worker paths. This is static evidence from one user-supplied APK, not a device run, a server audit, or a complete recovery of behavior. Do not infer absence from a missing match. No DRM, authentication, or server protections were bypassed. No proprietary source is included in this dossier.

## Provenance and method

The unchanged original is `BookFusion+-+EPUB+&+PDF+Reader_2.25.1_APKPure.apk`, 44,387,325 bytes, SHA-256 `0f3b47d4be3c882c9c91637025441fb264e64e764eec4c9c54647b9cd2b0b275` (matches Drive metadata). ZIP inventory: 2,376 entries, four DEX files, 35 asset files and 30 native files in two ABIs. See [inventory](inventory.md) for every DEX, native file, asset, and discovered dependency metadata entry. Inventory of dependency metadata is not a complete resolved dependency graph; obfuscation and bundling prevent that claim. **Confidence: high**, evidence: APK ZIP directory and local SHA-256.

APKTool 2.4.1 decoded resources/manifest without a reported fatal error; its manifest contains dummy resource identifiers, so resource labels and referenced policy values require independent verification. JADX 1.1.0 finished with **388 errors**, despite process exit 0; many classes are obfuscated under `o`, and some methods are emitted as instruction dumps. Decompilation is materially incomplete; a recent JADX and targeted DEX inspection are needed. Evidence paths below are APK entry paths or paths relative to the JADX `sources/` output, not committed source files. **Confidence: high** for tool output; conclusions based on individual incomplete methods are marked lower.

Manifest package `com.bookfusion.android.reader`, version 2.25.1/code 225011, minSdk 26, target/compile SDK reported 37. Evidence: decoded `AndroidManifest.xml`, `apktool.yml`. **High** for decoded values, subject to old-tool compatibility. App declares network, boot, notification and data-sync/media-playback foreground-service permissions; manifest also declares `usesCleartextTraffic=true`, but effective per-domain policy and runtime traffic are unverified. **High** for declarations, not actual network behavior.

## Architecture and database

Evidence: `com/bookfusion/reader/data/local/AppDatabase_Impl.java` is a generated Room database implementation with 28 identifiable application table creation strings. [Database inventory](database-inventory.md) lists visible columns and foreign keys. There are also three separate SQL assets (`assets/sql/{bookmark,highlight,paging}.ddl`); their active use and relationship to Room are **unknown**. Room entity and foreign-key declarations are high-confidence static facts; DAO operations, migrations, indices and runtime use have not been exhaustively traced. Presence of fields named `syncStatus`, `digest`, `pendingUpload`, `state`, `since`, or `updatedAt` does not prove a specific protocol, integrity algorithm, retry policy or conflict rule.

```mermaid
erDiagram
  users ||--o{ books : "userId FK"
  books ||--o| books_positions : "bookId FK"
  books ||--o{ books_highlights : "bookId FK"
  books ||--o{ books_bookmarks : "bookId FK"
  books ||--o{ bookshelves_books : "bookId FK"
  bookshelves ||--o{ bookshelves_books : "bookshelfId FK"
  books ||--o{ series_books : "bookId FK"
  series ||--o{ series_books : "seriesId FK"
  books ||--o{ books_authors_ref : "bookId FK"
  books_authors ||--o{ books_authors_ref : "bookAuthorId FK"
```

Diagram shows a subset of explicit generated foreign keys; cardinality is conceptual and must not be read as a full schema/unique-constraint audit. Evidence: `AppDatabase_Impl.java`; **high** for declared links, **medium** for displayed cardinalities. `books_positions` includes chapter index, chapter position, percentage, offset, CFI, media-overlay reference, timestamp and sync status. `books_highlights` includes offsets, context, coordinates, quote, comment and sync status. `books_bookmarks` includes chapter, position and CFI. `bookshelves`, `series`, join tables, reader settings, uploads and web snapshot tables are present. **High** for schema; persistence and synchronization semantics require tracing.

```mermaid
flowchart LR
  UI[Activities / bookshelf] --> DB[Room AppDatabase]
  UI --> Reader[Reader WebView and JS]
  Reader --> Bridge[BookFusionAppBridge]
  Bridge --> Native[Native reader callbacks]
  DB --- Workers[Upload / download workers]
  Workers -. unverified protocol .-> Cloud[Remote services]
  Reader -. unverified integration .-> PDF[Native PDF library]
```

Evidence: decoded manifest, `o/zzzj.java`, `AppDatabase_Impl.java`, named worker classes and ZIP library names. **High** for component presence/bridge registration; **low** for dotted connections, which are hypotheses only. `librdpdf.so` is a filename, not proof of a particular vendor, PDF engine features or call path.

## EPUB reader and bridge

`o/zzzj.java` registers `BookFusionAppBridge` on a WebView and removes it on cleanup; exposed callbacks include content/link/image clicks, selection changes, highlight clicks, animation frames, math rendering, font failure and error reporting. Calls post several events to the WebView's handler. `o/getRepeatCount.java` issues `evaluateJavascript` calls. Evidence: those decompiled files; **high** for directly visible interface and calls, **medium** for lifecycle completeness because of decompilation errors.

`assets/scripts/cfi.js` wraps FuturePress CFI operations, converting between CFI, DOM ranges/rectangles, offsets and positions; comments and code account for RTL page edges and hidden content. `assets/scripts/highlights.js` draws marks in a separate rectangle layer rather than mutating chapter text, and sends selection/highlight events to the bridge. `assets/scripts/audio.js` locates media-overlay-associated DOM elements, with an EPUB media-overlay active class. Evidence: the named assets; **high** for shipped code behavior, **medium** for actual runtime execution and end-to-end persistence. `fixed.js`, font, search, transformation and tap-handler assets are present; exact loading order, pagination, chapter navigation, restoration arbitration, PDF annotation flow and trust boundaries remain to be traced. No claim that CFI alone solves restore races.

```mermaid
flowchart TD
  Chapter[EPUB chapter DOM] --> CFI[CFI and offset utilities]
  Chapter --> Selection[Selection and overlay rectangles]
  Selection -->|JSON callback| Bridge[Android JS bridge]
  Native[Native reader] -->|evaluateJavascript| CFI
  Native -->|evaluateJavascript| Selection
  Bridge -. persistence path unverified .-> Room[Room positions and highlights]
```

## Audio, imports, storage and synchronization

`com/bookfusion/autoread/AutoReadPlaybackService.java` and `assets/scripts/audio.js` exist; the manifest declares the former as an exported media-playback foreground service. Reader settings include audio rate, sleep mode, media-overlay autoplay and TTS mode. These support an AutoRead/TTS and EPUB-overlay investigation, but **do not establish standalone audiobook ingestion, chapter queues, playback codecs, or how TTS and overlays interact**. Evidence: named files, manifest and generated Room schema; **high** for presence, **unknown** for unsupported/implemented standalone features.

`BookUploadWorker`, `DownloadWorker`, `WebSnapshotUploadWorker` and `WebSnapshotDownloadWorker` exist; `BookUploadWorker` extends `CoroutineWorker` and imports notification classes. Manifest includes WorkManager's system job service. Room has upload and web snapshot records. Evidence: worker files, manifest, schema; **high** for components, **unknown** for execution order, constraints, resume, checksum validation, retry/backoff, recovery, data deletion, offline consistency, conflict resolution, or progress synchronization. No server requests or login were attempted. Upload keys and local paths are sensitive; do not log them.

```mermaid
flowchart LR
  Input[Imported content] -. unverified processing .-> Local[Local files / Room]
  Local -. worker association unverified .-> Queue[Named upload/download workers]
  Queue -. protocol, retry, integrity unknown .-> Server[Remote service]
  Local -. restore and conflict rules unknown .-> Reader[Reader]
```

The arrows are questions to investigate, not verified data flow. Authentication component `AppAccountAuthenticatorService` is declared in the manifest; Google/Facebook sign-in components and libraries are bundled. **High** for manifest/package presence; login, token storage and server identity behavior are unknown. There is no basis for claiming cloud reliability, queue guarantees, or DRM behavior from static names.

## Dependency observations

Bundled package/manifest evidence indicates AndroidX WorkManager, Room-generated code, Media3 components, Google Play services, Firebase, Facebook, Zendesk, OkHttp and FuturePress CFI assets. Names do not prove all are used in production or provide complete versions/licenses. APK root properties report Billing 9.1.0, Firebase Analytics 24.0.0, Play Services Auth 21.1.1, and app-update 2.1.0; **high** for property contents, not proof of runtime versions after shading. Native filenames and all metadata paths are listed in [inventory](inventory.md). Licensing and version validation remain outstanding.

## Crimson comparison and decisions

Classification describes current committed Crimson, not a claim that BookFusion behavior is fully established. Evidence: Crimson `LocalLibrary.kt`, `ReadiumReaderActivity.kt`, `ReadiumTextLocator.kt`, `PdfReader.kt`, `AudioPlaybackService.kt`, `HtmlReader.kt`, `HtmlBundleReader.kt`, `StorageInventory.kt`, and the prior research dossier; assess against Git HEAD rather than unrelated local edits. **Medium** confidence overall; features need product and device verification.

| Capability | Crimson classification | Evidence and limitation |
|---|---|---|
| EPUB rendering and location | Implemented differently, potentially better to retain | Readium navigator/locators; intermittent historical restore assertion not root-caused. BookFusion CFI assets do not justify replacing Readium. |
| PDF | Incomplete comparison | Platform PDF exists; BookFusion native library name alone does not establish annotation or rendering parity. |
| Standalone audio | Implemented differently | Media3 service and grouped audio; BookFusion standalone path unverified. Preserve Media3. |
| EPUB media overlays / AutoRead | Incomplete / unknown | BookFusion assets and settings evidence; Crimson end-to-end overlay parity not established. |
| Local library and shelves | Incomplete | Room books/files/collections exist; BookFusion shelf/series schema exists; behavioral parity unverified. |
| Highlights and bookmarks | Incomplete comparison | BookFusion schema and JS selection layer visible; audit Crimson persistence and PDF support before classification as missing. |
| Cloud sync and offline conflict recovery | Missing or incomplete | Crimson Drive-first sync remains design work; BookFusion protocol and guarantees unknown. Coordinate lifecycle design with PR #9. |
| Storage budget | Incomplete | Crimson inventory is read-only, not an aggregate reservation/enforcement mechanism; BookFusion storage limits unknown. |
| Search, authentication, notifications | Incomplete comparison | BookFusion libraries/components exist; runtime feature and security behavior not yet mapped. |
| DOCX / MOBI | Implemented differently, limited | Crimson has bounded subsets, not full format support; APK gives no evidence of equivalent native rendering. |

Nothing is presently evidenced as worth replacing. No migration, dependency adoption, code copying or rewrite is authorized by this report.

## Prioritized follow-up assignments

1. **P0 evidence quality:** rerun with current JADX/APKTool, independently inspect DEX for failed methods, retain error logs, establish completeness and capture resource policy; do not publish decompiled source. Verify FK/cardinality and inventory migrations, DAO queries and schema versions.
2. **P0 reliability:** reproduce and fix Crimson's existing EPUB restore failure without weakening assertions; device/emulator tests for CFI, reflow, RTL and highlight anchors. BookFusion comments are test ideas, not proof of its production reliability.
3. **P1 trace:** map BookFusion reader JS injection, chapter navigation, preference changes, selection-to-database, PDF annotations and audio service call paths. Separate standalone audiobook, TTS and EPUB overlay paths with positive evidence.
4. **P1 sync and storage:** trace worker state transitions, integrity, retry, cleanup and conflict behavior statically; where unknowable mark unknown, do not probe protected services. Design Crimson Drive-first queues and storage reservations with PR #9 coordination and no deletion of unuploaded originals.
5. **P2 product/security:** compare shelves, series, search, sign-in and notifications using permitted hands-on tests, assess WebView isolation and native dependencies, and complete license/size/version audit. Never assume bundled library is a supported feature.

No application code was changed or tests run for this static research. No physical-device evidence is claimed.
