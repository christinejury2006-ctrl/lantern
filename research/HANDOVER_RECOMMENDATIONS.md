# Research handover — what is validated, what is not (Assignment 05 close)

## Sufficiently validated → hand to Crimson development workstream
1. **Two-plane storage + content-addressed files + portable backup format** — executed: backup/restore matrix 10/10, backup-during-import 6/6 (incl. kill-mid-import and kill-mid-backup). Start conditions: Room `exportSchema=true`, snapshot on separate connection, manifest-last rule.
2. **Sync conflict specification** — ratified at spec level with executed policy tests (tombstone acks/retirement/fencing 7/7, collections per-element HLC 5/5, plus Assignment-04's 9/9). `stateStore.ts` global-LWW merge is superseded by SYNC_CONFLICT_MODEL.md — update or mark deprecated before any reuse. *Specification only: no sync transport is designed or authorised here.*
3. **SQLite capacity** — sandbox-validated to 100k books; not a risk.
4. **Licence boundaries** — upstream Foliate MIT usable; BookOrbit AGPL fork permanently excluded; Readium BSD-3 clean.

## Not validated → remain blockers for the development workstream
- **B1 (Critical):** zero Android execution. Needs JDK17/SDK34 device run: Crimson build + Foliate PoC checklist.
- **B2 (High):** production reader choice (Foliate vs Readium) — same-corpus on-device spike.
- **B4 (Medium):** DOCX converter selection + structure fixtures.
- **B6 (Medium):** on-device performance rerun.
- **B7 (Low):** Media3 audiobook spike.
Backup-during-import skew (A04-B5) is **closed** by this assignment's PoC (atomic snapshot semantics + manifest-last).

## Boundaries honoured
Research/PoCs only; no app implementation, no sync, no reader integration, no merges, Lore untouched, no Android claims without Android execution.
