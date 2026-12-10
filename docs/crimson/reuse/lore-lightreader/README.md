# Lore reuse and LightReader research

**Research baseline:** Crimson PR #7 `2355a07e359723d67e896f173ba29a52de137648`; Lore root application at its shared base `1bfd1ba6e0f687d42527cda5912f6fb38e7af169`; PR #9 `5b144d81062f58e6db0081232e608bc63276d07b`, based on PR #7. These are source snapshots, not merged designs. The repository was shallow; 60 additional commits of main history were fetched for context, not an exhaustive history audit. All source paths in these notes are repository-root relative; line numbers refer to the baselines named here.

**Scope:** active book formats PDF and EPUB only. Existing code for other formats is not a recommendation to activate or expand those formats. Audiobook is addressed only as a later completion priority. This is a research deliverable, not a subsystem rewrite or authorization to alter PRs #9, #10 or #11.

- [Lore implementation inventory](lore-inventory.md): implementations, internal mechanisms, test coverage and gaps.
- [LightReader APK investigation](lightreader-evidence.md): recovered artifact and strictly static observations.
- [Reuse matrix and integration sequence](reuse-matrix-and-sequence.md): decisions, PR #7/#9 collision map and acceptance boundaries.
- [Architecture, licensing and risk](architecture-licensing-risks.md): models, rights and incompatible assumptions.

**Evidence labels:** Source = implementation exists in the pinned source, not necessarily tested; Test = named automated test exists, without claiming it passed here; CI = linked run completed successfully; Static APK = archive/manifest/DEX inspection, not proof that a user can execute or see a feature. No LightReader runtime, physical device, Google account, Drive service, or Lore build was exercised for this assignment. [Previously executed Crimson emulator evidence](../../pending-write-process-death-evidence.md) is from `37fc1cac116a489836acb352cc4f355924d10bef`, whose code is unchanged by report-only commit `2355a07`.

**Decision rule:** adapt independently useful behavior and test cases only after confirming rights and the Crimson ownership boundary; do not make Crimson depend on the Lore app, copy LightReader implementation/assets/data schemas, or use undocumented server behavior. Preserve PR #9's storage and migration ownership, PR #10's annotation adapter and PR #11's sidecar work.
