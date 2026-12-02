# BookFusion — Teardown (Priority 1)

**Evidence labels:** [DOC] = officially documented on bookfusion.com / docs.bookfusion.com (fetched for this study). [OBS] = observed in fetched public pages. [UNK] = unknown / not disclosed. No BookFusion source code was accessed; the service is closed-source.

## 1. Cloud-library model
- [DOC] Centralised hosted cloud library: upload DRM-free files via web, iOS, Android or Calibre plugin; the server stores originals and serves every client. Upload on web: Bookshelf → Upload (top-right), drag-and-drop or file picker; must stay open until large files finish processing.
- [DOC] Free tier: max **10 books** total, max file size **50 MB**, **2 additional uploads/month** after the ceiling. Paid: Casual 5 GB, Advanced 20 GB, Power 100 GB; file sizes 100 MB / 1 GB / 4 GB.
- [DOC] Formats: EPUB, PDF, MOBI, CBZ/CBR "and more"; DRM-protected files rejected.
- [UNK] Storage backend, database, file organisation on the server — undisclosed. Crimson must treat this as a black box; the borrowable part is the *model*, not the implementation.

## 2. Storage states / downloads / offline
- [DOC] "What counts toward storage: your uploaded files stored in your cloud library." i.e. quota = server originals, not device copies.
- [DOC] Offline reading is included on **every** tier including Free; devices limited to 3 on Free, unlimited paid.
- [UNK] Exact local cache eviction policy, whether downloads are pinned vs transient, and per-book size accounting are not documented publicly. Flagged gap — see experiments/EXPERIMENT_02.

## 3. Sync
- [DOC] Reading progress, bookmarks and highlights sync across Web/iOS/Android on all tiers. Highlight export: CSV/Markdown/HTML/PDF (all tiers). Notion/Obsidian integrations are tier-gated (Basic→full).
- [DOC] Integrations: Send to Kindle (5/month free, unlimited paid; 1/1/3/10 Kindle devices), Calibre sync (all tiers), KOReader sync (Basic on Free).
- [DOC] If you downgrade, "your account must stay within your plan's limits (storage and library caps)" — i.e. over-limit content must be removed before downgrade; the risk pattern Crimson should avoid: user data held hostage by quota.

## 4. Migration / restore
- [DOC] Calibre import is a first-class entry path (Calibre plugin / sync). Pocket/Instapaper import tier-gated (Casual+).
- [UNK] Full-library export ("download my whole library") is not prominently documented — a freedom gap versus self-hosted rivals.

## 5. What Crimson should borrow
1. One canonical cloud original per book + per-device disposable copies (state separation).
2. Progress/bookmark/highlight sync as small, cheap records independent of file storage.
3. Calibre as an import source from day one.
4. Highlight export in open formats (CSV/MD/HTML/PDF).
5. "Storage counts only originals" clarity in the UI.

## 6. What Crimson should improve on
- No 10-book free ceiling: personal files already owned by the user should never be book-count-capped.
- Guaranteed full-library export at any time (portability promise).
- Provider-independent backend so quota/policy changes can't strand a library.

**Sources:** evidence/SOURCES.md → BF-1..BF-3.
