# Offline behaviour & device-migration comparison

## Offline
- **BookFusion [DOC]:** offline reading on every tier; sync resumes on reconnect; ≤3 devices on Free.
- **BookOrbit [OBS/DOC]:** server may be LAN-only; KOReader sync queues progress until the endpoint is reachable.
- **PocketBook [DOC]:** downloaded books fully offline; unsynced local books die with the app (developer reply).
- **Moon+ [DOC]:** fully local; Dropbox/WebDAV backup is manual/scheduled sync of positions+notes.
- **Lore:** Firestore offline cache + on-device files (repo README); restore pulls Drive appdata on reinstall.

**Crimson rule derived:** every artefact the user creates (progress, bookmark, annotation, library edit) must be fully usable offline and merge on reconnect with last-write-wins per record + tombstones; files are pinned-or-cached with explicit state badges (Cloud / Downloaded / Pinned) — the one state vocabulary BookFusion gets right implicitly, Crimson makes explicit.

## Device migration (whole library)
| App | Path | Proven? |
|---|---|---|
| BookFusion | sign in; cloud re-serves everything | [DOC] tiers permit |
| BookOrbit | pg_dump + .env + file tree → restore → Refresh covers + Scan | documented step-by-step [BO-3] |
| PocketBook | PocketBook Cloud / Dropbox re-download; "download all in one click" | [DOC] |
| Moon+ | Dropbox/WebDAV backup-restore | [DOC] |
| Calibre | copy library folder; DB travels inside it | [OBS] |
| Kavita | copy config (SQLite) + media folders | [OBS] pattern |
| Lore | sign in; Firestore metadata + Drive appdata files restore | README |

**Crimson requirement:** migration = copy two things (files folder + one SQLite DB / JSON manifest) to the new device/provider and press Scan; verified by Experiment 05 protocol.
