# Portable database spec — Crimson library backup format v1

## Answers to the Assignment-03 questions
- **Can Room's DB be exported as portable SQLite?** Yes, with discipline. Room produces a standard SQLite file, but a *running* Room DB in WAL mode has un-checkpointed data in `-wal`. Safe export procedure: (1) stop writes (close DAO scope), (2) `PRAGMA wal_checkpoint(TRUNCATE)` via `SupportSQLiteDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)")`, (3) `database.close()`, (4) copy the single `.db` file, (5) reopen. Exporting the live file (or shipping `-wal`/`-shm` alongside) is forbidden — torn snapshots.
- **Schema migrations:** Room `Migration` chain + `exportSchema=true` (PR #7 currently has `false` — change before first release; without exported schemas migration tests are impossible). The portable manifest stores `dbSchemaVersion`; restore refuses (or migrates forward through the registered chain) when the file is newer than the app. **Never use one live DB shared by two devices** (Assignment-03 prohibition, adopted): the SQLite file is a *snapshot artefact* for backup/restore/migration only. Live multi-device state exchange uses the record-merge layer (SYNC_CONFLICT_MODEL.md), not file sharing.
- **Manifest ↔ files:** manifest lists every file by content hash, never by path alone (below).
- **Moved/renamed file:** content hash is identity; path is a hint. Restore/scan re-locates files by SHA-256 and updates `relativePath`. A file renamed outside the app is re-attached, not duplicated (duplicate rule: same SHA-256 = same file).
- **Missing files:** scan computes present/missing per manifest entry; missing ≠ deleted — book stays in library with state `cloud-only / missing-local`, file re-downloadable or re-linkable. Missing files are reported, never silently purged.
- **Duplicates:** SHA-256 over complete bytes (PR #7 already hashes during import with a unique index on `sha256` — keep). Different bytes claiming same metadata = separate editions grouped under one logical book (Calibre/BookOrbit model).
- **Restored DB reconnects to files:** restore order = place files → import DB snapshot → run reconciliation scan (hash-verify manifest, fix paths) → regenerate covers/thumbnails (caches are never backed up).
- **Provider unavailable:** backup/restore are local operations on exported artefacts; if the provider is down the app works fully offline on local copies and queues export. Nothing in restore requires network.

## Backup format `crimson-library-backup/`
```
manifest.json          (versioned, see below)
library.db             (checkpointed, closed Room SQLite snapshot)
files/<sha256[0:2]>/<sha256>   (originals, content-addressed)
checksums.sha256       (one line per artefact incl. library.db)
```
`manifest.json`:
```json
{ "format": "crimson-library-backup", "formatVersion": 1,
  "createdAt": "ISO-8601", "appVersion": "...", "dbSchemaVersion": 3,
  "libraryId": "uuid (stable per library)", "deviceId": "uuid",
  "files": [ { "sha256": "…", "bytes": 12345, "format": "epub",
               "bookId": "uuid", "originalName": "Dune.epub",
               "relativePath": "files/ab/ab12…" } ] }
```
Rules: formatVersion increments on breaking change; readers must refuse unknown major versions with a clear message; checksums verified before DB import; DB imported into a temp location, opened read-only for `PRAGMA integrity_check` + schema check, then swapped in. Alternatives considered: (a) raw folder copy of Room files — rejected, WAL hazards; (b) JSON-only export of metadata — kept as a secondary human-readable export, rejected as primary (loses annotations fidelity/perf at 10k); (c) zip/tar single archive — accepted as optional transport wrapping of the folder above.
