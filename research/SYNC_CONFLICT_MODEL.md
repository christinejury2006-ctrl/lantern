# Sync conflict model — review of `research/extraction/src/stateStore.ts`

## Defects in the current extraction (found on review)
1. **Global last-write-wins** on wall-clock `updatedAt` — unsafe under clock skew (a device set to 2030 wins forever) and wrong per record type.
2. Tombstones never expire → unbounded growth; no retention policy.
3. Keys are ad-hoc strings; concurrent creation of "the same" bookmark on two devices yields two records (no stable content-derived IDs).
4. Ties broken by deviceId — deterministic but semantically arbitrary; acceptable only as a final tiebreak, not a policy.

## Revised model (provider-independent; transport is opaque record batches)
Every record carries: `id` (UUIDv7 — time-ordered, stable, collision-safe), `bookId`, `type`, `createdAt`, `modifiedAt`, `deviceId`, `seq` (per-device monotonic counter), `deletedAt?`. Ordering uses **hybrid logical clocks** (HLC: max(wall, last+1)) so skew cannot produce future-dominating timestamps; wall clock alone is never authoritative (matches PR #7 audit guidance).

| Record type | Merge policy | Rationale |
|---|---|---|
| Reading progress | Furthest-position wins if same book+edition and positions are comparable (CFI order); if incomparable/concurrent across editions, keep both, surface "furthest read" and ask on backward jumps >5% | Losing progress is the worst outcome; silent backward jumps destroy trust |
| Bookmarks | Union by stable ID; deletion tombstone wins only over older edits | Independent creations must never clobber |
| Highlights | Union; colour/note edits to same highlight = per-field LWW with HLC | Creations independent, edits rare |
| Annotations/notes | Per-record version vector lite (`seq`+deviceId); concurrent text edits both kept, UI offers merge view | Text is user-authored; never silently drop |
| Metadata (title/author/tags/rating) | Per-field LWW (HLC) + edit history retained 90 days | Fields are independent |
| Collections | Membership = add/remove sets (OR-set semantics); rename = LWW | Set merges are conflict-free |
| Book files | Immutable, content-addressed; "replace" creates new hash + new edition link; deletes are tombstones requiring the last-copy guard (never delete the only verified copy) | Bytes never conflict; only links do |

Tombstone retention: **180 days or until all known devices ack** (device registry in manifest), then purge during backup compaction. Clock-skew guard: records >24h in the future are clamped to receiver time + flagged. `stateStore.ts` remains a *local* reference implementation of storage mechanics; these policies replace its single merge function before any sync ships. **No sync is implemented by this assignment.**
