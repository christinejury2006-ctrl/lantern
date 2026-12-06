# Core library and storage acceptance matrix

Status is measured against actual latest PR #7 head, not historical functionality. As of inspection, `fffb0c9` integrated CI [47682590913](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47682590913) was running. Neither gate is accepted. Existing source/tests or a historical pass do not imply current-head or physical-device acceptance.

## Gate A — core library

| Requirement | Tests / evidence | Status |
| --- | --- | --- |
| Import supported book | `LibraryJourneyTest`, format-specific journey tests; prior document job passed on `7ffe900` | Partial; integrated suite incomplete |
| Identify format and metadata correctly | `FileInspectorTest`, `LocalImporter` and format fixtures | Partial; mixed, corrupt, unsupported/DRM corpus needed |
| Preserve identity and cover | `LibraryJourneyTest`, file SHA and database records | Partial; local inventory test failed at `7ffe900`, concurrent scroll correction unverified |
| Catalogue once, no duplicates | unique SHA index / importer and tests | Implemented; complete cross-import and cloud/restore duplicate behavior unverified |
| Display on shelf | `LibraryJourneyTest`, `Bookshelf.kt` | Failing visibility assertion on `7ffe900`; latest fix unverified |
| Open details | Audio journey | Failing at missing Listen after shelf-card tap on API 29/33; cause unknown |
| Open appropriate separate reader | PDF/HTML/document/EPUB/audio journeys | Documents passed `7ffe900`; HTML/PDF visual and audio failed; EPUB cancelled |
| Save basic reading/listening progress | `PdfJourneyTest`, EPUB position tests, `AudioJourneyTest` | Partial; current-head completion not shown |
| Close/reopen retains book and progress | force-stop/position tests | Historical focused evidence; current full suite cancelled or failing |
| Search imported books | `LibraryJourneyTest` | Search returned matching node but display failed; scroll fix pending verification |

## Gate B — core storage

| Requirement | Tests / evidence | Status |
| --- | --- | --- |
| Upload to Drive | cloud provider/transfer code and tests | Implemented in part; live-account end-to-end not demonstrated |
| Verify remote size and SHA-256 | provider/integrity logic | Intended contract; real remote verification not accepted |
| Offload only after verification | storage lifecycle logic | Safety under interruption and races unverified |
| Open cloud-only book after retrieval | cloud/open paths | End-to-end unavailable, authentication and cache lifetime unverified |
| Open cached book offline | local reader fixtures | Focused local offline tests are not a cloud-cache lifecycle test |
| Unavailable cloud-only book without crash | UI/availability paths | Device/account acceptance unverified |
| Recover interrupted uploads/downloads | transfer records and recovery logic | Complete worker/retry/re-auth/process-death guarantees unproven |
| Fresh install/new phone restores catalogue/files | manifest/restore implementation | Complete live fresh-device round trip unproven |
| Metadata, covers, progress and file identity retained | DAO, manifests and format locators | Full multi-format backup/restore round trip unproven |
| Account isolation and no duplicate entries | cloud account and digest handling | Switch-account, multi-device and duplicate cases unproven |

A passing acceptance requires specific automated or safely executed account/device evidence on the **actual latest head** for every row, including fault injection and retention of original files on failure. See [investigation](../investigation/failure-root-cause-report.md) and existing storage design docs for prerequisites. No cloud tests or production account modifications were performed in this pass.
