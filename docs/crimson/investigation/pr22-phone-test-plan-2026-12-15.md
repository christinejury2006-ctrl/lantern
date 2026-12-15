# PR #22 phone-testing plan (proposal — nothing built or installed without approval)

Status: **proposal only**. No APK is built, installed, or signed under this document, the
permanent signing key is not touched, and neither PR is merged. Every step below is gated on
explicit user approval. This plan applies to the PR #22 head (`f456664`, CI 13/13 green);
`docs/crimson/android-phone-signing-and-migration.md` remains the controlling runbook for
anything involving the installed app or the release key.

## 0. Green CI checks vs physical-phone verification (keep these separate)

Verified in CI on the PR #22 head (emulators, 13/13 jobs green):

| Area | CI evidence |
| --- | --- |
| Shelf layout, glass cards, canopy, petal drift bounds | `shelf-layout` job: ShelfPhoneLayoutTest, FullScreenShelfEvidenceTest + screenshot evidence |
| Reader chrome semantics (descriptions, labels, 48dp targets) | AdaptiveLayoutAndSemanticsTest in `epub-location` and the broad suite |
| Reader operable at 320x568dp window + 1.5x fonts | AdaptiveLayoutAndSemanticsTest (`OK (3 tests)`) |
| Shelf large-font (1.6x) non-overlap | AdaptiveLayoutAndSemanticsTest (broad suite) |
| Highlights, navigation, saved position, bookmarks | EpubAnnotationJourneyTest, EpubReaderJourneyTest, RealEpubJourneyTest loop x8 |
| Edit/search/restore journeys | LibraryJourneyTest (incl. the new dialog-close assertion) |
| Offline behavior, storage inventory | `splash-offline`, `storage-inventory` jobs |
| Splash video bytes unchanged | check_splash_resources.py SHA-256 pin + SplashVerificationTest |
| JVM suites (motion, catalogue, formats) | `build` job |

**Not** verified by CI — needs a physical phone:

1. TalkBack behavior: announcements, focus order, touch exploration (CI proves the semantics
   exist, not how the screen reader behaves).
2. Motion and rendering quality on real hardware: 144-fleck petal drift smoothness on low-end
   devices, reader page-flip feel against the walkthrough videos (CI captures transition frames;
   no exact-curve match is claimed).
3. The faint rounded-rect shading seen only in emulator screencaps in empty grid cells.
4. Large-font and split-screen rendering on a real panel (CI emulates a 320x568dp window).
5. The in-place upgrade path and installed-data preservation (CI keys are ephemeral and do not
   establish the phone's signing key).
6. Performance/thermal behavior over a longer session.

Unexplained CI failures remain documented in
`docs/crimson/investigation/pr20-followup-2026-12-14.md` (two exit-137 step kills, one
"Position quote not visible" restore miss, one 12s storage-inventory failure) — none claimed
fixed. The restore miss is the one with a phone-testable signature: it is worth re-running the
edit → save → reopen → position-restored sequence on the phone as a targeted check.

## 1. Which APK, which signing, which coexistence — two phases

### Phase 1 — side-by-side clone (recommended first; zero risk to the installed app)

- **APK**: a locally built APK of the PR #22 head `f456664` with a **different application ID**
  (e.g. `com.crimsonlibrary.app.phonetest`). The build config has no `applicationIdSuffix`
  support today; a one-line test build type (or a `-P` property) would be added on the test
  branch only. The main build keeps `com.crimsonlibrary.app` unchanged.
- **Signing**: a throwaway local debug or test key. The permanent release key is **not** used for
  a clone; CI's ephemeral key is irrelevant here. Because the app ID differs, the clone has no
  signature interaction with the installed app at all.
- **Coexistence**: **yes** — installs as a separate app next to the current Crimson; nothing is
  replaced or updated. Removing the clone afterwards (`adb uninstall com.crimsonlibrary.app.phonetest`)
  deletes only the clone's own data.
- **Data/settings affected**: only the clone's own empty sandbox (its own Room database,
  preferences, and files). The installed app's Room data, originals, covers, reader settings,
  `reader-state`/`epub-reader-settings` preferences, Drive authorization, and the Lore app with
  its separate Firebase identity are all untouched.
- **What it covers**: device-gap items 1–4 above (TalkBack, motion, visuals vs the videos,
  large-font and split-screen, the empty-cell artifact) using seeded/imported test books.
- **What it does not cover**: the in-place upgrade path, installed-data preservation, and
  behavior of the real app ID with real data. Those belong to Phase 2.

### Phase 2 — in-place update of the real app (only with explicit approval; matches the agreed release step)

This is the same operation the release sequence performs after the merges ("build signed APK"),
run earlier purely to verify it.

- **APK**: a release APK of the approved head, built with the same `applicationId
  com.crimsonlibrary.app` and signed with the **existing long-lived release key** (the key at
  `~/.config/crimson/signing/crimson-release.p12` described in
  `docs/crimson/android-phone-signing-and-migration.md` and provisioned by
  `crimson/ci/provision-release-signing.sh`). The permanent key is used as-is: not rotated,
  regenerated, or changed.
- **Signature precondition**: `apksigner verify --print-certs` on the candidate must show the
  same `Signer #1 certificate SHA-256 digest` as the installed APK audit report. If it differs,
  **stop** — Android would reject the update, and the only workaround (uninstall first) deletes
  the private data.
- **Coexistence**: **no** — it updates the installed app in place. That is the point: the update
  keeps `/data/data` (Room, originals, covers, preferences) and verifies PR #22 preserved them.
  PR #22 changes no Room schema and no import/storage code, so no migration is expected; the
  storage-inventory CI job and a before/after shelf checklist are the evidence.
- **Data/settings at risk if something goes wrong**: everything private to `com.crimsonlibrary.app`.
  Mitigations, in order: complete the runbook's Drive checkpoint first (library organization,
  listening queue, per-book manifests — note reader display preferences and notification state
  are **not** covered by that checkpoint); `android:allowBackup="false"` means Android backup is
  not a recovery path; a rollback to an older build is a version **downgrade** and is blocked,
  so the rollback reality is "install a fixed build forward" or, worst case, uninstall + Drive
  restore (which is lossy for the uncovered settings).
- **Open decision for the user** (do not guess): versionCode of the test build.
  - *Greater than installed* — matches the runbook's update rule and the real release shape, but
    rollback to the previous build is a blocked downgrade.
  - *Equal to installed* — `adb install -r` with the same certificate is a reinstall in both
    directions, so rollback stays data-safe; it deviates from the runbook line "its versionCode
    must be greater".

## 2. Hazards this plan refuses

1. Never uninstall `com.crimsonlibrary.app`, clear its storage, or press **Remove local copy**
   as part of testing (runbook stop conditions).
2. Never install any APK whose signing certificate differs from the installed digest over the
   real app; never "fix" that by uninstalling first.
3. Never generate, rotate, or replace the permanent signing key; the CI ephemeral key never
   establishes the phone's key.
4. Never run a restore rehearsal (deleting local copies to test Drive restore) on the only
   current copy — the runbook requires a separate test install/device for that.
5. No APK of this plan is distributed, uploaded, or committed; any Phase 2 artifact is built and
   held locally.

## 3. Suggested phone checklist (Phase 1 unless marked)

1. Visual parity pass against the walkthrough videos: shelf (canopy, glass cards, progress
   lines, petal density/colour), reader (top bar, progress track/thumb, sheets, tabs).
2. TalkBack walkthrough: focus order through shelf and reader, announcements for
   Library/Add bookmark/Reading progress, tab labels, touch exploration of the cards.
3. Petal drift and page-flip feel over several minutes; note any jank (item 2 of the phone list).
4. Font size 1.5–1.6 in Android settings + split-screen at 320dp-equivalent width.
5. Look at an empty row cell (one-book shelf row) for the screencap artifact (item 3).
6. Targeted restore check: edit a book's details, save, background the app, force-stop it,
   reopen — confirm position and edits restore (covers the unexplained CI restore miss).
7. (Phase 2 only, after approval) update-install over the real app, then compare the shelf
   checklist, bookmarks, positions, and settings against the pre-install state.

## 4. Approval gate

Phase 1 needs approval to add the test build type and build/install the clone. Phase 2 needs a
separate, explicit approval that names the versionCode decision. Merging PR #22 into PR #20, and
PR #20 into main, remain blocked on the user's explicit instruction in every case.
