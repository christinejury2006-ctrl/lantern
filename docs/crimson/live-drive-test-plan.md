# Live Google Drive test plan (prepared, not executed)

Status: **prepared only.** No live Drive call has been made from this branch. The plan is
written so a human can run it against a **disposable test account** and a **disposable book**,
and so that no real library or Drive file is at risk.

## Non-negotiable safety rules

1. Use a **throwaway Google account** created for this test. Never the owner's primary account,
   never an account holding personal files.
2. Use a **generated fixture book** (the repo's EPUB/PDF fixtures or a freshly generated file).
   Never a real book from the owner's library.
3. The app only ever writes under its own Drive folder (`GoogleDriveV3Gateway.ensureFolder()`).
   Record that folder id **before** any deletion step and confirm every object to be deleted has
   that folder as its parent.
4. Delete **only** objects that this test run created, identified by their object id, and only
   after the owner has approved the deletion list in writing.
5. Before every destructive phase: list the folder contents, save the listing, and diff it
   against the objects created by the test. If the diff is not empty, stop.
6. Do not run this against a device that is signed into a personal Google account.

## Preconditions

- Device or emulator with Google Play services and a Google account sign-in flow (API 29 is the
  supported emulator baseline; API 33 for notification behaviour).
- The debug APK from CI (`crimson-phase0-debug` artifact) installed via `adb install -r`.
- `adb logcat` capture running, filtered on `Crimson|GoogleDrive|LibraryPurge`.
- Network enabled only during the Drive phases; `crimson/ci/disable-emulator-network.sh`
  disables it again for the offline phases.

## Phases and expected evidence

| # | Phase | Action | Expected evidence |
| --- | --- | --- | --- |
| 1 | Clean start | Fresh install, authorize Drive | Zero objects in the Crimson folder; `driveStatus` shows authorization only |
| 2 | Upload | Back up the disposable book | Exactly three objects: original, `manifest:<bookId>`, `cover:<bookId>` (cover only if the book has one); app reports verified backup |
| 3 | Discovery | Second install, same account, run discovery | Catalogue entry appears metadata-only; no local original is written; cover restored |
| 4 | Restore | Open the cloud-only entry | Payload downloads, hash verifies, cache reused offline afterwards |
| 5 | Permanent delete (happy path) | Trash, then `Delete permanently` | All three objects gone from the folder; local row and files gone; `driveStatus`/message reports success |
| 6 | **Partial failure** | Start delete, then revoke authorization (or cut network) after the payload is gone but before metadata | Message must say the Drive file was deleted, the book is still in Trash, and that deleting again finishes; local row/files intact; manifest/cover still present remotely |
| 7 | **Uncertain outcome** | Enable airplane mode immediately after tapping `Delete permanently` | Message must say the deletion "could not be confirmed" and claim nothing about the account; local row/files intact |
| 8 | Retry | Re-run `Delete permanently` with network restored | Purge completes; already-deleted objects are tolerated (404 treated as deleted); no duplicate objects |
| 9 | Repeat/cleanup | Re-run phases 5 and 8 on an already-clean account | No error surfaces; folder diff shows nothing extra |
| 10 | Isolation check | List the folder and compare with the phase-1 baseline | Only test-created objects changed; nothing else touched |

## Failure handling

- A phase that does not match the expected evidence is a **product finding**: capture the
  message text, a screenshot, the folder listing and the filtered logcat, then stop the run.
- Never "fix" a mismatch by deleting extra objects. The only permissible deletion is retrying the
  app's own `Delete permanently` on the object set created by this run.

## What this plan cannot substitute for

- It does not establish behaviour for the owner's real account, real library, or a real billing
  or Workspace-managed account.
- Repeated Drive-API quota/backoff behaviour, account switching mid-transfer, and interrupted
  uploads are out of scope here; they need separate scenarios before any of this is called
  accepted.
- Nothing in this plan replaces the licence review in `release-licensing.md`.

## Approval checklist before execution

- [ ] Owner approved running against a disposable account
- [ ] Disposable account created; no personal data in it
- [ ] Fixture book chosen and recorded (name + SHA-256)
- [ ] Crimson folder id recorded
- [ ] Owner approved the exact object-id deletion list (phase 5)
- [ ] Logcat + screenshots capture configured
