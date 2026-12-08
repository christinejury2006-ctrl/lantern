# Consolidation feature gap audit

Baseline inspected: committed branch `f4d32e820a312dc18342791e3af9886813a91756`. Some local working files differ from that commit; the observations below use the committed source unless stated otherwise. This is an implementation audit, not acceptance or proof of an end-to-end round trip.

**Update at `47472a3`:** metadata-only cloud catalogue reconstruction has since been implemented using validated manifests, with a focused instrumentation test for repeated discovery and duplicate payloads. See the [current acceptance matrix](../acceptance/core-library-storage-matrix.md) for remaining restore, live Drive and audiobook limitations. The older cloud observation immediately below is historical, not current behavior. Advisory duplicate matching and recommendation matching now exclude missing-author/title placeholders from heuristic work identity; this is not the persistent Work/Edition model.

## Cloud library and backup

Drive discovery lists originals and manifests and validates manifests against their originals; explicit restore currently downloads an original before inserting its book/file/copy records. It does not reconstruct all metadata-only shelf records on a clean installation. Cloud-only opening has a verified-checksum cache path for supported reading formats, explicit unavailable/authorization errors, and reuse of an existing verified cache while offline. `MainActivity.openBook` explicitly rejects cloud-only audiobooks. Repeated-manifest idempotence and missing/inaccessible Drive object behavior on a clean installation are not established as accepted.

The committed v3 cloud manifest includes metadata, cover reference/hash, reading progress, bookmarks, collections, audiobook progress and EPUB annotations. `LibraryDao.addRestoredBook` remaps EPUB annotations to the restored asset ID in the existing Room database. Existing tests around these paths are not proof of a full independent-installation backup/restore. Audiobook restore for `AUDIO` takes the first progress entry and does not restore the track index; audio bundles and file-key mapping need dedicated reconciliation. Do not claim full state recovery, or put annotations in sidecars. Verify and preserve conflict resolution and unsynchronized local edits before implementing automatic reconstruction.

## Storage

`StorageBudgetPolicy` defines the 200 MiB default and 1 GiB protection threshold. `LocalImporter` has an import-specific mutex and checks both estimated and actual copied size. Cloud open/restore checks are separate from import locking; a check followed by a download is not a shared reservation. Covers, archive/audio extraction, reader caches, staging and process death all need integrated accounting, lifecycle protection and bounded transfers. Current checks do not establish a process-wide 1 GiB ceiling or safe eviction. In particular a cache-only mutex is not a shared reservation and must not be presented as one.

`CloudPayloadCache` previously let two resolver instances race on the same cache target: a failed competing download could delete a verified target published by another. This change serializes cache resolution in one process and rechecks a verified cache under the lock; it does not coordinate external processes, protect `discard` from active readers, enforce budget or bound provider output. Focused concurrency coverage was added but must be run in CI. Existing originals are not deleted by this change.

## Work and edition

Current `Book`/`BookFile` records and advisory `LibraryCatalogue.possibleDuplicateGroups` do not create a persistent work-to-edition identity. No migration is included in this audit or cache change. Safe migration must preserve IDs/locations, keep ambiguous/incomplete metadata separate, and require migration and duplicate/format tests before using groups to alter shelf state.

## Recommendations

Existing genre onboarding, Google Books client, ranking, refresh, cache fallback and work-based suppression provide a foundation. Saved wishlist IDs and work identities are excluded from discover by `RecommendationEngine`. Live API, exhausted-page replenishment, partial errors, retry and offline cached behavior still require focused tests with controlled network responses and UI verification; source inspection alone does not establish completeness. Keep wishlist and recommendations separate.

## Verification caveats

The development environment has no local Java/Android SDK. Four repository Python isolation checks passed, but none validates these features. Run exact committed-head unit/instrumentation jobs, including clean-install Drive backup/reconstruction, offline and concurrency/process-death scenarios; retain the existing failure and acceptance documents as open until evidence passes. No schema version was changed here (committed Room database remains version 15).
