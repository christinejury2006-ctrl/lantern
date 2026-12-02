# PRE-IMPLEMENTATION GATE — verdict

## **CONDITIONAL PASS**
Implementation may begin **only** on: local library (Room schema with exportSchema=true, content-addressed import, reconciliation scan), portable backup/restore per PORTABLE_DATABASE_SPEC with the Assignment-04 revisions, TXT/PDF-prototype continuation, and the Foliate-vs-Readium Android comparison spike. Everything else is gated below.

## Blockers (severity / evidence required to close)
| # | Blocker | Severity | Closes when |
|---|---|---|---|
| B1 | No Android execution exists anywhere (no JDK/SDK in sandbox; PR #7 also unbuilt) | **Critical** | Foliate checklist + Crimson build run on device/emulator, results recorded in FOLIATE_ANDROID_VERIFICATION.md |
| B2 | Foliate vs Readium undecided; MOBI/AZW3/fixed-layout quality unknown | High | Same-corpus comparison on Android (EPUB+MOBI+AZW3+fixed-layout samples) |
| B3 | Sync policy revisions (ack-based tombstones, per-element collections) unratified; `stateStore.ts` still implements retired global LWW | High | Owner ratifies SYNC_CONFLICT_TEST_MATRIX revisions; extraction code updated or marked superseded |
| B4 | DOCX converter unchosen (structure preservation unproven; Pandoc GPL boundary) | Medium | Converter picked, heading/table/image/link fixtures pass |
| B5 | Backup-during-import skew unhandled in spec | Medium | PORTABLE_DATABASE_SPEC amended (write-pause snapshot) + test added |
| B6 | All performance data is sandbox-synthetic | Medium | 10k corpus rerun on a mid-range Android device |
| B7 | Audiobook (Media3) design untested incl. background rules | Low | Playback spike on device |

## Explicit non-goals reaffirmed
No merge of PR #7 or branches; no Lore changes; no cloud sync, subscriptions, server, automatic deletion; no BookOrbit code. **Not a PASS:** documents and sandbox tests, however green (backup 10/10, sync 9/9, scale to 100k), cannot substitute for B1/B2 Android evidence.
