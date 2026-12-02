# DEVELOPMENT HANDOVER — Crimson (self-contained)

## Repository state (verified 2026-12-02, fresh inspection)
- Branch `arena/40b9abbf-lantern`, HEAD `2d9593b`. Commits: `88f85ce` (A02 research), `ace22e2`+`0fbb0d7` (A03), `8250b1d` (A04), `2d9593b` (A05), on base `1bfd1ba`.
- PR #7 (`arena/a383a1e2-lantern`, OPEN) untouched and separate; future merge direction: research → PR#7 branch, conflicts none expected textually; semantic list in `research/BRANCH_RECONCILIATION.md`.
- Lore: `git diff main...HEAD` over app/build/Firebase paths = 0 lines. Root contains only pre-existing README.md.
- All 21+ research documents under `research/`; start with `FINAL_ARCHITECTURE_RECOMMENDATION.md`, `IMPLEMENTATION_DEPENDENCY_MAP.md`, `PRE_IMPLEMENTATION_GATE.md`.

## Reproduce every result (commands run & passing at handover)
```
python3 research/verification/backup_tests.py               # 10/10 PASS
python3 research/verification/sync_tests.py                 # 9/9 (S6 superseded by sync_policy_tests C-series)
python3 research/verification/sync_policy_tests.py          # 12/12 PASS
python3 research/verification/backup_during_import_tests.py # 6/6 PASS
python3 research/verification/scale.py                      # 10k–100k, sandbox-only
cd research/extraction && npx -p typescript@5 tsc -p tsconfig.json && node tests/smoke.mjs  # SMOKE OK
```
⚠️ `sync_tests.py` S6 encodes the retired add-wins collection rule — retained as the historical record; the ratified rule is in `sync_policy_tests.py` + SYNC_CONFLICT_MODEL.md (Assignment 05 section). Extraction `stateStore.ts` global-LWW merge is likewise superseded — do not reuse as-is.

## Verdicts (no blanket PASS)
| Area | Verdict |
|---|---|
| Architecture | **PASS (design)** — decisions execution/source-backed at spec level |
| Local storage & backup | **PASS (sandbox-verified)** — Android/Room path still to be exercised |
| Sync specification | **CONDITIONAL PASS** — spec ratified & test-locked; transport undesigned, unauthorised |
| Reader | **FAIL / UNVERIFIED** — no Android execution; choice must follow ANDROID_READER_TEST_PROTOCOL.md |
| Formats | **CONDITIONAL** — TXT ready by design; EPUB/PDF/MOBI/AZW3/HTML/audio Experimental; DOCX Blocked |
| Android performance | **FAIL / UNVERIFIED** — all numbers sandbox-synthetic |

## Cautions
Never copy BookOrbit code (AGPL). Never share a live Room DB between devices. Never snapshot from the transaction connection. Manifest-last, staging-swap restores. No sync/subscriptions/server without separate authorisation. Reader decision only from the protocol's device data.
