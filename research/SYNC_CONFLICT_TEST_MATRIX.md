# Sync conflict test matrix (specification tests — no cloud sync implemented)
Executable simulation: `research/verification/sync_tests.py` — **9/9 PASS** as policy simulations (not a sync implementation).

| # | Scenario | Policy result |
|---|---|---|
| S1 | Two devices, simultaneous progress, same edition | Furthest position wins ✅ |
| S2 | Progress on different editions | Both kept, UI asks ✅ (global LWW would have lost one) |
| S3a/b | Delete vs edit | Newer HLC tombstone deletes; newer edit survives + flagged for user ✅ |
| S4 | Device returns after 180 days | Tombstone must NOT purge until all registered devices ack — time-only purge is **unsafe and is revised** (below) ✅ demonstrates |
| S5 | Bookmarks created independently | Union by stable UUIDv7 ✅ |
| S6 | Collection membership changed both sides | ⚠️ **REVISED:** naive add-wins resurrects deliberately removed books. Revised policy: per-element add/remove records with HLC; latest per-element operation wins; union of elements |
| S7 | Skewed clock (device at year ~47000) | HLC detects future stamps; spec clamp (receiver time + flag) required ✅ demonstrates hazard |
| S8 | File replaced on one device | New SHA-256 = new edition linked `derivedFrom` old; original never overwritten ✅ |

## Revisions forced by this review (documented, not silently adopted — owner to ratify)
1. Tombstone purge = ack-based (all devices) with 180-day *minimum*, never time-only. Consequence: a permanently lost device blocks purge → add "retire device" action that acks on its behalf.
2. Collections: per-element HLC last-operation-wins, not pure OR-set add-wins.
3. Progress "furthest wins" only within comparable CFI ordering of the same edition; otherwise keep-both (already in spec, now test-locked).
HLC+UUIDv7 verdict: sound *if* HLC is implemented with persisted last-value and the future-clamp; UUIDv7 leaks creation time (minor privacy note, acceptable locally).
