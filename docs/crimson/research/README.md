# Crimson reader and storage research index

Evidence labels: **runtime** = actually exercised; **static** = artifact contents, not behavior; **official** = vendor or project documentation; **inference** = hypothesis needing tests. Do not copy proprietary code, assets, databases or undocumented protocols. Keep original APKs out of Git.

- [Selected Drive inventory](apk-inventory.md) — seven relevant package archives, their hashes, scope and inspection gaps.
- [LightReader 1.7.2.3](lightreader-1.7.2.3/README.md) — format-specific static findings and rights limits.
- [BookFusion 2.25.1](bookfusion/README.md) — existing artifact evidence and official behavioral documentation.
- [Librera](librera-unverified/README.md), [KOReader](koreader-unverified/README.md), [Voice](voice-unverified/README.md), [Moon+](moonreader-10.8/README.md), [ReadEra](readera-26.12.04/README.md) — inventory and explicit investigation gaps.
- [Audiobook engine decision](audiobook-engine-decision.md) and [earlier audiobook research](audiobook-research.md).
- [Recommendation failure recovery](recommendation-failure-recovery.md) — distinguishes exhausted results from partial network failure and records test gaps.
- [Heavy-book comparative evidence and adaptation](heavy-book-evidence-and-adaptation.md) — seven apps, current Crimson constraints, added tests and benchmark gaps.
- [Heavy-book rendering and comic-reader investigation](heavy-book-rendering-and-comics.md) — LightReader/BookFusion evidence, performance benchmark protocol, CBZ/CBR design.
- Public-source deep dives: [KOReader](koreader-unverified/heavy-books-public-source.md), [Librera](librera-unverified/heavy-books-public-source.md), [Voice](voice-unverified/heavy-audiobooks-public-source.md). These revisions are not established matches for the supplied APKs.
- [Architecture comparison](application-comparison.md), [storage research](cloud-storage-research.md), [licensing](dependency-and-licensing-audit.md).
- [Current acceptance matrix](../acceptance/core-library-storage-matrix.md); [CI failure investigation](../investigation/failure-root-cause-report.md); [consolidation audit](../consolidation-audit.md).

Presence of an archive or component does not establish provenance authenticity, functionality, interoperability, or license. Findings are research inputs and acceptance-test ideas, not authority to reuse binaries or implementation.
