# Research-backed implementation roadmap

Status: proposed; current research is source/docs analysis, not a tested competitor teardown. PR #7 stays draft. Do not copy PR #9, merge or modify Lore. See [comparison](application-comparison.md), [engines](format-engine-research.md), [catalogue](library-architecture-research.md), [storage](cloud-storage-research.md), [audio](audiobook-research.md), [licensing](dependency-and-licensing-audit.md).

## Ranked decisions and stage gates

| Priority | Architecture / adopt / keep / replace | Compatibility risk and exit tests |
|---|---|---|
| P0 data safety | Implement read-only accounting of all app-owned roots before any eviction. Then design reservations/leases and Drive states as described in cloud dossier; keep journal, source verification and originals. Drive-first is a target; current code is local-only. Coordinate shared storage/lifecycle ownership with PR #9. | No silent delete; collect aggregate stage/cache/covers/originals, active leases, concurrent copies and process death; fake Drive plus consented live Drive tests. Policy, scope and user budget require product agreement. |
| P0 reader correctness | Keep Readium EPUB and Android PDF renderer; diagnose intermittent EPUB saved-location and HTML WebView thread failures with non-sensitive diagnostics and reproducible stress tests. Versioned format-specific locator envelope, not a universal pixel/page. | Preserve existing persisted records, add rollback/migration fixtures, independently authored EPUB/PDF, offline, rotation, true force-stop. Don't weaken assertions. |
| P1 document engine decision | Benchmark libmobi (DRM disabled, LGPL review) vs existing KF7; benchmark java-mammoth vs DOCX parser. Isolated worker, bounded output, private resource resolver. Replace only on corpus parity; keep original and map anchors. | ABI/APK/RAM/CPU limits; malicious files and CVEs; source hashes, quality/fidelity and safe links; tests for old bookmark restoration. AZW3 remains unsupported until actual rendering verified. |
| P1 catalogue | Adapt calibre work/file distinction using current Room; one work can explicitly attach multiple independently versioned files. Preserve imported metadata and user overrides; avoid automatic title-based merge. | Coordinate with PR #9; tested Room migration and rollback, collections/bookmarks/progress/covers and duplicate/edition cases. |
| P1 audio | Keep Media3 session service, enhance track identity, marker UX, resumable reconciliation; compare Readium audio module without mandatory replacement. | No regression to single-track; emulator API 29/33 plus real headset, calls, lock-screen, codec and reboot tests. |
| P2 cloud | Add Drive adapter after auth, user consent, source-verification and quota state machine accepted. Never claim distributed last-writer-wins correctness from local `PositionClock`. | Partial uploads, two-device divergent edits, auth expiry, duplicates, stale remote, offline and eviction race tests. |
| P2 DOCX/HTML | Improve semantic anchor and accessible settings while respecting standalone vs folder-bundle security. | No cross-book access/network/scripts; force-stop, text selection, fonts, malformed ZIP and resource bounds. |

## Highest-value next change and why not a rewrite

The source review found **no aggregate local budget** despite 512 MiB imports, 128 MiB HTML expansion and 768 MiB audio expansion. The highest-value next milestone is **read-only storage inventory plus a tested accounting contract**, followed by budget reservations with no automatic deletion. Its ownership must be coordinated with lifecycle work and active local changes; a partial counter presented as an enforced budget would be unsafe. A read-only snapshot was added in `StorageInventory.kt` and exposed from the shelf. It counts `filesDir` originals (including retained stages), covers, other files and `cacheDir` without deleting anything; it avoids symlinks and labels truncated scans incomplete. Database, preferences and filesystem overhead are excluded, concurrent writes can change results, and this is not a global budget or an accounting ledger. The ledger, eviction, Drive adapter and new engine are not implemented. Do not silently modify original files or existing Room state to make space.

## Delivery protocol

1. Publish dossier and review licensing/security/ownership. Freeze dependency versions and record source/ABI sizes.
2. Run tiny prototypes in isolation; measure peak disk/RAM/time and compare offline fixtures. Keep source unmodified; no cloud conversion of private content by default.
3. Implement behind adapters with fallback and explicit capability reporting; migrate lazily/reversibly.
4. Focused parser and journey suites, then HTML/EPUB/PDF/document/audio/foundation; record exact commit, runs and failures. Add real devices separately.
5. Promote only after safe legacy restoration and resource-budget invariants pass. Regularly refresh this dossier as upstream and Android APIs change.

## First implementation and CI evidence

`d0f87b6` adds the read-only shelf inventory and tests; `038514f` adds a dedicated offline emulator workflow. [Storage run 47616310635](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47616310635) **failed** waiting for the inventory result. Diagnostic-only commit `45305ed` did not change application behavior or weaken the assertion; [storage run 47616671975](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47616671975) **passed** unit tests, APK builds and the API 29 offline library journey. The earlier timeout remains unexplained; a later pass is not a fix or proof of reliable operation.

The shared baseline already had a failing HTML Looper assertion in [47614205452](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47614205452) and [foundation 47614205458](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47614205458); the same assertion failed in [HTML 47616672003](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47616672003). The workspace contains divergent local versions of the corresponding HTML/audio files; those were preserved and not included in this work. The storage snapshot is approximate and read-only; it does not implement budget enforcement or Drive sync.
