# Crimson library lifecycle and editions design

Status: product/architecture proposal for implementation
Baseline inspected: PR #7 head `c75a93b77ada985aedf4a0018df814aba65a60b0`
Scope: local-first library management, safe deletion, archive/restore, and multiple editions.
Non-goals: cloud sync, changing the current reader engines, modifying Lore, or merging PR #7.

## 1. Current model and the problem to solve

The current Room model has:

- `books`: title/author/cover, catalogue status, one set of reading progress fields, series metadata.
- `book_files`: one or more file records attached to a book, with format, private relative path, byte count and SHA-256. The SHA-256 index is unique.
- `bookmarks`: attached to a book, not a specific file/edition.
- `listening_positions`: attached to a file, which is already the better model for format-specific listening state.
- `collections` and `collection_books`: local organisation by book ID.

The shelf query joins books to files, so a book with multiple files can appear more than once. Reading progress and bookmarks live on the book row, so two editions of the same work cannot safely maintain independent progress. The import journal records verified copies, but there is no user-facing lifecycle for removing a book and its private files.

**Design principle:** distinguish a literary work from a concrete edition/file, and distinguish removing an item from the shelf from destroying its bytes.

## 2. User-facing library lifecycle

Every library item should have one of these states:

1. **Available**: appears in normal shelves and search.
2. **Archived**: hidden from the default shelf, retained locally, searchable in the Archive, and restorable with one action.
3. **In Trash**: removed from normal shelves and collections, retained temporarily with a clear restore/permanent-delete path.
4. **Permanently deleted**: catalogue rows and owned private files are removed after a final confirmation and successful cleanup.

Archive and Trash are deliberately different. Archive is organisation. Trash is an undoable deletion.

### Actions and interaction

- Book details overflow: `Archive`, `Remove from library`, `Edit details`, `Manage editions`.
- Shelf multi-select: archive or move to Trash in batches, with a count and confirmation.
- Archive view: restore to shelf, or move to Trash.
- Trash view: restore, or permanently delete. Permanent delete requires a second explicit confirmation naming the title and explaining that local files will be removed.
- A book with multiple editions presents the work once on the shelf. Its detail page exposes the editions and their individual formats, sizes, and progress.
- Removing an edition must not remove the work if other editions remain. Removing a work moves all its editions to Trash as one user action.
- Deleting a collection must continue to remove only collection membership/group metadata, never its books or files.

### Retention policy

Use a configurable retention window (default proposal: 30 days) for Trash. Show the date at which an item is scheduled for permanent deletion. Do not silently purge on app launch. Purge can run during explicit maintenance or scheduled background work, but only after the user has seen the policy and the item has passed its deadline. If a scheduled purge fails, keep the item in Trash and retry later.

For a single-user, offline-first app, Trash is local to the device unless a future backup feature explicitly includes it. Communicate that uninstalling/clearing app data can still destroy local content.

## 3. Data model evolution

Keep the current `books` table as the concrete catalogue/edition record for compatibility. Add a `works` table to represent the intellectual work that groups editions.

Suggested entities:

```kotlin
@Entity(tableName = "works")
data class Work(
    @PrimaryKey val id: String,
    val title: String,
    val sortTitle: String = title,
    val primaryAuthor: String = "",
    val description: String = "",
    val coverEditionId: String? = null,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "books")
data class Book(
    // existing fields retained
    val workId: String? = null,
    val lifecycleState: String = "AVAILABLE",
    val archivedAt: Long? = null,
    val trashedAt: Long? = null,
    val scheduledPurgeAt: Long? = null
)
```

The example is conceptual, not a drop-in Room patch. Keep existing IDs stable. Every existing book row receives a generated Work row and its `workId` during migration, producing a one-to-one mapping initially. Do not automatically merge books by title/author: duplicate titles, translations, abridgements and adaptations make fuzzy merging destructive. Let the user explicitly group editions later.

### Edition/file identity

- A `Book` row represents one concrete edition/catalogue item. Keep its stable ID and existing reader fields initially.
- A `BookFile` row represents a physical imported payload. One edition may eventually have more than one associated payload (for example, a supplementary file), but one primary readable payload must be selected explicitly.
- Add `isPrimary` or `role` to `book_files` only when multi-file editions are implemented. Do not infer primary file from query order.
- Keep per-audiobook progress keyed by file ID, as `listening_positions` already does.
- Before enabling multiple text editions under one work, move reading progress and bookmarks to an edition/file-scoped model. A future `reading_positions(fileId, ...)` table should hold format-neutral position payloads plus a locator type/version. A future bookmark should reference the file/edition and store a typed locator, not only an integer page.
- During migration, copy the current book-level progress and bookmarks to the current primary file for that book. Preserve legacy columns until the new reader paths have been migrated and verified; do not drop them in the first migration.
- Collections should reference `workId` once the UI displays one work per shelf row. Provide a migration that maps each existing collection membership from its book's new work ID. If collection semantics are intended to remain edition-specific, retain book membership and make the choice explicit. Preferred product behavior: collections contain works, with edition selection happening inside work details.

### Duplicate and file ownership rules

- Continue to use SHA-256 to identify identical payload bytes. A duplicate import should offer to attach the existing payload/edition or cancel, not create a second physical copy.
- Do not assume a file is safe to delete merely because one catalogue row was deleted. Before unlinking a payload, query whether any remaining active, archived, or trashed `book_files` row references the same canonical private path or content hash.
- Enforce one canonical private path per payload and never accept user-controlled path fragments.
- A file cleanup job must operate only inside Crimson's private import root and validate the resolved canonical path remains beneath that root.
- Covers and extracted HTML assets are derived data. They can be regenerated from retained originals; delete them only when no remaining work/edition references them.

## 4. Safe deletion is a two-phase operation

Room transactions cannot atomically include filesystem operations. Do not delete database rows first and hope filesystem deletion succeeds.

### Move to Trash

1. In a Room transaction, set lifecycle state to `TRASHED`, set timestamps, and detach collection memberships (or preserve them in a recoverable membership snapshot if restoration must reinstate them).
2. Keep original files, import journal metadata, bookmarks and progress untouched.
3. Refresh the shelf so the work disappears from normal views and appears in Trash.
4. Restore is a Room transaction that returns the prior state to `AVAILABLE` (or `ARCHIVED` if it was archived before trashing), clears trash timestamps and restores collection membership when preserved.

Store `stateBeforeTrash` or an explicit `trashedFromState` so restore does not accidentally unarchive an archived item.

### Permanent deletion

1. Mark the target edition/work as `PURGE_PENDING` in a transaction and create a durable cleanup record containing only internal file IDs/paths, hashes, and retry state.
2. Compute file ownership/reference counts across all remaining catalogue rows, including archived and trashed rows that have not been purged.
3. Delete only payloads with no remaining references. Delete derived cache/cover files only when unreferenced.
4. If a filesystem deletion fails, retain the cleanup record and surface a recoverable storage-cleanup warning. Never silently claim success.
5. After file cleanup, delete the corresponding Room rows in a transaction. Foreign-key cascades may remove bookmarks/listening positions once their owning edition/file is truly gone.
6. If the app crashes at any point, the cleanup worker resumes from the durable record. Every step must be idempotent.

For a work-level purge, process all edition/file references, but keep shared payloads until the final reference is removed.

## 5. Shelf and work-detail behavior

### Main shelf

- One tile/card per Work, not one per file.
- Cover selection order: user-selected work cover, chosen edition cover, first available edition cover, neutral format fallback.
- Display title and author from Work; optionally show a compact format strip such as EPUB · PDF · Audio.
- Progress indicator should represent the currently selected/default edition only. Do not average incomparable page, EPUB locator and audio-time percentages.
- If multiple editions have activity, show a subtle “Continue” target for the most recently opened edition and an editions count.
- Filters: All, Reading, Unread, Finished, Audiobooks, Archived. Trash is a separate destination.
- Sorting: Recently added, Recently opened, Title, Author. Keep collection membership as an additional filter.

### Work details

- Work metadata at top.
- Editions section with one row per edition: format, file size, language/edition label if known, imported date, progress, last opened.
- Actions per edition: Open, Set as preferred, Edit edition details, Move edition to Trash.
- Work actions: Edit work details, Archive work, Move work to Trash.
- Do not auto-select an edition when the user has explicitly chosen a preferred edition. Otherwise choose most recently opened available edition, then preferred/default primary edition.

### Continue reading/listening

Persist last-opened edition at work level, but keep progress per edition/file. Opening “Continue” resolves to that edition's reader. A completed EPUB must not make the audiobook appear completed, and a PDF page number must never be reused as an EPUB locator.

## 6. Metadata and grouping

- Import creates a new Work + Edition by default.
- Offer “Add as another edition” only after duplicate detection or from an existing work's detail screen. Never silently merge on matching title.
- Work metadata: canonical title, sort title, primary author, optional additional contributors, description, series relationship, selected cover.
- Edition metadata: format, edition label, language, publisher, publication year, ISBN when available, file size/hash, imported filename, and format-specific technical metadata.
- Keep series independent from edition grouping. A series can contain multiple Works; series ordering should eventually support decimal/fractional values and explicit unknown order rather than forcing an integer.
- User edits to Work metadata should not overwrite edition-specific metadata or extracted original-file metadata.

## 7. Migration and rollout sequence

Use additive Room migrations only. Preserve every current book, file, bookmark, collection, and listening position.

1. **Lifecycle foundation:** add lifecycle fields and durable cleanup-job table; add indexes for state and purge date. Default all current rows to AVAILABLE. No file deletion in migration.
2. **Work grouping:** create works; create one Work for each existing Book; set Book.workId; preserve IDs and all reader state. Do not merge duplicates.
3. **Repository/actions:** implement archive, restore, move-to-trash, permanent-purge scheduling, reference counting, cleanup retry. Keep filesystem operations outside Room transactions and idempotent.
4. **Shelf UX:** group rows by Work; add Archive and Trash destinations; add safe confirmation and restore flows.
5. **Edition UX:** add edition picker and preferred edition; retain existing one-edition behavior by default.
6. **Progress migration:** introduce file/edition-scoped text reading positions and bookmarks; copy legacy values to the existing edition. Switch each reader only after that reader can read/write the new locator type.
7. **Cleanup and polish:** storage usage view, retryable orphan cleanup, metadata editing and multi-select operations.

Do not combine all seven steps into one risky migration. Ship the lifecycle layer before changing the shelf grouping or progress ownership.

## 8. Acceptance criteria

### Lifecycle
- Archive hides an item from normal shelves without changing bytes, hash, progress or bookmarks.
- Restore returns it to the correct previous state.
- Move to Trash is undoable and does not remove files.
- Permanent delete removes only unreferenced private files; shared payloads remain readable by surviving editions.
- Simulated interruption during purge resumes safely and never leaves a visible book pointing to a missing file.
- Failed file deletion remains queued and is surfaced to the user.
- Deleting a collection never deletes a Work, Edition or file.

### Editions
- Importing a second format as another edition creates a second edition under one Work, not a duplicate shelf Work.
- EPUB, PDF and audiobook progress remain independent.
- Bookmarks are edition-scoped and reopen in the correct reader.
- User-selected preferred edition is respected by Open/Continue.
- Existing libraries migrate without losing progress, files, collection membership or listening state.

### Product quality
- All actions have loading, success and recoverable failure states.
- Destructive actions name the affected title and edition count.
- Shelf grouping does not cause duplicate work tiles.
- Storage reporting distinguishes original payloads from derived caches and reports bytes actually retained.
- No cloud dependency is introduced; all lifecycle operations work offline.

## 9. Implementation ownership boundary

This document defines the product/data contract. The reader-expansion work can continue independently. Do not rewrite the import pipeline or reader engines as part of lifecycle implementation unless a concrete integration point requires it. Coordinate schema changes with the active PR branch before implementing overlapping Room migrations.
