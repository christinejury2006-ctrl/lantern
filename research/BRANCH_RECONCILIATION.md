# Branch reconciliation — research vs PR #7 (2026-12-02)

## Facts (inspected, not assumed)
| | Branch | Head | Content |
|---|---|---|---|
| Research (this branch) | `arena/40b9abbf-lantern` | `88f85ce` on top of base `1bfd1ba` | `research/` only: 27 files, +525 lines |
| Crimson implementation | `arena/a383a1e2-lantern` (PR #7, OPEN, MERGEABLE vs main) | `2fadc1d` on same base `1bfd1ba` | `crimson/` Android project + `docs/crimson/`: 29 files, +775 lines |
| Common base | `main` @ `1bfd1ba` | — | Appropriate: both branched from it independently, neither has diverged from main since (main has not moved) |

## Missing from each other
- PR #7 lacks all of `research/`; this branch lacks all of `crimson/` and `docs/crimson/`. **No file overlaps, no conflicting edits** — the two change sets are disjoint by directory (`research/` vs `crimson/`+`docs/crimson/`), so a future merge is expected to be conflict-free *textually*. That does not make it automatically correct *semantically*.
- Semantic divergences to resolve at merge time (documented, not merged):
  1. PR #7's `LocalLibrary.kt` uses Room DB `crimson-library.db`, schema v1, `exportSchema=false`, book files copied to `filesDir/originals/<uuid>` with `relativePath = id` — no manifest, no checksums in a portable format, no provider abstraction yet. This is compatible with the two-plane design only if the portable-manifest layer (PORTABLE_DATABASE_SPEC.md) is added on top; Room DB itself must not become the shared artefact.
  2. PR #7 phase-0 audit proposes Drive folder + Firestore plan that Assignment 03 §9 now defers (no cloud sync yet). Its Firestore draft rules exist under `crimson/firebase/` — untouched here.
  3. PR #7's reader is a provisional PDF/TXT/HTML prototype; the Foliate PoC in `research/foliate-poc/` is deliberately not wired in, pending the comparison gate (FOLIATE_ANDROID_POC.md).
  4. PR #7's competitive review (`docs/crimson/research/competitive-review.md`) is superseded in depth by `research/` but not contradicted on facts checked.

## Recommendation
Do **not** merge yet (per instructions). When authorised: merge `arena/40b9abbf-lantern` into the PR #7 branch (not vice versa — PR #7 is the implementation line), then apply PORTABLE_DATABASE_SPEC and SYNC_CONFLICT_MODEL as Phase-1 changes to `crimson/`. Lore isolation confirmed: neither branch touches `app/`, root Firebase config, or Lore signing.
