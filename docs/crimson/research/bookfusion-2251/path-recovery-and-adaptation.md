# Recovered paths: progress, highlights, external downloads and audio

**Status: partial static recovery, not phase completion.** This report extends and supersedes uncertainty in the earlier [Phase 2 report](phase-2-architecture.md) where it establishes a narrower positive finding. Evidence is the user's BookFusion Android 2.25.1 APK (SHA-256 `0f3b47d4be3c882c9c91637025441fb264e64e764eec4c9c54647b9cd2b0b275`); no installation, execution, login, backend request or DRM bypass occurred. Decompiled source and raw instruction dumps are not committed. Paths below refer to JADX alternative output or APK assets. **High** means directly observed source/DEX instructions; **medium** means a partial control-flow reconstruction from an instruction dump; **unknown** means no conclusion. `o` names are obfuscated and misleading as semantic names.

## 1. Reading position: a concrete reconciliation path

### Observed structure

- The reader coordinator `o/zztp.java` creates a `BookPosition` from reader position fields, compares it to a prior position and, on change, calls `o/PackageManagerWrapper.Keep(book, position)` (`zztp.java` around 1260–1290). The wrapper is an obfuscated class, not evidence of Android's package manager. The complete subsequent route and timing have not yet been proven. **Confidence: high** for the visible direct call; **unknown** for scheduling and durable-write completion.
- `o/zztp.java`, method `f(o.zznq)`, constructs reader position state from a `BookPosition` including chapter, within-chapter position, percentage, offset, media-overlay reference and CFI; updates observable state. **Medium**, recovered instruction dump around 4200–4280; this shows a state handoff, not proof that a specific viewport rendered the position.
- `o/zzaeq.java` converts a `BookPosition` to a Room position entity and supplies `System.currentTimeMillis()` when constructing it. Androguard independently confirmed that call in `classes2.dex` `Lo/zzaeq$asInterface;->Keep(BookPosition)`. **High** for that conversion call; **unknown** whether all position paths use it or whether remote timestamps are preserved elsewhere.
- `o/zzajd.java` static `Keep(zzajd, zzaej, BookPosition, zzjz, ...)` converts the position, assigns the book ID and requested status, and calls positions DAO `C0177zzbn.asBinder`; its generated implementation `o/C0251zzbq.java` has insert-or-replace SQL. **High** for direct code and SQL. The status mapping and every upstream caller have not been exhausted.

### Comparison and synchronization

`o/LoginBehavior.java` defines a two-position selection function. Its JADX instruction dump and independent Androguard instructions from `classes2.dex` establish: if one input is null choose the other; if timestamps differ choose the later `updatedAt`; if equal, compare percentages with null/NaN treated as zero, choose the larger, and choose the first on a tie. **High** for this helper's local behavior, not for all application conflict resolution or server behavior.

`o/zzajd.java` `e1(zzaeu, ...)` around 25170–25390 contains a path that obtains a position through `f(remoteBookNumber, readerType, ...)`, compares it with a local-derived position using that helper, and either writes the chosen remote-derived value as `SUCCESS` or calls an API-facade method with the local-derived position then writes a `SUCCESS` status. **Medium**, because coroutine control flow is present only as a partially reconstructed dump. `f(long,int,...)` around 26857 calls the declared `zzahn` reading-position API and maps a 404 exception to null; other failures are rethrown. `zzahn.java` contains separate reading-position API declarations, and the generated DAO stores position plus status. **Medium** for control flow, **high** for API declarations. Neither endpoint presence nor this branch proves scheduling frequency, atomicity, server conflict handling, offline replay or universal last-writer-wins.

Other position logic in `zzajd._init_lambda3.e1(...)` examines a `FAIL` local status and compares stored time with an incoming position; branches make a local DAO write or another coordinator call. **Medium** for observed branch; relationship to the preceding synchronization entry point, races and complete outcomes remain unresolved. Caution: `zzaeq` conversion obtains a new device clock value on one path; assigning that clock to server-derived data may affect ordering, but no claim of a bug or a global ordering guarantee is justified without tracing all calls.

```mermaid
flowchart TD
 A[Reader state] -->|zztp creates changed BookPosition| B[Obfuscated wrapper call]
 B -. remaining caller chain unverified .-> C[Coordinator and position DAO]
 C -->|observed SQL| D[Room position row + status]
 D -. observed sync branch; trigger unverified .-> E[Local vs remotely fetched position]
 E -->|helper: later timestamp, percentage tie-break| F[Selected candidate]
 F -. branch-specific writes/API; no atomicity proven .-> C
```

### Adaptation for Crimson

Crimson's committed `ReadiumReaderActivity.kt` and `ReadiumTextLocator.kt` use Readium locators/quote context and a revision-based local write, not this BookFusion helper. Keep that engine and local stale-write protection. For eventual Drive synchronization, do **not** blindly choose greatest percentage: a reader may intentionally return to an earlier passage, and clocks can be skewed. Define per-device monotonic revisions, edition identity, update causality and a visible ambiguity/recovery strategy before selecting a winner. No particular vector-clock or Drive compare-and-swap capability is assumed. **Confidence: medium**, recommendation, not a claim about BookFusion server behavior. Test backwards navigation, equal timestamps, clock skew, null/NaN progress, duplicate retry and differing editions.

## 2. Highlight synchronization: pagination and local state

### Observed

- `o/zzahk.java` declares a highlight-sync request interface. `o/zzlv.java` names the request model `SyncBookHighlightsRequest` and serializes book IDs, `since`, `per_page` and `cursor`. **High** for declarations; no server execution or server-side guarantees are observed.
- `o/zzaku.java` method `f(zzaku.asInterface, ...)` constructs this request with a page size of 500, calls `zzahk`, reads response headers `X-Cursor` and `X-Next-Since`, rejects a response with neither, and rejects a non-advancing cursor. It returns a page, next cursor and next-since value. **Medium** for full branch reconstruction from JADX instruction dump; Androguard independently confirmed the request construction, interface call and header strings in `classes2.dex`. Exact header semantics and global pagination loop termination must not be inferred beyond this branch.
- `zzaku.java` around 5350–5490 shows a local highlight merge path inspecting a local record/status and another comparison, then either retaining an unchanged record or writing a changed one through the highlight DAO. **Medium** for a local branch; the exact conflict and deletion rule is not yet fully recovered.
- `o/removeAll.java` has generated SQL for per-book sync `since`/`syncedAt` and deleted highlight external IDs. `o/zbad.java` has highlight insert, update, status and delete queries; `o/CreateCredentialResponse.java` has analogous bookmark persistence and status queries. **High** for local SQL. `o/zzahn.java` also declares bookmark list/add/delete API operations. **High** for declarations only. End-to-end bookmark processing, which record wins concurrent edits, tombstone lifetime and acknowledgment durability are **unknown**.

```mermaid
flowchart LR
 DB[Room highlight rows + local status] --> Sync[zzaku sync coordinator]
 State[per-book since / deleted records] -. exact state handoff not fully traced .-> Sync
 Sync -->|book IDs / since / cursor / page size| API[highlight sync API interface]
 API -->|page + cursor / next-since headers| Sync
 Sync -->|observed local merge branch| DB
 Sync -. checkpoint transaction & server rules unknown .-> State
```

### Adaptation for Crimson

An independently designed incremental sync should make pagination checkpoints durable only after all records for the relevant page are safely persisted, reject a stalled cursor, and make replay idempotent. Keep local pending changes and delete intent explicit; never mark local work uploaded merely because a network request began. Do not copy BookFusion protocol, header names, 500-item size or backend assumptions into a Drive-first design. **Confidence: medium**, recommendation; the source demonstrates a pagination guard, not that its entire sync transaction is safe. Test missing/repeated cursors, empty pages, crash between page and checkpoint, duplicated results, offline annotation edits and delete-versus-edit conflicts. Coordinate sync identity and lifecycle with PR #9.

## 3. External content versus library downloads

### External URL path

`ExternalContentActivity` distinguishes a VIEW URI's `content`/`file` from `http`/`https` (Androguard verified scheme strings and dispatcher in `classes3.dex`). In `o/deleteFile.java`, the URL path invokes `o/getStackTrace` and, for one result, calls a `zzof` interface; `o/zzaE.java` implements `zzof`. The latter constructs `external_downloads` beneath a root provided by `getIntValue`, removes files older than the value in `o/zzaD.java` (24 hours), performs an HTTP request, guesses a name, creates a unique file and streams the response; on an exception after file creation it attempts deletion. **Medium** for end-to-end branch linkage and failure semantics, which use instruction dumps; **high** for independently confirmed DEX `external_downloads`, file creation, output stream and delete instructions. Deleting a stale item is an attempted operation, not a proven successful cleanup.

`o/ErrorReportHandlerExternalSyntheticLambda0.java` implements `getIntValue`: it prefers the app-specific external downloads directory if storage is mounted and falls back to a `Downloads` directory under internal files. **High** for implementation; DI binding to this specific `zzaE` instance is **medium** until the full construction chain is verified. `ExternalContentActivity` also has conditional deletion of a file event's path; the condition and ownership must be understood before generalizing this to all local URIs. **Medium** for observed conditional branch, **unknown** for safety properties.

This is an external-content temporary-download route, **not proven to be the main library's authoritative storage or import pipeline**. No hash verification, aggregate budget, atomic promotion, network content restrictions or complete local URI copy flow has been established for it. Do not infer that 24-hour cleanup is safe for Crimson originals.

### Library download route

Separately, `o/LoginButtonExternalSyntheticLambda1.java` constructs WorkManager `DownloadWorker` input including URL, destination path, external ID and size, with exponential backoff configured to 10 seconds. The worker writes response bytes to the provided destination and one IOException branch can return retry for attempts below three. **High** for scheduling source and previously DEX-confirmed file/network instructions; **medium** for worker branch. How the destination is chosen, whether it is staging, checksum verification and offline reader opening remain **unknown**.

### Adaptation for Crimson

Keep Crimson's import journal, private `originals`, SHA-256 verification and user-source preservation (`LocalLibrary.kt` at `921632f`). Model temporary external URL downloads separately from authoritative originals, with explicit ownership and references before cleanup. Add hard byte, time, redirect and scheme constraints only through a reviewed security design; HTTP source handling in a third-party app is not a reason to weaken Crimson. Persist recovery/cleanup intent, reserve storage before transfer, surface partial failure, and coordinate with PR #9 rather than building a parallel lifecycle. **Medium**, design proposal. Test cancellation, 24-hour boundary, active downloads versus cleanup, path traversal, duplicate names, unauthorized URLs, disk full and kill during promotion.

## 4. Reader audio and PDF

`AutoReadPlaybackService.onCreate` creates a notification channel whose description explicitly says it controls text-to-speech and media-overlay playback; the service constructs an obfuscated media session wrapper and releases it on destruction. **High** for visible code and notification text; this does **not** establish standalone audiobook support or that playback survives process death. `assets/scripts/audio.js` computes DOM element/range information and applies overlay/speech marks; the reader position state handoff above includes `mediaOverlayRefId`. **High** for assets and fields, **medium** for state handoff. The mapping from publication overlay metadata to playback events, TTS routing and cue restoration remains **unknown**.

Radaee's `Document`/`Page` calls and BookFusion highlight rendering were already established in [Phase 2](phase-2-architecture.md); annotation write-back and PDF file changes remain **unknown**. No licensed native library can be transplanted from the APK.

**Crimson adaptation:** retain service-owned Media3 for standalone audio. Design EPUB media overlays and TTS as separate adapters with separate anchors and checkpoints; connect them through tested focus, service and UI contracts only after proving the relevant Readium capability. Retain `PdfRenderer` unless a separately licensed candidate demonstrably meets an explicit requirement. **Medium**, proposal. Tests must cover text/audio alignment across reflow, user seek, process death, accessibility and physical output devices; do not claim them from static inspection.

## Remaining blockers and next evidence targets

1. Baseline 388 JADX internal errors are still not individually attributable; alternative run still has 125. The earlier [error audit](decompiler-error-audit.md) is a partial ledger. Instrument a newer decompiler/error collector or use focused bytecode work; do not declare the counter resolved.
2. Establish full caller chain from `ExternalContentActivity` and local URI to authoritative book/file record; trace library destination generation, file existence and offline open, including validation, cleanup and corruption recovery.
3. DEX-check whole critical coroutine control flow, not just selected calls and strings; trace highlight page commit/checkpoint and bookmark status/acknowledgment. Resolve position conversion timestamp propagation, scheduling, concurrency and retries.
4. Identify PDF annotation persistence and real overlay/TTS playback paths; establish whether a standalone audiobook route exists. No tests of server behavior or APK runtime are claimed.

The recommendations are architectural possibilities for independent Crimson implementation, not authorization to modify Crimson, Lore, a pull request's status, or a third-party backend.
