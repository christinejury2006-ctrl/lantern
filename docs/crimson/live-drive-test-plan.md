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

## Phase detail: partial failure (phase 6) and retry (phase 8)

These two phases are the reason the plan exists: they are the cases an emulator suite can
only simulate and the ones where a wrong message would mislead a user about their own
cloud data.

### Messages the app must produce (from `LibraryPurge.kt`, current head)

| Situation | Required message |
| --- | --- |
| Remote delete raised, nothing confirmed removed | "The Google Drive copy could not be confirmed deleted (…). Nothing on this device was removed; delete again to retry — a copy that is already gone counts as deleted." |
| Book file gone, catalogue entry or cover not | "The Google Drive book file was deleted, but its catalogue entry or cover was not (…). The book is still in Trash and everything on this device is intact; delete it again to finish cleaning up Drive." |
| Drive copy gone, local removal failed | "The Drive copy is already deleted, but the book could not be removed from this device (…). It is still in Trash; delete it again to finish." |

Any message that says "nothing was removed" while the account is already missing the
book file is a **defect**, not a wording preference. `LibraryPurgeTest` pins these three
branches with fakes; this plan checks them against a real Drive account and a real token
revocation.

### Phase 6 — induce a partial failure without harming anything

1. Record the folder listing and the three object ids from phase 2 (`original`,
   `manifest:<bookId>`, `cover:<bookId>` if present).
2. Open the item in Trash and tap `Delete permanently` (test tag
   `book-delete-permanently`).
3. While the confirmation is in flight, revoke the app's Drive access: Google account →
   Security → Third-party apps → Crimson → Remove access. Revoking (not deleting files)
   is the only external change permitted in this phase.
4. Expect the "book file was deleted, catalogue entry or cover was not" message if the
   payload delete landed first, or "could not be confirmed deleted" if it did not.
   Record which one appears, with a screenshot and the exact text.
5. Re-list the folder. Nothing outside the three test object ids may have changed.
6. Do **not** retry yet; capture state first.

### Phase 7 — uncertain outcome

1. Restore authorization and network.
2. Put the emulator in airplane mode (`crimson/ci/disable-emulator-network.sh`).
3. Tap `Delete permanently`.
4. Expect a message that claims **nothing** about the account state, and no crash. The
   book must remain in Trash with local files intact.
5. Re-enable the network.

### Phase 8 — retry to completion

1. With authorization restored, tap `Delete permanently` again on the same item.
2. Expect completion with no duplicate objects and no error: an object deleted by the
   earlier attempt (HTTP 404) counts as deleted, not as a failure.
3. Re-list the folder: it must match the phase-1 baseline exactly.
4. Repeat once more on the now-clean account: the app must not report an error and must
   not create anything.

### Approval gate before any destructive step

Nothing in phases 5–9 runs until the owner answers **in writing** with:

- the disposable account address (a test account, not a personal one),
- the exact object ids that may be deleted, copied from the phase-2 listing,
- confirmation that those ids are only the disposable book's objects.

If the owner does not confirm, stop after phase 4. The default is no deletion.

### What CI already covers instead

`LibraryPurgeTest` (11 cases, API 29 emulator) pins the message matrix, the "still in
Trash" precondition, the open-reader rejection, and the local-removal failure branch with
fake gateways. The live plan adds evidence for the two things fakes cannot provide: a
real `drive.google.com` 404 during retry, and a real token revocation mid-purge.
