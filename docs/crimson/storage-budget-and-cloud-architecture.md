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

The 200 MiB budget is the default target for all device-resident book/audio payloads, not a promise that every user's selected offline pins can fit. If the user explicitly pins more content, Crimson must show the projected size and ask before exceeding the normal budget. It must not cross 1 GiB without a clear, explicit user override and a prominent storage warning.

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
- At 1 GiB, stop automatic payload downloads and show a blocking storage-management prompt. Only an explicit, informed user override can continue.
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

The first Google Drive transport increment is now present in Crimson's development branch:

- OAuth uses the `drive.file` scope and keeps the short-lived access token in activity memory.
- A Drive v3 gateway creates a Crimson Library folder and stores object identity/checksum metadata in Drive `appProperties`.
- Uploads use 8 MiB resumable chunks. The upload-session URI is retained in app-private preferences so an interrupted transfer can query the server's acknowledged byte range after the app restarts.
- Upload completion is not accepted on size alone. Crimson streams the remote object back through SHA-256 verification before marking the provider result verified.
- Repeated uploads look up the stable object key; an existing remote copy is reused only after its bytes are rechecked. A changed copy is replaced only after the new upload verifies.
- Room schema v9 stores verified cloud-copy metadata against the book record, including provider, remote object ID, object key, size and SHA-256. The book-details screen exposes an individual **Back up to Drive** action and displays the verified remote copy state.
- Storage Overview separates the size of verified remote copies known to the device from the phone's local footprint.
- Failed or unverified downloads are removed from their destination rather than left looking complete.

Still not implemented: automatic cloud-first import from the document picker, persistent transfer queue UI, cloud-library discovery on a new device, restore-to-reader flow, remote-only book opening/streaming integration, device budget enforcement across all import/cache paths, and user-confirmed removal of a verified local copy. No local original is automatically removed. The 200 MiB and 1 GiB policies remain targets/helpers until enforcement is connected throughout the app.

Verification note: the gateway and UI changes have been committed, but no successful Android build or live Google Drive upload has yet been recorded for this increment. The Drive transport must be build-verified and exercised with a real authorized account before it is considered production-ready.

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
- The 200 MiB default budget is enforced for automatic local payload retention.
- Automatic activity stops at the 1 GiB protection threshold unless the user explicitly overrides it.
- Removing an offline copy never removes its remote original, catalogue entry, bookmarks or progress.
- Airplane mode clearly distinguishes downloaded books from cloud-only books.
- Failed or interrupted uploads never appear as backed up.
- Storage accounting reports local and remote usage separately.


## Implementation progress: cloud discovery and explicit restore

The current Crimson branch now exposes paginated Google Drive discovery through the provider-neutral cloud storage contract. The Storage screen can list Crimson-owned remote originals without downloading their payloads. Each discovered item offers an explicit restore action.

Import now preflights the combined selected-file sizes against current local originals. Imports within 200 MiB proceed; selections exceeding that default require an explicit confirmation; selections projected to reach 1 GiB are blocked. Unknown source sizes use a conservative 512 MiB estimate for preflight and retain the existing bounded-copy verification.

Restore currently:
- Requires an authorised Drive session and a Crimson-owned object key.
- Refuses to overwrite an existing local path or duplicate an existing catalogue ID.
- Applies the local-original storage policy before downloading: restore is blocked when projected originals reach 1 GiB; a restore above the 200 MiB default budget requires an explicit confirmation.
- Downloads to a private temporary destination path, checks remote size and SHA-256 through the provider adapter, and only then inserts the local book, file record and verified cloud-copy record in one Room transaction.
- Removes the downloaded file if the transfer or catalogue transaction fails.

New backups now include the original Crimson format in Drive appProperties so restore does not have to infer it from the MIME type. Older backups without this metadata use MIME fallback. Known limitation: restored catalogue metadata is currently reconstructed from the remote display name, with author set to “Unknown author”. Full metadata, bookmarks, collections, series and reading/listening progress require a versioned cloud manifest and synchronisation workflow. Reader opening from remote-only storage and safe local-copy offloading are not yet implemented. Live Google-account discovery/restore and Android build verification remain outstanding.
