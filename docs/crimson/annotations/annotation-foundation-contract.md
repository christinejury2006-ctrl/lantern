# Crimson annotation foundation — domain contract and implementation blueprint

**Owner:** parallel architecture workstream
**Status:** design contract for implementation; no application code or Room schema changed in this commit.
**Scope:** local-first bookmarks, highlights, notes and reading-history semantics across Crimson reader engines.
**Branch:** `chatgpt/crimson-annotation-foundation`
**Boundary:** PR #7 and PR #9 remain independently owned. Reconcile this contract with their current heads and the Work/Edition/File model before implementation or migration.

## 1. Product outcome

A reader can save a place, mark a passage, attach a thought, close Crimson, reopen later (including offline), and find the same material again. If the original anchor cannot be resolved confidently, Crimson must say so and offer recovery choices. It must never silently attach a note to a different passage.

The annotation system is local-first. Cloud backup/sync is a later transport concern and must not be required to create, edit, view or delete local annotations.

## 2. Domain vocabulary and ownership

- **Work:** the intellectual work, such as a novel.
- **Edition:** a particular publication/edition of that work.
- **File asset:** the exact imported or cloud-backed byte object used by a reader engine.
- **Reader location:** a format-specific address inside one file asset.
- **Bookmark:** a user-created named or unnamed point in a file.
- **Highlight:** a user-selected passage with visual style and optional note.
- **Note:** user-authored text attached either to a location or to a highlight.
- **Reading event:** a bounded record of meaningful user activity, not a high-frequency scroll log.

Annotation ownership must follow the resolved edition/file identity selected by the library architecture. Do not key annotations solely by title, author, filename, URI or content digest. A digest can establish byte identity, but not intellectual work or edition identity. If PR #9 currently has only book/file identity, use that stable identity as an interim foreign key and keep the domain mapping explicit; do not invent a second Work/Edition schema.

## 3. Shared envelope

Every durable annotation should have:

| Field | Meaning |
|---|---|
| `id` | Locally generated stable UUID |
| `fileAssetId` | Exact file/reader asset identity; required |
| `kind` | `BOOKMARK`, `HIGHLIGHT` or `NOTE` |
| `createdAt` | UTC instant for display/audit, not sole conflict authority |
| `updatedAt` | UTC instant for display/audit |
| `revision` | Monotonically increasing local revision for this record |
| `deletedAt` | Nullable local deletion marker; preserve tombstone if sync is later enabled |
| `anchorVersion` | Version of the serialized format-specific anchor |
| `anchorStatus` | `EXACT`, `APPROXIMATE`, `ORPHANED`, `UNSUPPORTED` |
| `userLabel` | Optional bookmark title or note title, not inferred metadata |

Store times in UTC. Device timestamps can drift, so they are not sufficient to decide cross-device winners. Local revisions order local writes only; they do not pretend to be globally comparable.

## 4. Format-specific anchors

Do not force all formats into EPUB CFI or a universal character offset. Store a versioned tagged payload per engine.

### EPUB (Readium)

- Publication-relative resource href, normalized using the reader engine's canonical publication identity.
- Readium locator serialization and progression/total progression when available.
- Text quote plus bounded prefix/suffix context when selection APIs provide it.
- Optional CSS selector or fragment only when the engine provides a stable, safe value.
- Anchor version and source publication identity.
- No copied full chapter text. Keep quote/context to the minimum needed for user display and anchor recovery.

Resolution order:
1. Exact locator against the same publication/file identity.
2. Engine-supported text quote/context resolution within the same publication.
3. Approximate location within the same resource, clearly labeled.
4. Orphaned state with user-directed recovery.

Never search another edition and silently attach the annotation there.

### PDF (Android PdfRenderer)

- Zero-based page index.
- Page crop/rotation metadata captured at creation when available.
- Normalized page-space rectangle(s), not screen pixels.
- Optional selected text and bounded context only if a separate text extraction path can establish it reliably.
- A bookmark may have only page + normalized point/region.

PdfRenderer is a rendering API, not a PDF annotation writer. Crimson annotations must remain in its own database/overlay unless a separately licensed PDF editing implementation is selected. Never imply that a highlight has been embedded into the source PDF.

### DOCX

- Paragraph/block identity within the parsed document.
- Stable internal bookmark/anchor name when present.
- Selected text and bounded surrounding context.
- Paragraph-relative character offsets only as a hint, not as sole identity.
- Parser/document fingerprint and anchor version.

Complex tables, images and reflow can make paragraph offsets approximate. If the parser cannot resolve the block, mark the anchor orphaned rather than guessing.

### MOBI / TXT / standalone HTML

- MOBI: parser-defined paragraph/block ID, selected text and context; no assumption that legacy file positions are stable across parser changes.
- TXT: byte or Unicode code-point offset only with explicit encoding/newline normalization version, plus quote/context.
- HTML bundle: normalized relative resource path, fragment ID where present, quote/context and bounded scroll/element locator. Keep it within the same verified bundle.
- Standalone HTML: resource is the single imported document; do not fabricate sibling-resource navigation.

Unsupported or ambiguous anchors remain visible in the annotation list with a clear “location unavailable” state.

### Audiobooks

Audio bookmarks/notes should use file asset ID + track ID + timestamp (milliseconds), with optional chapter ID/name. Do not model them as EPUB locators or as a highlight unless a synchronized text/audio publication provides a real text segment mapping.

## 5. Bookmark, highlight and note behavior

### Bookmarks
- Create at current stable reader location.
- Optional user label.
- Navigate-to resolves using the anchor rules above.
- Rename and delete are independent operations.
- A bookmark is not a highlight and does not imply selected text.

### Highlights
- Capture user selection from engine-supported APIs.
- Persist selected quote, anchor and user-selected color/style.
- Reopen and render as a reader decoration/overlay using supported engine APIs.
- Edit color and attached note without changing anchor identity.
- Delete locally and retain a tombstone if/when sync is introduced.
- Search-result emphasis is ephemeral UI state, never a persisted user highlight.

### Notes
- May attach to a location or a highlight.
- Editing note text must not rewrite the anchor.
- Deleting a highlight with a note must follow an explicit product rule: preserve the note as a location note, or delete both only after confirmation. Never silently discard user-authored text.
- Notes are plain user-authored content first; rich text can be a later versioned extension.

## 6. Local persistence and transaction rules

- Persist each user action in a Room transaction before reporting it as saved.
- Keep the source file immutable.
- Do not store transient selection rectangles or rendering objects as durable data.
- Do not write every scroll callback as a reading event. Reading position remains in the existing progress subsystem.
- Deletion is a state transition/tombstone, not immediate hard deletion, once sync is planned.
- If annotation and anchor payload cannot be parsed, preserve raw serialized data and surface an unsupported-version state. Do not discard it during migration.
- Any future schema migration must be reviewed against PR #7's current Room version and PR #9's Work/Edition/File ownership. Never create a parallel database or competing annotation table without an integration decision.

## 7. Conflict semantics for future sync

Cloud sync is not part of the local EPUB vertical slice. When implemented:

- Operations need stable IDs and idempotency keys.
- Create/update/delete must be independently replayable.
- Tombstones must propagate before any retention/compaction policy is considered.
- Bookmarks and highlights may have different conflict policies; do not assume one generic latest-timestamp merge.
- Prefer field-level merge only for fields that are semantically independent (for example highlight color versus note body). Anchor changes require explicit resolution.
- A stale server acknowledgement must not overwrite a newer local revision.
- Clock skew must not cause an older user edit to silently win.
- Paginated sync needs a durable checkpoint and a clear completion marker.
- Server success is not proof of local persistence; local commit and remote acknowledgement are separate states.

## 8. Reader integration architecture

Keep engine adapters thin:

`ReaderEngineAdapter`
- `captureBookmarkAnchor()`
- `captureSelectionAnchor(selection)`
- `resolveAnchor(anchor)`
- `renderDecorations(annotations)`
- `navigateTo(anchor)`

The shared domain/repository layer owns IDs, persistence, revisions, tombstones and validation. Each engine adapter owns only its native location/selection/decoration translation. UI screens should not parse CFI, PDF geometry or document offsets themselves.

Avoid a single global mutable “current selection” that can leak between books or survive after the reader changes asset. Every callback must carry the originating file asset ID and reader session token; stale callbacks from a previous book/session are discarded.

## 9. Incremental implementation plan

### Slice A — EPUB local bookmarks and highlights

1. Audit the exact pinned Readium APIs and current Crimson reader lifecycle.
2. Define Kotlin anchor/domain types without changing Room yet.
3. Implement capture/resolve/render adapters behind an interface.
4. Add a local persistence migration only after PR #7/#9 schema reconciliation.
5. Implement create, list, navigate, recolor, attach note and delete.
6. Add tests for reopen, font/reflow changes, chapter/resource boundaries, rapid book switching and stale callbacks.

### Slice B — Annotation list and recovery UI

- List bookmarks/highlights/notes by book and globally.
- Filter by type.
- Show quote, colour, date and location status.
- Offer retry resolution or edit/re-anchor for orphaned items.
- Never hide unsupported annotations.

### Slice C — PDF annotations

- Add page/normalized-coordinate anchor capture and overlay rendering.
- Test crop boxes, page rotation, varying page sizes and zoom/pan.
- Clearly disclose that source PDF bytes are not modified.

### Slice D — Other document engines

- Add adapters only where the engine has a reliable selection and location model.
- DOCX/MOBI/HTML/TXT capabilities must be explicit and tested per format.
- Keep audio timestamp annotations separate.

### Slice E — Cross-device sync

- Only after local semantics are stable and PR #9's provider-neutral transfer/storage model has an approved annotation-sync boundary.
- Define remote API/manifest semantics; a book-file backup manifest alone is not annotation sync.

## 10. Acceptance tests

Minimum local EPUB suite:
1. Create bookmark at a passage, force-stop, reopen, navigate to same visible passage.
2. Select and highlight text spanning inline markup; verify quote and decoration after reopen.
3. Change font size/theme and reflow; anchor resolves exactly or is visibly approximate/orphaned, never silently shifted.
4. Switch quickly between two books while a selection callback is pending; annotation must attach only to originating book or be discarded.
5. Delete highlight with attached note; verify explicit preservation/confirmation behavior.
6. Simulate malformed/unknown anchor version; preserve record and show unsupported state.
7. Test offline create/edit/list/navigate.
8. Verify search highlights are not persisted as user annotations.
9. Verify stale callback cannot overwrite a newer anchor or resurrect a deleted annotation.
10. Verify annotations remain tied to the correct edition/file identity when duplicate titles or alternate editions exist.

Minimum PDF suite:
- Portrait/landscape, rotated pages, non-zero crop boxes, zoom/pan, multiple page sizes and reopen.
- Confirm overlay geometry remains page-relative and source file hash remains unchanged.

## 11. Explicit non-goals and safeguards

- No proprietary BookFusion code, obfuscated class naming, API endpoints or assets.
- No CFI implementation copied from BookFusion; use supported Readium APIs.
- No DRM circumvention.
- No automatic edition merging.
- No annotation cloud sync in Slice A.
- No automatic local-original deletion.
- No claims that a local highlight is embedded in a PDF or synced to another device.
- No schema migration until PR #7/#9 current heads and Room versions are reconciled.
