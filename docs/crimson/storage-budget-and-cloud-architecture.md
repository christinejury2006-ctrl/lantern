# Crimson storage budget and cloud-first architecture

## Product requirement

Crimson is a cloud-backed personal library, not a local file warehouse. A user must be able to keep a collection larger than the phone's available storage without Crimson silently copying the entire collection onto the device.

The phone is a reader and a managed offline cache. The remote library is the durable home for the user's originals.

## Device storage budget

These are product targets, not claims about the current build:

- **Default device-resident library payload budget: 200 MiB.**
- **Hard warning / protection threshold: 1 GiB.** Crimson must never silently grow past this threshold through background downloads, imports, cache expansion or duplicate copies.
- **App package + runtime:** keep lean and measure separately from user library payloads.
- **Metadata, progress, bookmarks, highlights and collection data:** local-first and compact; synchronize when a cloud account is connected.
- **Covers and thumbnails:** use bounded, regenerable caches. Do not retain full-resolution duplicates without need.
- **Reader caches and temporary files:** bounded, cleaned after safe use, and included in storage accounting.

The 200 MiB budget is the default target for all device-resident book/audio payloads. Crossing it requires explicit confirmation. The 1 GiB threshold is a hard automatic-payload protection limit: imports, restores and cloud-cache downloads are blocked if they would reach it. There is no silent or routine override path.

## Storage classes

1. **Remote originals:** authoritative, encrypted/authenticated user-owned cloud objects. Each object has a stable ID, size, checksum, media type, upload state and provider locator.
2. **Local offline pins:** complete verified copies the user explicitly chooses to keep available offline. These are protected from automatic eviction.
3. **Transient reader cache:** expendable extracted pages, decoded media, thumbnails and temporary data. It has explicit size/age limits and can be rebuilt.
4. **Local catalogue:** Room metadata, reading/listening positions, bookmarks, highlights, collections and sync journal. This remains small and available offline.

Do not store a second full copy of a remote original in another app-private directory. Avoid import staging copies where streaming upload is possible; where staging is required, account for peak temporary usage and clean it safely.

## Import and upload lifecycle

A file selected from Android's document picker is initially a source, not proof of a cloud backup.

1. Read metadata and estimate size before importing.
2. If cloud is configured, stream the source to the remote provider where possible. Otherwise use a bounded temporary staging file.
3. Calculate and verify a cryptographic checksum against the completed remote object (or provider-verified equivalent).
4. Commit the remote object record and catalogue metadata only after verification.
5. Mark the book **Cloud available** only after the object can be retrieved and its checksum verified.
6. Offer **Keep offline** or **Remove local copy**. Never delete the user's source document automatically.
7. A local copy may be removed only after the remote copy is verified and the user confirms the action, or after an explicit policy the user has chosen. Preserve metadata and reading state.
8. If upload fails or connectivity is lost, retain recoverable state, show the failure, and never imply that the book is backed up.

A cloud upload by itself does not free phone space. Space is reclaimed only when a local Crimson copy is safely removed after remote verification.

## Download and eviction rules

- Nothing downloads in the background by default except small catalogue metadata and bounded cover thumbnails.
- Opening a cloud-only book downloads or streams the content required by its reader, with a clear progress/offline state.
- **Keep offline** is an explicit pin. Pinned items are never silently evicted.
- Unpinned transient cache may be evicted using least-recently-used policy when the budget is approached.
- Before an offline pin exceeds the 200 MiB budget, show current usage, requested size and projected usage; ask the user to choose what to unpin or explicitly accept the larger footprint.
- At 1 GiB, block payload imports, restores and cloud-cache downloads. The user must first free space or use a different storage path; do not offer an override that defeats the hard protection limit.
- Never evict a file while a reader/player is actively using it. Never evict the only remaining copy of a book.
- Audio streaming must not silently pre-download an entire audiobook. Buffering is bounded and cleaned after playback.

## Storage UI

The Storage screen must distinguish:

- Cloud library size (remote; not counted against phone storage)
- Offline-pinned originals
- Temporary reader/audio cache
- Covers and thumbnails
- Catalogue/database
- Pending uploads and recoverable failed transfers

It must show device usage and cloud usage separately. Labels such as **Cloud available**, **Downloaded**, **Offline pinned**, **Uploading**, **Upload failed** and **Not backed up** must be unambiguous.

The user must be able to:
- Pin/unpin a book for offline access.
- Remove a downloaded copy while keeping the cloud original and all metadata.
- Retry a failed upload.
- See pending transfers and checksum/verification status.
- Set a lower local budget if desired.

## Provider boundary

Do not couple the catalogue or reader to one cloud vendor. Define a provider-neutral storage interface for listing, uploading, downloading/streaming, deleting remote objects, checking object metadata and verifying integrity. Provider credentials belong in secure platform storage; never store tokens in Room or logs.

**Google Drive is the approved first provider.** Implement it behind the provider-neutral contract, using a dedicated OAuth client/configuration for Crimson and the narrowest viable Drive scope. Do not reuse Lore's Firebase/Drive configuration or credentials. Use resumable uploads for large books and audiobooks, verify remote size and SHA-256 before marking an object available, and keep provider tokens out of Room and logs. Design the object metadata so a second provider can later be added for large files, secondary backup or migration without changing book identity or reader code. Evaluate the second provider separately for cost, free-tier limits, reliability, file-size constraints and exportability.

## Implementation status (December 2026)

The development branch now contains a substantial Google Drive and storage-management foundation. These are implemented code paths, not yet a production-ready cloud service:

- OAuth requests the `drive.file` scope. The short-lived access token is held in activity memory and is not written to Room.
- Drive v3 stores stable Crimson object keys, checksums and object types in `appProperties`. Large uploads use 8 MiB resumable chunks, with the upload-session URI retained in app-private preferences.
- Uploads and downloads verify byte size and SHA-256. Remote verification streams and hashes the Drive object without making a second local book copy.
- Room schema v9 records verified cloud copies. A versioned JSON manifest stores the original identity/checksum/size/format, catalogue metadata, series, collections, bookmarks and reading/listening progress. Covers are separate, optional remote objects.
- Drive discovery paginates remote originals and downloads only bounded manifest files for catalogue reconstruction. It does not download book payloads during discovery.
- Explicit restore validates the original and manifest identity, format, size and checksum, then commits the local file and catalogue state. A cover is restored only when its own size and checksum pass the checks and it fits the local budget.
- A verified cloud-only document can be opened by downloading it to a temporary cache and checking its checksum. A previously verified cache can be reused offline. This is temporary full-file caching, not true remote streaming.
- Explicit **Remove local copy** verifies the local original, re-hashes the remote original, uploads and verifies the latest manifest, re-checks the local file, and only then deletes the local original. The catalogue entry and reading state remain.
- The 200 MiB default and 1 GiB hard protection are connected to import preflight, actual streamed import bytes, restore and cloud-open decisions. The import stream is capped against the remaining space below 1 GiB, even if a document provider understates its file size. Covers and cache payloads are included in resident-payload accounting.

Still outstanding:
- Cloud-first document-picker import is now wired as a separate **Import to Drive** action for supported document formats. It stages the selected source in a temporary cache file, verifies the source, uploads and independently re-hashes the remote original, uploads and verifies a catalogue manifest (and an optional cover), then atomically creates a cloud-only catalogue entry without publishing a permanent local original. The ordinary **Import books** path remains local-first. This is not direct source-stream-to-Drive: the provider gateway currently requires a seekable `File`, so the full selected document temporarily occupies cache space (up to the remaining capacity below the 1 GiB hard stop). Interrupted `.partial` staging files are cleaned on next launch.
- A durable transfer queue with retry/resume UI and explicit pending/failed states. Resumable Drive upload-session metadata exists, but cloud-first imports do not yet persist a durable source/transfer record across process death; an interrupted import must currently be selected again.
- Automatic manifest refresh when metadata, bookmarks or reading state changes, rather than on backup/offload.
- True range-based cloud streaming for large PDFs/EPUBs and bounded cache eviction/size controls.
- Explicit offline pin/unpin management and an LRU cache policy.
- Cloud-only audiobook playback, grouped-track backup/restore and multi-file listening-state migration. Audiobook single-file backup/offload is deliberately blocked to avoid incomplete books.
- A live authorised Google Drive account test covering upload, discovery, restore, cloud-only open, offload and migration to a second device.
- Real-device checks for network loss, backgrounding, Android versions and reader/player lifecycle.

The second provider remains deferred. Do not claim cloud storage is production-verified or that the 200 MiB target is guaranteed across every path until the remaining paths and live-account tests pass.

## Migration from today's local-only implementation

The current implementation copies imported originals to app-private internal storage and uses Room for metadata. It is local-only today. Until cloud upload, verified restore and local-copy removal are implemented, do not describe it as cloud-backed or space-saving.

Migration must be additive and recoverable:
- Preserve existing local originals.
- Upload and verify each item before marking it cloud available.
- Keep the original local copy until verification succeeds.
- Allow interrupted uploads to resume.
- Keep progress/bookmarks/collections even if the user removes a local original.
- Never auto-delete the user's source file from the document provider.
- Provide an export path so the user is not trapped in one cloud vendor.

## Acceptance criteria

- Importing a large book does not silently create a permanent second copy on the phone after verified cloud upload.
- A library can contain substantially more content than the device budget.
- Default background payload downloads are disabled.
- Offline pins are explicit and accurately size-estimated.
- The 200 MiB default budget is enforced for automatic local payload retention and temporary cloud-first staging requires confirmation when it crosses the default.
- Automatic payload activity is blocked at the 1 GiB protection threshold; there is no override that bypasses this hard stop.
- Removing an offline copy never removes its remote original, catalogue entry, bookmarks or progress.
- Airplane mode clearly distinguishes downloaded books from cloud-only books.
- Failed or interrupted uploads never appear as backed up.
- Storage accounting reports local and remote usage separately.


## Acceptance and verification gate

A phase is not complete merely because its source files exist. The Google Drive phase must pass a live-account journey for upload, remote verification, discovery, manifest reconstruction, restore, cloud-only open, explicit offload and second-device recovery. The storage-protection phase must pass tests for under-reported source sizes, concurrent/serial multi-file imports, the 200 MiB confirmation boundary, the 1 GiB hard stop, cache accounting and no deletion while a reader is active.

Latest verification: CI run [47525756892](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47525756892), head `ac59d402d063cda0bd2fb8b759cd7c617b2dc04b`, passed Kotlin compilation, the JVM unit-test task, debug APK assembly, instrumentation-test APK compilation and application-ID inspection. The separate emulator instrumentation job was still running when this document was updated; its result is not yet counted as a pass. Debug APK: [crimson-phase0-debug artifact](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47525756892/artifacts/15935102669). No live Google Drive account journey has been recorded yet.

