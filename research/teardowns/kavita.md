# Kavita — Teardown (Priority 6)

**Evidence:** [OBS] open-source repo inspected locally (.NET 8-style solution `Kavita.API`, `Kavita.Database`, `Kavita.Services`); [DOC] wiki/website.

## Findings
- **Scope [DOC]:** self-hosted server for manga/webtoons/comics (CBZ/CBR/ZIP/RAR/7z/raw images) and books (EPUB, PDF); responsive readers (single, double-page, webtoon mode), OPDS, metadata, smart collections.
- **Scanning/indexing [OBS]:** dedicated Scanner service family (`Services/Scanner/`: FolderWatch, FolderPoller, NativeFileWatcher, MountDetector) → watch or poll folders, parse with `IBookService.ParseInfo`, extract covers (`ICompositeCoverService`, `IImagePipeline`), index into **SQLite** (`Kavita.Database`, EF Core) — proof a self-hosted library does *not* need PostgreSQL at personal scale.
- **Services pattern [OBS]:** one interface per concern (IBackupService, IBookmarkService, IAnnotationService, IMetadataService, IOpdsService, IKoreaderService, IKoboSyncService, IKepubifyConverterService) — the modular decomposition Crimson's extraction mirrors.
- **Backup [OBS]:** `BackupService.BackupDatabase()` — database backup is a first-class, schedulable operation.
- **Reader extras [OBS/DOC]:** Kobo sync, KOReader integration, OPDS feeds, kepubify conversion on the server, themes repo, annotations/bookmarks, smart filters.
- **Kavita+ [DOC]:** $4/month *per server instance*, node-locked; only internet-facing features (external metadata from Hardcover/MangaBaka/ComicBookRoundup, scrobbling to AniList/MAL/Hardcover, recommendations). Explicit policy: "No base-Kavita features will ever be locked behind a subscription" — the honest-subscription pattern Crimson could adopt if it ever charges.

## Borrow for Crimson
1. SQLite single-file DB for the personal library (vs BookOrbit's Postgres) — restorable by copying one file.
2. Watch-folder + scan reconciliation as the import engine.
3. OPDS as the open "browse my server from any reader" protocol.
4. Kepubify pattern: server-side format massaging, client stays thin.
5. Kavita+ policy wording: never gate base features.

## Reject
- Server-required model for phone-first use; comic-first data model (volumes/chapters) is heavier than Crimson's book-first model needs.

**Sources:** KV-1..KV-3. Local clone: /tmp/refs/kavita.
