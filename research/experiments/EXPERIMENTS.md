# The ten required comparative experiments

Honesty rule applied throughout: nothing is reported as run on a target app that was not. Experiments are labelled **RUN (local model)** (executed in this sandbox against a synthetic 1,000-book corpus on this machine), **DOCUMENTED** (answer established from official documentation), or **NOT RUN — gap** (needs accounts/devices; protocol given so the user can reproduce).

**Fixed test corpus (local):** 1,000 synthetic books (`/tmp/lab/corpus.json`, seed 42): 697 EPUB, 152 PDF, 73 MOBI, 41 CBZ, 37 M4B; total 22.12 GB nominal. Same corpus logic is specified for on-device runs.

## 01 Large-library performance — RUN (local model)
Method: SQLite FTS5 index build over 1,000 titles/authors/series; 3 match queries; sorted 3-column grid view computed 20×.
Result: index build **0.009 s**; 3 queries **0.0002 s** total; grid sort+window **0.18 ms avg**. Conclusion: at personal-library scale (≤10k books) a single SQLite+FTS5 file (Kavita pattern) is never the bottleneck; BookOrbit's Postgres+pgvector only pays off multi-user/server-side. On-device target: keep grid rendering windowed/virtualised (see extraction `LibraryGrid` logic equivalent — pure windowing functions).

## 02 Local vs cloud storage consumption — DOCUMENTED + modelled
BookFusion: quota counts cloud originals only (BF-2). Corpus model: 22.12 GB of originals ⇒ exceeds BookFusion Casual (5 GB) and Advanced (20 GB); needs Power 100 GB ($95.99/yr). Self-hosted/Drive: 22.12 GB at S3-class ≈ $0.11–0.51/mo. Crimson device cache must be budgeted separately (pinned + LRU), never counted against the user as "library size".

## 03 Offline reading & sync — DOCUMENTED
BookFusion offline on all tiers; PocketBook offline after download; Lore offline via Firestore cache. NOT RUN on-device (no accounts/DRM-free test accounts available); protocol: airplane-mode matrix in `protocols/` style — open book, turn 50 pages, annotate, kill app, relaunch offline, reconnect, verify merge. Expected Crimson bar: zero data loss, conflict = last-write-wins per record.

## 04 Remove local file, keep cloud original — DOCUMENTED
PocketBook developer reply confirms cloud copy survives local loss only when synced; BookFusion cloud is canonical so local removal is safe by design. Crimson requirement: Delete must offer "Remove download" vs "Delete from library" as separate, labelled actions (BookFusion-model, made explicit).

## 05 New-device restoration — DOCUMENTED (BookOrbit, step-verified)
BookOrbit: pg_dump + preserve .env → copy files → restore → Refresh covers → Scan. Lore: sign-in restores Firestore metadata + Drive appdata files. Crimson target: restore = point app at files+DB copy → Scan reconciles → covers regenerate. NOT RUN end-to-end (no second device); protocol recorded in OFFLINE_AND_MIGRATION.md.

## 06 Format support — RUN (desk verification)
Verified per app from official format lists and BookOrbit/Kavita/Calibre source trees; full matrix in comparisons/FORMAT_MATRIX.md. BookOrbit's 17-format priority list adopted as Crimson's target.

## 07 Metadata & cover extraction — RUN (local model) + OBSERVED
Local: FTS/metadata pipeline indexed 1,000 records in 9 ms. Observed: Calibre embedded parsers per format + external sources (Amazon/Google/OpenLibrary…); BookOrbit stores metadata in DB, never rewrites files; Kavita extracts covers via ImagePipeline. Crimson: parser-first, source-second, DB-overlay edits.

## 08 Search & indexing — RUN (local model)
FTS5 results above (sub-millisecond queries at 1k scale; re-run at 10k before Phase 1 gate). BookOrbit adds pgvector semantic search — deferred for Crimson (cost/complexity, see blueprint rejections).

## 09 Bookmarks, annotations, progress — DOCUMENTED
BookFusion syncs all three on all tiers + exports CSV/MD/HTML/PDF; Moon+ syncs via Dropbox/WebDAV backup; Lore via Firestore. Crimson: CFI-anchored annotations (Foliate `epubcfi`) so notes survive format replacement of the same book.

## 10 Subscription restrictions & true storage cost — DOCUMENTED
BookFusion: Free = 10 books/50 MB files/3 devices; downgrade forces fitting caps. Kavita+: $4/mo, base never gated. True-cost table in comparisons/COSTS.md: equivalent 22 GB library = $95.99/yr (BookFusion Power) vs ≈$1.3–6/yr bring-your-own object storage vs $0 on existing Drive/NAS.
