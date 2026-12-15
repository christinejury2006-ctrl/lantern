# PR #22 phone-testing plan (proposal — nothing built or installed without approval)

Status: **proposal only**. No APK is built, installed, or signed under this document, the
permanent signing key is not touched, and neither PR is merged. Four activities are gated on
separate, explicit approvals (section 4). `docs/crimson/android-phone-signing-and-migration.md`
remains the controlling runbook for anything involving the installed app or the release key.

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

### Phase 1 — side-by-side clone (approval gate 1: clone testing)

- **APK**: a locally built APK of the PR #22 head with a **different application ID**
  (e.g. `com.crimsonlibrary.app.phonetest`). The build config has no `applicationIdSuffix`
  support today; a one-line test build type (or a `-P` property) would be added on the test
  branch only. The main build keeps `com.crimsonlibrary.app` unchanged.
- **Signing**: a throwaway local debug or test key. The permanent release key is **not** used
  for a clone. Because the app ID and certificate differ, the clone needs its **own** Google
  registration (an Android OAuth client for the clone package + test-cert SHA-1, and Books API
  key restrictions that accept it) — it does not inherit the production registration. See
  `google-auth-review-and-phone-test-2026-12-15.md` for the shared-service caveats.
- **Coexistence**: installs as a separate app next to the current Crimson; nothing is replaced
  or updated. Removing the clone afterwards deletes only the clone's own private data.
- **What is genuinely isolated**: the app-private data of the two packages. The clone cannot
  read or write `com.crimsonlibrary.app`'s Room database, files, or preferences.
- **What is NOT isolated — do not call the clone "zero-risk"**:
  - **Shared Google services on the device**: the account picker offered by Play services can
    surface every signed-in account, including the real one. Selecting the wrong account is the
    main hazard.
  - **Same Google Cloud project**: `drive.file` visibility applies to objects created through
    the project's clients. A clone pointed at the **real** account could see, restore, or
    overwrite project-created backup objects (the production `Crimson Library` folder). The
    disposable account is a strong safeguard against this — not an automatic property of the
    clone.
  - **Device-shared surfaces**: notifications, clipboard, network conditions, and shared
    storage where applicable.
  The disposable-account + test-book rules in the Google-test document are the mitigations;
  they reduce the blast radius deliberately, they do not make the exercise risk-free.
- **Data/settings affected**: only the clone's own sandbox. The installed app's Room data,
  originals, covers, reader settings, Drive authorization, and the Lore app (separate app and
  Firebase identity) are untouched **as app-private data**; shared-service state (above) is the
  residual exposure.
- **What it covers**: device-gap items 1–4 above using seeded/imported test books.
- **What it does not cover**: the in-place upgrade path, installed-data preservation, and
  behavior of the real app ID with real data.

### Phase 2 — in-place update of the real app (approval gates 2 and 3: replacement build, installation)

- **APK**: a release APK of the approved head, built with `applicationId com.crimsonlibrary.app`
  and signed with the **existing long-lived release key** (the key at
  `~/.config/crimson/signing/crimson-release.p12` per the runbook; provisioned by
  `crimson/ci/provision-release-signing.sh`). The permanent key is used as-is: not rotated,
  regenerated, or changed.
- **Installed-signature inspection: skipped by your decision.** The runbook's section-2 audit
  (pull the installed base APK and `apksigner verify --print-certs` it) will not be performed.
  Consequences, stated plainly:
  - The installed certificate digest, versionCode, and debuggable state are **unrecorded**; a
    candidate-APK-vs-installed-certificate match cannot be confirmed before install time.
  - A mismatched update attempt at install time is **non-destructive**: Android rejects it
    (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`) and leaves the existing app and its data untouched.
    What is lost by skipping the audit is foreknowledge and the audit record, not data safety
    at that step.
  - Without the audit, the runbook's Path A/B decision (does the installed private key exist?)
    is also unresolved; the Drive checkpoint below remains the primary data safeguard.
- **Coexistence**: it updates the installed app in place, keeping `/data/data`. PR #22 changes
  no Room schema and no import/storage code, so no migration is expected; the storage-inventory
  CI job and a before/after shelf checklist are the evidence.
- **Rollback reality — do not overclaim either versionCode choice**:
  - *Equal version codes*: a same-signature reinstall in the reverse direction is typically
    permitted by `pm install -r` install mechanics (varies by Android version/OEM). This is
    **not** a guarantee of safe rollback: rollback safety is a **data-compatibility** question
    (can the older build read what the newer build wrote — Room schema expectations,
    preference/serialized formats?), and that compatibility is untested for this pair of
    builds. An equal versionCode makes the reinstall *permitted*, not *safe*.
  - *Greater version code*: matches the runbook's update rule and the real release shape, and a
    rollback to the previous build is a blocked version downgrade.
  - In both cases the real mitigation is the same: complete the Drive checkpoint first (runbook
    section 1), remembering its blind spots (reader display preferences and notification state
    are **not** covered; `allowBackup="false"` rules out Android backup), and expect forward-
    fix rather than rollback as the recovery path.
- **Data/settings at risk if something goes wrong**: everything private to
  `com.crimsonlibrary.app` (Room, originals, covers, preferences).

## 2. Hazards this plan refuses

1. Never uninstall `com.crimsonlibrary.app`, clear its storage, or press **Remove local copy**
   as part of testing (runbook stop conditions).
2. Never install any APK with a different signing certificate over the real app; never "fix" a
   rejection by uninstalling first.
3. Never generate, rotate, or replace the permanent signing key; the CI ephemeral key never
   establishes the phone's key.
4. Never run a restore rehearsal by deleting local copies on the only current install —
   recovery is tested on a separate install (runbook rule).
5. No APK of this plan is distributed, uploaded, or committed; any Phase 2 artifact is built
   and held locally.
6. The clone is never described as risk-free; the disposable-account rules are always applied
   to it (see the Google-test document).

## 3. Suggested phone checklist (Phase 1 unless marked)

1. Visual parity pass against the walkthrough videos: shelf (canopy, glass cards, progress
   lines, petal density/colour), reader (top bar, progress track/thumb, sheets, tabs).
2. TalkBack walkthrough: focus order through shelf and reader, announcements for
   Library/Add bookmark/Reading progress, tab labels, touch exploration of the cards.
3. Petal drift and page-flip feel over several minutes; note any jank.
4. Font size 1.5–1.6 in Android settings + split-screen at 320dp-equivalent width.
5. Look at an empty row cell (one-book shelf row) for the screencap artifact.
6. Targeted restore check: edit a book's details, save, background the app, force-stop it,
   reopen — confirm position and edits restore (covers the unexplained CI restore miss).
7. (Phase 2 only, after gates 2 and 3) update-install over the real app, then compare the shelf
   checklist, bookmarks, positions, and settings against the pre-install state.

## 4. Approval gates — four, each separate

1. **Clone testing** — build and install the clone and run section 3 (plus the Google-test
   document's steps if desired).
2. **Replacement build** — build the Phase 2 release APK with the existing permanent key.
3. **Installation** — install that APK as an in-place update of the real app.
4. **Merge** — merging PR #22 into PR #20, and PR #20 into main.

Nothing is approved yet: no builds, no installs, no merges. Deleting any test artifact (Drive
objects, test book, clone, account grants) additionally requires its own explicit approval.
