# FINAL ARCHITECTURE RECOMMENDATION — Crimson (definitive, consolidated)

## ACCEPTED (execution- or source-verified)
1. **Local database:** Room/SQLite, single-writer, `exportSchema=true` (must flip from PR#7's false before release), integrity_check on restore. Capacity sandbox-verified to 100k books.
2. **Two-plane storage:** Plane A content-addressed originals (`files/<sha-prefix>/<sha256>`, immutable) + Plane B SQLite metadata. Hash = identity, path = hint.
3. **Import & integrity:** stage → SHA-256 over complete bytes → duplicate reject/group-as-edition → transactional row insert → atomic rename. Hashing is background work (≈minutes for tens of GB on flash).
4. **Portable backup/restore:** checkpoint(TRUNCATE) → close/snapshot → `manifest.json` (formatVersion 1) + library.db + files + checksums.sha256; manifest written LAST; restore via staging → verify → atomic swap; failed restore never touches the existing library. Executed 10/10 + 6/6 during-import.
5. **Backup during imports:** separate-connection snapshot = last-committed state, never torn; never snapshot from the transaction connection (deadlock observed).
6. **Sync conflict specification (spec only, no transport):** HLC + UUIDv7; per-type policies; tombstone ack-based purge + device retirement/fencing + epoch; per-element HLC collection membership. Executed 12/12 + 9/9 policy tests. `stateStore.ts` global LWW is superseded.
7. **Licensing:** upstream Foliate-js MIT or Readium BSD-3 only; BookOrbit AGPL+terms code permanently excluded; originals never destructively converted (derived editions carry `derivedFrom`).
8. **Providers:** local/SAF default ($0); WebDAV/Drive-folder/S3 optional backup targets behind one interface; appDataFolder only for tiny manifests (15 GB shared-quota reality).

## PROVISIONAL (awaiting Android evidence)
Reader engine choice (Foliate vs Readium); PDF text layer; MOBI/AZW3 quality; Media3 audiobook details.

## UNRESOLVED
DOCX converter; sync transport design; semantic search (deferred); OPDS server mode (deferred).
