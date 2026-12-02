# BookOrbit — Teardown (Priority 2)

**Evidence:** [OBS] open-source repository inspected locally (NestJS server + Vue client + PostgreSQL/pgvector). This is the one target whose internals can be stated rather than inferred.

## 1. Architecture (observed)
- Monorepo: `packages/types` (shared domain types), `server` (NestJS, `src/modules`, Swagger), `client` (Vue 3.5, Vite-style layout).
- Database: PostgreSQL 18 with **pgvector** (docker-compose, `pgvector/pgvector:pg18`); `data/postgres` mounted as the durable volume. BookOrbit "never edits the book files" by default — metadata lives in the DB (official setup guidance).
- Self-hosted via Docker Compose; app port 3000; `.env` holds DB password + app secrets (must be preserved verbatim on migration).

## 2. Domain model worth reusing (observed, `packages/types`)
- `OrganizationMode = "book_per_file" | "book_per_folder"`.
- `DEFAULT_FORMAT_PRIORITY = [epub, kepub, pdf, cbz, cbr, cb7, mobi, azw3, azw, fb2, djvu, m4b, mp3, m4a, opus, ogg, flac]` — one ordered list that (a) defines supported formats, (b) ranks duplicate formats of the same book, (c) separates ebooks from audiobooks by suffix (m4b…flac).
- Read-along EPUBs ('epub:readalong' key) are ranked just before plain EPUBs via `bookFormatKey()`, with careful save/load normalisation (`format-priority.ts`) so unchanged libraries keep identical stored hashes — a lesson in migration-safe settings.
- Access levels: viewer | editor | owner. Libraries have multiple folders, cover aspect ratio 2/3 or 1/1.

## 3. Reader (observed)
- Client vendors **Foliate-js** (`client/public/assets/foliate/`): `paginator.js` (column pagination), `epub.js` + `epubcfi.js` (CFI anchors), `overlayer.js` (annotations), `progress.js`, `search.js`, `tts.js`, `comic-book.js`, `fb2.js`, `mobi.js`, `fixed-layout.js`. Vue composables wrap it (`useFoliate*`). This is the cleanest reader-embed architecture of any target: engine as static assets + thin framework adapter.
- KOReader sync endpoint on the server (documented in third-party migration write-up) — progress as tiny syncable key/value, provider-free.

## 4. Backup / migration (officially documented pattern)
- `pg_dump` for the database (never copy a running `data/postgres`), preserve `.env`, copy the book-file tree, restore dump into empty DB, then "Refresh covers" + re-Scan each library to reconcile file↔record mismatches. One Kubernetes chart independently documents the same three-part backup (postgres.sql.gz, books.tar.gz, data.tar.gz) and warns the archives are not snapshot-consistent — re-scan is the reconciliation step.
- Migration wizard imports Booklore / Audiobookshelf / Calibre-Web Automated metadata as an **overlay**: it matches existing files and enriches them, reads only copied DB snapshots from a dedicated `MIGRATION_IMPORT_ROOT`, and rejects symlinks escaping that root.

## 5. Strengths / weaknesses for Crimson
- Strengths: single-user Docker deploy, DB-as-source-of-truth, Foliate-js reader, KOReader progress protocol, honest backup story, metadata overlay migrations.
- Weaknesses: PostgreSQL is heavy for a phone-first personal library (needs a server, always-on); pgvector is for server-side embeddings/search — overkill on-device; Vue web client gives no native Android shell.

**Sources:** evidence/SOURCES.md → BO-1..BO-4. Local clone: /tmp/refs/bookorbit.
