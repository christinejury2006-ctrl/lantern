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

---
## Assignment 05 ratification (specification level — owner sign-off recorded here)
Executed: `research/verification/sync_policy_tests.py` — 12/12 PASS.

### Tombstones: ack-based retention RATIFIED with safeguards
- **Ack tracking:** each tombstone carries `acks: Set<deviceId>` + `epoch` (device-registry generation). Acks are themselves mergeable records gossiped with state batches; a device acks a tombstone only after applying it.
- **Purge rule:** purgeable ⟺ every *live* (non-retired) registered device has acked. 180 days is a minimum age, never a sufficient condition (verified: never-returning device blocks purge).
- **Device retirement:** explicit user action on a surviving device; retirement acks all outstanding tombstones on the retired device's behalf and increments `epoch`. **Retired devices are fenced:** records arriving later from a retired device for tombstoned IDs are rejected; its other records import only as a stale restore (below).
- **Old backups / stale-device reconciliation:** a restored old backup is merged *through* current tombstones (tombstone wins over stale alive copy — tested). Backups record `epoch`; restoring a pre-retirement backup does not un-retire devices.
- **Device never returns:** tombstones accumulate (tiny: ~100 bytes each; 10k deletions ≈ 1 MB) — acceptable indefinitely; retirement is the pressure valve. Additional safeguard adopted: tombstone compaction summary (hash-chained deletion log) proposed if growth ever matters — not required now.
- **Status:** [EXECUTED as policy simulation] — not a production sync implementation.

### Collections: per-element HLC last-operation-wins RATIFIED as revised
- Each membership change is a record `(collectionId, bookId, op, hlc, deviceId)`; state = latest op per element. Deterministic tie-break: identical HLC → `remove` wins (tested C3).
- Clock skew: incoming HLC clamped to `receiverLast+1` before comparison (tested C4); stale replays cannot resurrect removed elements (C5); simultaneous add/remove resolves by HLC (C1/C2).
- Consequence accepted: a genuinely concurrent add (phone) vs remove (tablet) silently resolves to the later-HLC op — surfaced in a future "recent changes" view, not a blocking prompt.
