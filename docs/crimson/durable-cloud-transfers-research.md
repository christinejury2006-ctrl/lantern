# Crimson durable cloud-transfer research and architecture

**Date:** 2026-12-06  
**Scope:** PR #9, `crimson/library-lifecycle-design`  
**Status:** Research completed; implementation plan approved for incremental delivery.  
**Boundary:** Crimson only. Lore was inspected as an internal reference; no Lore files are changed.

## Executive decision

Crimson should use a **Room-backed transfer journal as the product source of truth**, Android's durable scheduling for execution, and Google Drive's resumable session protocol for byte-level recovery.

These are three separate layers:

1. **Room transfer record:** what the user asked Crimson to do, source identity, staging file, remote object/session identity, last known progress, verification state, retry classification and terminal result.
2. **Scheduler:** WorkManager for durable, network-constrained, interruptible work and retries. For sufficiently long user-initiated transfers on Android 14+, evaluate the User-Initiated Data Transfer Job API. Do not assume one scheduler is ideal for every Android version or transfer duration.
3. **Provider transfer protocol:** Google Drive resumable upload session, with server-confirmed offset as the only authority for the next byte. Persist session URI securely in app-private storage, never log it, and restart only when Drive confirms the session is expired/invalid.

WorkManager's own database should not become Crimson's transfer catalogue. Its job can be recreated from Room after app startup; Room retains user-visible state even when work is cancelled, replaced, delayed or needs renewed authorization.

## 1. External research

### Google Drive resumable upload protocol

Official documentation:
- https://developers.google.com/workspace/drive/api/guides/manage-uploads

Findings:
- Resumable upload is specifically recommended for large files and mobile clients where network interruption is likely.
- Initiation returns a session URI in the `Location` header. The session URI is valid for one week.
- Chunks must be multiples of 256 KiB, except the final chunk. Crimson currently uses 8 MiB, which satisfies this alignment.
- After every incomplete response, the client must use the server's `Range` response to choose the next byte. It must never assume all bytes in a sent chunk were received.
- A status query is an empty PUT with `Content-Range: bytes */<total>`.
- A 308 means incomplete; 200/201 means completed; 404 means the session expired and the upload must be restarted.
- A 308 response with no Range header means zero bytes have been committed.
- For 5xx/network interruption, query status and continue from the server-confirmed offset. For 4xx during a resumable transfer, restart with a new session as specified by the API guidance.

Implications for Crimson:
- Local byte progress is advisory only. Server-confirmed offset is authoritative.
- The persisted session URI is a bearer-like capability and must be treated as a secret: app-private storage only, never logs, analytics, Room exports or crash text.
- Store expected file size and SHA-256 beside the session. On recovery, re-check the staged source's existence, size and checksum before resuming the session.
- If the source changed, do not continue the old session.
- If the session expired, create a new session. Use stable object keys and idempotent remote lookup to prevent duplicate logical books.
- Verify the final remote object's identity, size and SHA-256 before marking the transfer successful or permitting offload.

### Android durable background work

Official documentation:
- https://developer.android.com/develop/background-work/background-tasks/persistent
- https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running
- https://developer.android.com/develop/background-work/background-tasks/data-transfer-options
- https://developer.android.com/develop/background-work/background-tasks/uidt

Findings:
- WorkManager persists scheduled work in its own SQLite database and reschedules it across app restarts and device reboots.
- It supports network constraints, unique work, cancellation, chaining and exponential/linear retry backoff.
- Long-running workers can run in the foreground with a visible notification, but they still use JobScheduler and can encounter quota/restriction concerns.
- Android's current guidance distinguishes ordinary/short interruptible work from long user-initiated data transfers.
- User-Initiated Data Transfer Jobs were introduced in Android 14 (API 34), are scheduled while the app is visible, require a notification and are intended for long-running transfers the user explicitly started.
- Android 16 adds further quota considerations for long-running workers using foreground services.

Decision:
- WorkManager is the cross-version baseline for durable queue scheduling, recovery scans, short transfers, retry and deferred work.
- For API 34+, a future scheduler adapter may use UIDT for long, user-started uploads/downloads where system execution time and user-visible progress justify it.
- Keep transfer orchestration independent of either scheduler so this can evolve without changing Room state or the Drive protocol.
- Use unique work names per transfer ID and KEEP semantics to prevent duplicate workers. Do not use the scheduler's state as the only record of whether the book is backed up.

### Google Identity authorization

Official documentation:
- https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient
- https://developer.android.com/identity/authorization

Findings:
- `AuthorizationClient.authorize()` can return a token silently when an eligible account and required grants already exist; otherwise it returns a PendingIntent requiring user interaction.
- Access tokens are short-lived (approximately one hour).
- A worker cannot launch an interactive consent UI. It must not assume authorization is always available.
- Google recommends server-side refresh-token handling for true offline access; long-lived refresh tokens should not simply be stored on-device.

Decision:
- Do not persist the current activity's access token in Room, preferences, worker input or a transfer record.
- Workers may attempt silent authorization through the supported Google Identity API. If authorization requires user interaction, transition the transfer to `WAITING_FOR_AUTH`, stop retrying, and surface a reconnect/authorize action when Crimson is next foregrounded.
- After the user authorizes Drive, Crimson can re-enqueue eligible transfers.
- Do not introduce a backend or refresh-token storage without a separate security/product decision.

## 2. Internal reverse engineering: Lore as a reference, not a dependency

Inspected on the repository's main branch:
- `app/src/main/java/com/lantern/library/data/UploadWork.kt`
- `app/src/main/java/com/lantern/library/data/Downloads.kt`
- `app/src/main/java/com/lantern/library/data/RestoreWork.kt`
- `app/src/main/java/com/lantern/library/data/DriveLibrary.kt`
- `app/src/main/java/com/lantern/library/data/UploadPool.kt`
- `app/src/main/java/com/lantern/library/data/Profiles.kt`

Useful patterns:
- Headless CoroutineWorkers reconstruct dependencies without an Activity or Compose screen.
- Unique work per logical book prevents repeated taps and startup recovery from queuing duplicate uploads.
- Network constraints and exponential backoff avoid polling loops.
- A worker checks ownership before touching account data, and account-switch handling prevents work from leaking between accounts.
- Queue state is persisted separately from WorkManager scheduling.
- Cancellation is rethrown so WorkManager can stop the worker without converting cancellation into a false permanent failure.
- Upload concurrency is coordinated through one shared pool rather than independently in each UI/worker path.
- Download recovery uses a durable byte journal and preserves verified partial prefixes when the transport supports range continuation.
- Temporary files are committed only after integrity checks; failure state is retained for later recovery.

Important limitation:
- Lore's inspected upload path uses simple/multipart Drive uploads and explicitly retries interrupted uploads from the beginning. It is not a model for byte-resumable upload. Crimson already has the stronger Drive resumable-session transport and should retain it.
- Lore has account namespaces and account ownership guards because it is multi-profile. Crimson is currently a single-user library. Do not copy Lore's profile model, JSON queue, database, OAuth credentials, storage paths or application code into Crimson.
- Borrow the proven lifecycle ideas only: durable queue, headless worker, unique scheduling, retry/backoff, cancellation semantics, progress journal, integrity gates and recovery.

## 3. Crimson implementation audit

Inspected the current PR #9 branch, including:
- `LocalLibrary.kt` and `LibraryDao`
- `MainActivity.kt`
- `GoogleDriveAuthorization.kt`
- `GoogleDriveStorageProvider.kt`
- `GoogleDriveV3Gateway.kt`
- `CloudPayloadCache.kt`
- `CloudManifestCodec.kt`
- `StorageBudgetPolicy.kt`
- `crimson/app/build.gradle.kts`
- `crimson/app/src/main/AndroidManifest.xml`

Current strengths:
- Provider-neutral `CloudStorageProvider` contract.
- Google Drive resumable uploads with persisted session URI preferences.
- Stable object keys, idempotent lookup and remote SHA-256 verification.
- Versioned manifests for metadata, collections, bookmarks and reading/listening progress.
- Cloud-first import stages to a temporary file, verifies source, uploads original and manifest, then atomically inserts a cloud-only catalogue record.
- Restore verifies downloaded size and SHA-256 before publishing the local book.
- Storage budget checks account for actual streamed bytes and the 1 GiB protection boundary.
- Room is already the catalogue authority and has a safe migration chain through version 12.

Critical gaps:
1. `importCloudFirst()` is called directly from a Compose coroutine in MainActivity. It is tied to the visible process and has no durable transfer record.
2. The selected source URI is not saved as a resumable job. A process death can force the user to select the same source again.
3. The cloud-first staging file is in `cacheDir/cloud-payloads`, which Android may clear. Startup calls `cleanupInterruptedCloudPayloads()`, deleting every `.partial` file without consulting a durable transfer record.
4. WorkManager is not currently a Crimson dependency.
5. The Drive access token is held only in MainActivity Compose state. A worker cannot use that in-memory value after process death.
6. Upload session URI is stored in SharedPreferences, keyed by object key and checksum, but there is no Room transfer record tying it to a source, stage, manifest phase, retry state or user-visible status.
7. Download writes directly to a destination then deletes on failure. There is no durable download partial journal or range-resume contract.
8. A manifest/original/cover multi-object operation has in-memory phase state only. If process death occurs after original upload but before manifest commit, the next attempt must rediscover and reconcile the remote objects.
9. No transfer screen/state model exposes queued, paused, waiting-for-auth, verifying, failed, or recoverable work.
10. CloudPayloadCache is a disposable reader cache and must not be conflated with durable import staging.

## 4. Target architecture

### 4.1 Room transfer journal

Add a `cloud_transfers` table (next Room schema version) as the source of truth.

Suggested fields:
- `id`: UUID primary key.
- `direction`: `IMPORT_UPLOAD`, `BACKUP_UPLOAD`, `RESTORE_DOWNLOAD`, `CLOUD_OPEN`.
- `bookId`: nullable until the cloud-first import commits.
- `providerId`: e.g. `google_drive`.
- `sourceUri`: nullable SAF URI string when required for reacquisition.
- `sourceDisplayName`, `mimeType`, `format`.
- `stageRelativePath`: app-private relative path, never an arbitrary absolute path.
- `expectedBytes`, `expectedSha256`.
- `objectKey`, `remoteObjectId`, `manifestObjectId`, `coverObjectId`.
- `phase`: source acquisition, staging, source verification, original upload, remote verification, cover upload, manifest upload, catalogue commit, download, local verification, restore commit.
- `status`: queued, running, waiting for network, waiting for authorization, paused, retryable failure, permanent failure, succeeded, cancelled.
- `bytesTransferred`, `totalBytes`, `attemptCount`, `lastErrorCode`, safe user-facing `lastError`.
- `createdAt`, `updatedAt`, `completedAt`.
- `allowMeteredNetwork` and explicit user confirmation flags where applicable.

Do not store access tokens, authorization codes or session URIs in Room. Keep Drive session URIs in app-private encrypted storage (or a dedicated private session store) and reference the session by transfer ID. Never log them.

All DAO transitions must be conditional and transactional. A worker must claim a transfer atomically so two workers cannot upload the same transfer concurrently. State transitions must be monotonic or explicitly validated; a stale worker must not overwrite a newer completed state.

### 4.2 Durable staging and source recovery

- Move cloud-first staging out of `cacheDir` into an app-private `filesDir/transfer-staging` directory. Cache eviction must never delete active transfer input.
- Persist a transfer row before writing staged bytes.
- Use deterministic stage filenames derived from a UUID transfer ID, with `.partial` and committed suffixes.
- Flush staged bytes before marking the stage complete.
- Persist measured byte count and SHA-256 only after a complete stream.
- On startup, reconcile each stage against Room: preserve active/retryable records, validate size/hash, resume if valid, and clean only orphaned partials whose transfer record is absent or terminal and whose retention policy allows deletion.
- Prefer a persisted SAF read grant when the provider supports it. Re-check permission on resume. If the URI is no longer readable, move to `NEEDS_SOURCE` and ask the user to reselect; never silently drop the transfer.
- Keep staging and temporary download files inside the 1 GiB protection accounting. Do not create duplicate full-size staging files.

### 4.3 Resumable upload protocol

- Refactor the Drive gateway to accept a transfer ID and a session-store abstraction.
- Persist session URI before sending any content.
- On every resumed attempt, query Drive session status before sending bytes.
- Treat the returned Range header as authoritative. Missing Range means offset zero.
- Validate offset is within 0..totalBytes and aligned/consistent with the file length.
- If Drive says completed, fetch metadata and verify remote size/hash before advancing.
- If session is expired (404), create a new session and restart from zero.
- Retry transient transport/5xx/rate-limit conditions with bounded exponential backoff and jitter. Respect Retry-After where applicable.
- Do not retry permanent invalid-scope, malformed-source, quota or unsupported-format failures forever.
- Persist phase/progress after each acknowledged chunk, not merely after bytes are written to the socket.
- Keep stable object keys and verify existing remote object before creating another object after an ambiguous completion.

### 4.4 Download and restore recovery

- Download to a deterministic `.partial` file and preserve it across retryable failures.
- Store remote object ID, expected size/hash and last confirmed local byte count.
- Use HTTP range download only if Drive's media endpoint and response semantics are confirmed for the exact request. Validate Content-Range and ETag/identity before appending.
- If safe byte-range continuation cannot be proven, restart the download from zero while retaining the durable transfer record. Never append blindly.
- Hash the complete file before atomic rename/publication.
- Insert Room Book, BookFile and CloudCopy in one transaction only after verification.
- A failed restore must never leave a catalogue row pointing at a partial file.

### 4.5 Manifest and multi-object reconciliation

Treat cloud-first import as a recoverable state machine, not one giant coroutine:
1. source acquired and measured;
2. source verified;
3. original uploaded;
4. original remotely verified;
5. optional cover uploaded and verified;
6. manifest encoded/uploaded/verified;
7. Room catalogue transaction committed;
8. staging removed and transfer marked succeeded.

If interrupted between steps, inspect stable object keys and verify already-uploaded objects before repeating a phase. Never delete a verified remote original merely because manifest upload failed. Keep the transfer recoverable and retry the missing phase. Orphan cleanup must be a separate, conservative reconciliation job.

### 4.6 Scheduling and authorization

- Add WorkManager for durable scheduling and recovery.
- Unique work name: `crimson-transfer:<transferId>`; KEEP while an unfinished worker exists.
- Use network constraints, exponential backoff, tags for transfer direction and transfer ID.
- Workers are headless: construct database/provider from application context, never retain Activity, Compose state or UI callbacks.
- Use silent Google authorization when available. If a PendingIntent/consent step is required, record `WAITING_FOR_AUTH` and stop retrying. The foreground UI prompts the user; after authorization, enqueue again.
- Do not persist the short-lived access token.
- For Android 14+ long user-initiated transfers, evaluate UIDT as a scheduler adapter. Keep WorkManager for compatibility and short/deferrable tasks.
- Foreground notifications should show truthful progress, pause/cancel affordances and a return-to-app action. Notification permission denial must not corrupt transfer state.

### 4.7 Storage and cleanup

- Count active staging, partial downloads, reader cache and offline pins against device payload usage.
- Enforce 200 MiB confirmation and 1 GiB hard stop using actual measured sizes.
- Never delete a staged source while the transfer is retryable or waiting for authorization/network.
- Never evict an active reader/player file or the only remaining copy.
- Delete staging only after the remote object and manifest are verified and the catalogue transaction commits.
- Retain failed transfer diagnostics without retaining unnecessary full payloads indefinitely. Provide an explicit retry/reselect/forget action and a conservative expiry policy for terminal records.
- Do not automatically delete remote originals as part of local cleanup.

## 5. Delivery plan

### Phase A — durable state foundation
- Add Room transfer entity, DAO, migration and state-transition tests.
- Add transfer repository and pure transition/retry policy.
- Add startup reconciliation that preserves active stages and removes only proven orphans.
- Add tests for interrupted state, duplicate scheduling, stale worker updates and cleanup safety.

### Phase B — durable cloud-first imports and uploads
- Add WorkManager dependency and scheduler.
- Refactor cloud-first import into durable phases.
- Persist source grants/staging identity and Drive session references.
- Implement headless upload worker with silent-auth / waiting-for-auth behavior.
- Test force-stop, process death, reboot, network loss, expired session and ambiguous completion.

### Phase C — resumable restore/download
- Add partial download journal and verified atomic commit.
- Research and verify Drive media range semantics before enabling byte-range resume.
- Add restore worker and failure recovery tests.

### Phase D — reconciliation and user experience
- Transfer queue UI with progress, waiting states, retry, cancel and source-reselect.
- Reconcile orphaned remote originals/manifests conservatively.
- Integrate storage budget, staging accounting and cache eviction.
- Add real Google Drive live-account acceptance and second-device migration.

## 6. Acceptance tests

Required automated scenarios:
- Process death during source staging; stage is retained and reconciled.
- Process death after source verification but before upload.
- Process death after Drive accepted a chunk but before the client received the response; query status and continue at server-confirmed offset.
- Drive returns 308 with no Range; restart at byte zero.
- Drive session returns 404; new session created without duplicate logical catalogue entries.
- Process death after original upload but before manifest upload; existing original verified and manifest phase resumed.
- Process death after manifest upload but before Room commit; remote objects verified and Room commit completed once.
- Network disconnect/reconnect; retry occurs without a busy loop.
- Authorization expires; transfer waits for user rather than looping or losing state.
- User switches Google account or revokes scope; no token or transfer is used under an unintended identity.
- Duplicate enqueue; only one active worker for the transfer.
- Cancel/pause; durable state and staged data remain recoverable.
- Missing/changed staged file; transfer moves to source-needed/failed without false success.
- Disk full / 1 GiB threshold; no silent overrun and no loss of source.
- Partial download never appears as a completed BookFile.
- Cleanup never deletes active/retryable transfer data.
- Existing local import, restore, cloud-only open, reader, audio and Google Books regressions pass.

Live acceptance:
- Upload a real book to an authorized Drive account.
- Interrupt connectivity during an upload and force-stop the app.
- Reopen and verify the transfer resumes without selecting the source again.
- Restore the book, verify checksum and metadata.
- Repeat on a second device/account session as applicable.
- Verify that phone storage does not retain redundant full copies after verified offload.

## 7. Non-negotiable safety rules

- PR #9 remains open/draft and unmerged.
- PR #7 remains separate and open/draft.
- No Lore code, database, package, OAuth configuration or storage paths are modified.
- Never delete the user's original source document.
- Never mark a book backed up before remote integrity verification and manifest/catalogue commit.
- Never store or log bearer tokens, auth codes or Drive session URIs.
- Never claim background/resume support until force-stop and process-death journeys pass.
