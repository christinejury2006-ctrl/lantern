# Phase 2: architecture recovery and remaining gaps

**Status: in progress; completion criteria not yet met.** [Newer path recovery](path-recovery-and-adaptation.md) narrows several unknowns below, including a position comparator, highlight pagination and an external-download path; it does not establish complete end-to-end behavior. Static examination only: the APK was neither installed nor executed, and no protected service was contacted. Decompiled code, logs and DEX extraction remain under excluded `.cache/` and are not part of this dossier. Evidence identifiers below refer to paths in the APK or JADX output. `o` names are obfuscated and should not be read as meaningful class names. **High** means a directly visible declaration or instruction; **medium** means a limited local control-flow interpretation; **unknown** means the requested end-to-end behavior was not established.

## Decompiler recovery

[JADX error audit](decompiler-error-audit.md) records every identifiable baseline error-bearing saved file and each failed class save, with package, error type and a conservative importance label. The old JADX counter reports 388 errors, but it does not expose a complete per-error ledger: the 176 inline annotations and 10 failed class-save messages cannot be mapped one-to-one to those 388. It would be false to claim all 388 individually categorized. The alternative `--no-inline-anonymous --no-debug-info` run reported 125 errors and recovered paths for the ten failed-save classes. This is a meaningful improvement, not proof of correct decompilation. **High**, based on captured logs and saved outputs. Hundreds of additional warning/instruction-dump methods are outside those error counts.

Androguard 4.1.3 read the original DEX without executing the APK. Its instructions independently confirm the OkHttp execute/success and `FileOutputStream(File)` operations in `classes2.dex` `DownloadWorker$asBinder.invokeSuspend`, and two position SELECT strings in `classes3.dex` `o.zzbq` (JADX alias `o/C0251zzbq.java`). **High** for those instructions, not complete control flow. The complete audit of the remaining failures and independent verification of critical coroutine paths remain outstanding.

## Database and repositories

The Room builder in `o/zzia.java` creates `bookfusion_reader.db`, injects `AppDatabase` and registers the migration array returned by `o/zzaeh.java`; generated `AppDatabase_Impl.java` declares version 110. **High** for declarations. [Database inventory](database-inventory.md) enumerates 28 visible application tables, columns and foreign keys; [indexes and migrations](database-indexes-migrations.md) inventories index declarations and statically detected registered migration classes/version pairs. Migrations must not be treated as tested: obfuscated names, unresolved constructors, and conditional code limit coverage. The builder flags have not been confidently interpreted as a destructive-fallback policy.

| DAO role | Evidence in alternate JADX | Observed operations / limits | Confidence |
|---|---|---|---|
| Position DAO | `o/C0177zzbn.java`, generated `o/C0251zzbq.java`, `AppDatabase_Impl.java` | Insert-or-replace and update position by book ID; queries by ID or book path join `books`. The two selected projections include CFI and sync status but omit `mediaOverlayRefId`, despite the insert/update containing it. Other query paths may differ. | High for SQL and DEX-confirmed SELECT strings; no general restoration claim |
| Highlight DAO | `o/zbad.java` | Insert-replace, insert-ignore, update; reads and deletion keyed by user/external ID; status-oriented queries. | High for SQL; synchronization ordering unknown |
| Highlight sync / deletion records | `o/removeAll.java` | Reads per-book `since`, writes sync timestamp, records and queries deleted external IDs. | High for SQL; no claim about tombstone expiry or conflict handling |
| Bookmarks | `o/CreateCredentialResponse.java` | Insert-replace/update, select per book or status, delete by ID; joins books for some status-based selection. | High for SQL; no confirmed server sequence |
| Shelf membership | `o/ClearCreationOptionsResponse.java` | Insert-replace, read and delete by shelf/book; membership carries status. | High |
| Series membership | `o/zzfp.java` | Insert-replace/update/delete; association includes order `indexx` and status. | High |
| Upload records | `o/C0257zzce.java` | Insert of book ID, creation token, upload key, filename, state and status; conditional update of upload key checks for corresponding book. | High for SQL; state-machine semantics incomplete |

Repository-like `o/zzajd.java` receives `AppDatabase`, the positions DAO, highlight/bookmark-related DAO interfaces and `o/zzaN`; `o/zzfa.java` injects the database, multiple DAO interfaces and OkHttp into `BookUploadWorker`. **High** for constructor wiring; **medium** for calling `zzajd` a repository-like coordinator rather than a recovered original name. In `o/zzajd.java` near `onDestroy.Keep`, a book with a non-null field follows `read(book)` and converts returned `zzaeq` to `BookPosition`; another nearby method converts `BookPosition` to a network-model object and invokes `zzaN`. **Medium** for these local paths; this is not enough to establish when a reader calls them, conflict selection, or that the same record necessarily traveled end-to-end.

```mermaid
erDiagram
  users ||--o{ books : "userId FK"
  books ||--o| books_positions : "bookId PK/FK"
  books ||--o{ books_highlights : "bookId FK"
  books ||--o| books_highlights_sync : "bookId PK/FK"
  books ||--o{ books_highlights_deleted : "bookId FK"
  books ||--o{ books_bookmarks : "bookId FK"
  books ||--o{ bookshelves_books : "bookId FK"
  bookshelves ||--o{ bookshelves_books : "bookshelfId FK"
  books ||--o{ series_books : "bookId FK"
  series ||--o{ series_books : "seriesId FK"
  books ||--o{ books_authors_ref : "bookId FK"
  books_authors ||--o{ books_authors_ref : "author FK"
  books ||--o| book_settings : "bookId unique FK"
```

Evidence: generated CREATE TABLE/INDEX statements and [database inventory](database-inventory.md). **High** for drawn foreign keys and unique book positions/settings; **medium** for conceptual cardinality elsewhere. Diagram is not exhaustive; omitted tables do not imply no relationships. SQLite unique constraints with nullable columns do not necessarily prevent multiple NULL-containing rows.

## Components and communication

```mermaid
flowchart TD
  Activity[BookFusion activities] -->|declared / instantiated entry points| App[Application layer]
  App -->|DI builder: zzia| DB[Room AppDatabase v110]
  Coordinator[zzajd coordinator] -->|constructor dependency| DB
  Coordinator -->|constructor dependency| API[zzaN API facade]
  DB -->|generated implementations| DAO[Positions / highlights / bookmarks / shelves / uploads DAOs]
  Factory[zzfa worker factory] -->|injects DB, DAOs, OkHttp| Upload[BookUploadWorker]
  Upload -->|multipart POST from file| Net[OkHttp]
  Download[DownloadWorker] -->|HTTP response stream| File[Destination file]
  Download -->|request| Net
  WebView[Reader WebView zzzj] -->|BookFusionAppBridge callbacks| Native[Reader native callbacks]
  Native -->|evaluateJavascript via getRepeatCount| JS[EPUB CFI / selection / overlays JS]
  JS -->|bridge selection / highlight events| WebView
  App -->|loads rdpdf| PDF[Radaee PDF native library]
  Highlight[insetDrawable highlight renderer] -->|Document.GetPage| PDF
  Audio[AutoReadPlaybackService] -. reader / queue relationship not traced .-> App
  Native -. position / annotation write path not traced .-> Coordinator
  Net -. server behavior unobserved .-> Cloud[Remote service]
```

Solid arrows describe the local evidence stated on or next to each edge, not a verified user journey; dashed connections remain unresolved. `o/zzzj.java`, `o/getRepeatCount.java` and `assets/scripts/{cfi,highlights,audio}.js` establish the JS bridge described in the original [architecture report](architecture.md). `com/bookfusion/android/reader/activities/BookFusionApplication_.java` and `com/radaee/pdf/Global.java` load `rdpdf`; `o/insetDrawable.java` obtains a Radaee `Document` page using a highlight's chapter index and uses highlight coordinates in bitmap work. **High** for these calls, **medium** for interpreting this as a PDF-highlight rendering path; full PDF annotation editing/saving and SDK licensing are unverified. This is stronger evidence than a library filename alone.

AutoRead service and overlay-related JS/settings remain separately evidenced; **unknown** whether standalone audiobook files have a separate service, queue, supported codecs or restoration path. Do not conflate TTS, EPUB synchronized media overlays and standalone audiobooks.

## Storage, network and synchronization traces

### Upload

1. `o/zzfa.java` selects `BookUploadWorker` by class name and constructs it with OkHttp, `AppDatabase` and DAO/API dependencies. **High** for wiring.
2. In `BookUploadWorker.MediaBrowserCompatItemReceiver.invokeSuspend`, a file is constructed from a provided path, its length obtained, and an OkHttp multipart form is built with supplied form fields plus an octet-stream file part. A provided URL is POSTed and non-success response becomes an `IOException`. Upload byte-progress machinery is present. **Medium**, based on JADX instruction dump (`BookUploadWorker.java`, approximately lines 838–1000); sequencing remains subject to bytecode verification.
3. `book_uploads` has durable-looking state and `o/C0257zzce.java` has conditional SQL updates. The worker's error handling has messages for book deletion during upload and rejected/ended upload; **medium** for locally visible branches, **unknown** for transactional boundaries, resumable upload, cleanup and retry policy. Do not assume this multipart POST represents every upload route.

### Download and failed operations

`DownloadWorker.Keep.invokeSuspend` reads worker input including URL/title/remote-size and constructs a destination file. `DownloadWorker.asBinder.invokeSuspend` makes parent directories, builds an OkHttp request, executes it, checks success, opens a `FileOutputStream` on that destination and copies the response stream in 8 KiB buffers. Non-success HTTP becomes an `IOException`; DEX independently confirms request, success check and file-output constructor. **High** for confirmed instructions, **medium** for reconstructed full flow. The one-argument file-output constructor is visible; the larger system could pass a staging path or wrap behavior elsewhere, so atomic promotion and partial-file cleanup are **unknown**.

The same worker's `Keep.invokeSuspend` checks `IOException`, classifies the branch as network error, and if the worker attempt field is less than 3 returns `o.AttributionIdentifiers.f.Keep`, whose class identifies itself as WorkManager `Result.Retry`; otherwise it builds a failure result. **Medium** because this is an instruction dump plus class cross-reference. `SocketTimeoutException` is a subclass of `IOException`, so the earlier check captures it; both paths classify network error in this fragment. The scheduler's backoff, caller retry, HTTP-specific policy and whether attempt numbering starts at zero are not established. This does not prove all failures or other workers retry identically.

### Progress, annotations, offline opening and import

- **Progress persistence:** the position DAO has replacement/update writes and reads by book ID/path; position model contains chapter, percentage, offset, CFI, media overlay reference and timestamp. **High** for SQL/model. A `zzajd` conversion and API-facade call are visible, but local write → scheduling → server acknowledgement → another device's restoration is **unknown**.
- **Bookmarks and highlights:** generated DAOs support local state and status-based queries; highlight-sync DAO tracks per-book `since`/`syncedAt` and deleted external IDs. **High** for local primitives. Network request order, retry, conflict policy and offline replay remain **unknown**. Name `since` is not proof of a server cursor contract.
- **Offline opening:** positions can be selected by `books.path`; download writes to a provided file. **High** for those separate facts. The UI-to-local-file reader open chain, availability checks and missing/corrupt file recovery are **not yet traced**.
- **Import:** `ExternalContentActivity` is declared and upload worker accepts a file path. **High** for components only. Intent handling, validation, copying, content hashing and how imported data becomes a book/upload record remain **unknown**; no arrow between them is claimed.

```mermaid
flowchart LR
  Pick[External content activity] -. import path unknown .-> File[Local file]
  File -->|observed within upload worker| Multipart[Multipart POST]
  HTTP[HTTP response] -->|observed download worker| Dest[Provided destination file]
  Book[Book ID / path] -->|observed position DAO query| Position[Position row]
  Position -. reader restoration and conflict choice unknown .-> Reader[Reader]
  Marks[Bookmark/highlight DAOs] -->|observed local SQL| SyncRows[status / since / deleted rows]
  SyncRows -. actual server sync unknown .-> Remote[Remote]
```

## Crimson-specific assessment

See [Crimson adaptation assessment](crimson-adaptation-assessment.md) for source-pinned feature comparisons, independently implementable design ideas, acceptance tests and outstanding evidence. Additional evidence: `o/LoginButtonExternalSyntheticLambda1.java` constructs book download work with a 10-second exponential backoff setting; this is a scheduling observation, not proof of end-to-end recovery or a recommended Crimson policy. `ExternalContentActivity.java` dispatches `content`/`file` separately from `http`/`https`; the subsequent import path is not established. **High** for visible scheduler code, **medium** for the activity's partially decompiled control flow.

## Remaining work and completion gate

1. Obtain a current decompiler or instrument the existing JADX error collector offline to export all 388 internal error events with class/pass; map each event to the alternative run and prioritize first-party/obfuscated call paths. Current ledger is **not complete**.
2. Independently inspect DEX for upload, retry, `zzajd` progress and annotation coroutines, and establish caller/callee paths from reader events to DAO writes and API calls. Recover complete registered migration version pairs, indices and validation behavior.
3. Trace `ExternalContentActivity` to file storage/records and trace offline open, missing file recovery, download cleanup and integrity. Identify actual request scheduling and state transitions without accessing protected services.
4. Establish PDF open/annotation persistence and distinguish standalone audiobook, overlay and TTS end-to-end. Investigate JS origin/isolation and bridge lifecycle. Validate dependency versions and license implications separately.

Until these gaps are closed, the database, application and synchronization architecture are **partially recovered**, not evidence-backed end-to-end in the sense required for phase completion. No application code, Lore, PR status, or existing inventory was changed.
