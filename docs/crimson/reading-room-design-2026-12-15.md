# Reading Room design implementation — 2026-12-15

This report maps the four attached "CRIMSON — THE READING ROOM" design boards (Parts 1–4) onto the
installed Android app and records exactly what was implemented on branch `arena/26a6227c-lantern`.
The boards are a web-layout specification; Crimson is the installed Android app, so each board was
mapped onto the corresponding existing screen rather than restyled superficially. Everything that
existed before (import, readers, collections, archive/trash, Drive backup, notifications, storage
tools, audio playback) is unchanged and still reachable.

## Screen-by-screen mapping

| Design board | Crimson screen | What was done |
|---|---|---|
| Part 1 — desktop architecture: sticky header, collapsible nav, hero "Where stories come alive.", "Your reading shelf" with 3D hardcovers + progress, "Recommended for you — based on your reading" shelf, footer | `MainActivity` home / `LibraryShelf` in `Bookshelf.kt` | Hero tagline added under the CRIMSON wordmark (`testTag "reading-room-hero"`); shelf keeps the existing hardback-style cards with page-edge strip, shadow and per-book progress bar; new inline `RecommendationShelf` section rendered on the Library view (see below). Android has no desktop sidebar; the equivalent navigation is the shelf-tab chip row, which now also scrolls horizontally on narrow screens so no tab is clipped. |
| Part 2 — mobile: full-bleed home, off-screen drawer, 3D book bottom sheet, breakpoints | `MainActivity` home + book detail sheet | Book tap now opens a real Material 3 `ModalBottomSheet`, bottom-anchored with rounded upper corners, a dimmed/blurred backdrop, drag/back dismissal, a scrollable details/actions body, and pinned Read/Listen + Close actions. The phone sheet is capped at 84% of the screen height. Shelf tabs (Library / **Audiobooks** / Archive / Trash) act as the collapsible navigation; all previous actions (Import, Collections, Reading Nook, notifications, storage, licences) remain in the header action flow. |
| Part 3 — immersive reader, collapsible HUD, chapters drawer, text customization | EPUB (Readium) / PDF / MOBI / comic readers | EPUB/MOBI/comic readers kept as-is; PDF opens with both its app HUD and Android system bars hidden, toggles the HUD by tap, and keeps save feedback inside the revealed controls. The original `PdfRenderer` page is retained; only an optional floral parchment frame is drawn around it. |
| Part 4 — 3D book engine states, recommendations data pipeline, tech stack, launch checklist | Shelf cards + `discovery/` package | The shelf card rendering (cover, spine/page-edge strip, shadow, shelf ledge feel, progress overlay) is the Android analogue of the CSS-3D book; interaction states map to shelf card → detail sheet → reader. The recommendations pipeline reuses the existing `GoogleBooksClient` + Lore-adapted `RecommendationEngine`; the new home shelf adds the `volumes/recommended` personalized feed when connected (locale `en_NG`) on top of subject-based queries, exactly like the Reading Nook dialog. |

## New: Audiobooks tab and shelf (explicit request)

- `MainActivity`: the shelf-tab row is now `Library / Audiobooks / Archive / Trash`
  (`testTag "shelf-view-audiobooks"`). The **Audiobooks** tab is a dedicated shelf over the same
  ACTIVE catalogue rows, filtered to `format == "AUDIO" || format == "AUDIO_BUNDLE"`, titled
  "Your audiobook shelf", with its own empty-state copy. No database change: the Room schema
  version is untouched (verified against the base commit by `crimson/tests/check_reading_room_design.py`),
  so existing installs keep their imported books, settings, progress and offline payloads.
- A **Continue listening** strip (`ContinueListeningRow`, `testTag "continue-listening"`) appears on
  the Audiobooks tab listing in-progress audiobooks (`1..99% listened`, most recent first), each with
  cover, listening progress bar and a ▶ resume button (`testTag "listen-<id>"`) that goes through the
  same verified `openBook` path as the detail dialog (cloud-only resolution, budget admission,
  notification permission), opening the existing audio player.
- `Bookshelf.kt`: on the Audiobooks tab the format filter defaults to `AUDIO`; cards already show
  "% listened" progress; bulk actions (Collections/Archive/Trash) work there too.
- The existing detail dialog already switches its primary action to **Listen** and offers **Queue**
  for audio formats — unchanged.

## New: "Recommended for you" home shelf

- New `discovery/RecommendationShelf.kt`, rendered on the Library view under the shelf header
  (`testTag "recommendation-shelf"`, title "RECOMMENDED FOR YOU" with a "G Google Recs" badge,
  `testTag "recommendation-view-all"` opens the existing Reading Nook dialog).
- Horizontally scrollable cards (`testTag "recommendation-card-<volumeId>"`): cover thumbnail,
  serif title, author, rating/category. Tapping a card opens only a validated Google Books
  preview/info link (`SafeExternalLink.isAllowed`); a preview link is never treated as a download.
- Pipeline: cache-first from SharedPreferences (24 h TTL), then a background refresh using
  `GoogleBooksClient.searchQueries(GenreCatalog.queries(...))` plus — only when the user connected
  Google Books — `volumes/recommended` with locale `en_NG`. Ranking/exclusion goes through
  `RecommendationEngine.filterAndRank`, so active/archived/trashed library works and
  saved/owned/dismissed recommendation decisions (Room `recommendation_decisions`) never reappear.
- Offline-safe by construction: the library shelf is never blocked; on failure the last good cache
  stays and a one-line note is shown. No private library data is uploaded — the shelf file contains
  no Drive code (asserted by the check script).

## Round 2 (same day): immersive PDF chrome + true phone detail sheet

Per review feedback, the PDF reader was **not** treated as complete just because EPUB controls
exist — it previously showed permanent top/bottom bars, opposite to the requested reader.

- `PdfReader.kt` opens with its **in-app HUD collapsed** (`hudVisible = false`) and hides Android
  system bars while active, configured to show them transiently by swipe. The top bar (`pdf-topbar`:
  Library, title, Contents, Marks) and bottom HUD (`pdf-hud`: zoom, page navigation, bookmark) render
  when revealed. A page tap toggles the HUD and double-tap bookmarks; pinch zoom and single-finger
  pan remain. The corner `✿ Tools` cue is the only app chrome in the collapsed render; save feedback
  stays inside the revealed HUD. Contents/Marks remain modal overlays and Go-to-page is unchanged.
  The ornamental parchment is only an outer frame: page pixels still come from the source PDF via
  `PdfRenderer`, so arbitrary page content is not replaced or restyled. Journeys reveal the HUD
  before using its controls.
- **The phone detail surface is now a genuine Material 3 `ModalBottomSheet`, not an AlertDialog.**
  It is anchored to the bottom, rounded at the top, dim/blur backed, dismissible by drag/back, and
  capped at 84% of screen height. The cover, title, author, description, progress and all secondary
  operations stay in its scrollable body; Read/Listen and Close stay pinned. The restart test
  advances Compose through the sheet transition, asserts the sheet body, persisted author, and both
  pinned actions, and compares pre/post `UiDevice` screenshots. Both frames are retained in app
  cache so CI can export them even if the visual assertion fails. This keeps the existing editions,
  collection, Drive, lifecycle, edit-cover and audio-queue actions.

## Rendered comparison against all five attached boards

I reviewed the **actual Android emulator renders**, not just hidden-control assertions. The latest
  complete five-image set is from integrated CI run `49789028356` at code head `e27d68f`; its
separate `visual-review` check `153398661927` passed and emitted all five screenshots. Each JPEG was
scaled to **320 × 640** for the GitHub annotation. They are emulator screenshots with synthetic
books/PDF data, not your phone or live Google services, and are surfaced in the check annotations
rather than committed as image assets. The integrated run passed all jobs. The screenshots were
`shelf.jpg`, `detail.jpg`, `detail-restart.jpg`, `pdf-collapsed.jpg`, and `pdf-revealed.jpg`; unlike
the earlier run `49701022352`, the latest restart capture visibly shows the open detail sheet.

| Attached board | Actual render reviewed | Honest comparison |
|---|---|---|
| Overview / brand and reader/detail callouts | `shelf.jpg`, `detail.jpg`, `pdf-collapsed.jpg` | **Partial brand direction only:** the home shows a CRIMSON serif wordmark, serif tagline, dark surface and rose accents. It does not reproduce the board's richly illustrated hero/emblem, cover art, or full ornamental system. The PDF fixture has an outer floral parchment frame, but the page inside remains white with “PDF TEST PAGE 1” and a red rectangle, not the board's finished page styling. Not a full visual match. |
| Part 1 — desktop architecture | `shelf.jpg` (phone viewport) | There is no desktop sticky 72 px header or collapsible 240/64 px sidebar in this phone app; navigation is the existing actions and tab chips. This 320 × 640 capture shows the wordmark, search/actions, tabs, a filter panel and only the tops of shelf cards; the recommendation shelf is below the viewport. It does **not** evidence the full desktop layout, footer or recommendation carousel. |
| Part 2 — mobile home, drawer, 3D book/detail sheet | `shelf.jpg`, `detail.jpg`, `detail-restart.jpg` | Both detail captures show the actual bottom sheet: rounded top, drag handle, dimmed/blurred background, fixture cover, title/author/progress, and pinned Read/Close buttons. The latest restart capture from run `49789028356` confirms the sheet is rendered after reopening the app; the earlier run `49701022352` had shown only the shelf. No drawer-open state was captured. The fixture cover is a flat red test cover rather than the board's 3D/illustrated book. In the separate `detail.jpg` capture the scroll body is below the cover, so the cover and all secondary actions are not visible together. At this phone size the sheet reaches the 84% cap (about 540 px of the 640 px render), leaving roughly 100 px of the underlying screen visible. |
| Part 3 — immersive reader and expanded controls | `pdf-collapsed.jpg`, `pdf-revealed.jpg` | **Both states are visibly rendered:** the collapsed capture has the source PDF page inside the floral parchment frame and only the `✿ Tools` cue; the revealed capture shows Library/title, Contents/Marks, page/zoom/navigation/bookmark controls and save feedback. The fixture's white page and red rectangle are intentionally preserved, so the reader is not transformed into the board's designed page artwork. No text/art is injected into the PDF itself. Controls and frame are closer to the requested direction, but the actual fixture still does not visually match the board's custom page illustration/typography. |
| Part 4 — physical 3D books, recommendation pipeline, performance | `shelf.jpg` plus source paths in `discovery/` | The shelf capture shows only card tops below the filter panel; it does not show physical 3D perspective, a shelf ledge, hover/tilt states, or recommendations in this viewport. Recommendation cache/data wiring exists, but this render does not establish live Google Books results. **60 fps has not been measured.** |

## Verification status

- Local Python gate: `python3 -m unittest discover -s crimson/tests -p 'check_*.py'` → **49 tests OK**; workflow YAML parsed, the instrumentation script passed `bash -n`, and `git diff --check` passed.
- Last fully green integrated run before the phone-sheet/PDF work: code head `b459f2f`, run `49672202342` (**13/13 jobs passed**); build-artifact run `49672202346` passed too.
- At code head `aa78172`, integrated run `49674474684` passed **12/13** jobs: visual review
  succeeded, but the EPUB recovery journey failed while waiting for the shelf
  (`shelfCount=0`, `checking=1`). The separate build-artifact run `49674474658` passed.
- At docs-only head `1df7281`, integrated run `49676205782` also passed **12/13** jobs. The
  foundation-instrumentation job passed; the lone failure was `shelf-layout`. APK compilation
  succeeded, then the emulator step failed after 32 seconds. GitHub's annotations reported no
  test assertion and no shelf screenshots were emitted or uploaded, so the cause was **undetermined**.
  That run did emit a complete five-image set (check `153018861464`), and build-artifact run
  `49676205786` passed.
- At docs-only head `8faf1ab`, integrated run `49678163301` passed **11/13** jobs; build-artifact
  run `49678163319` succeeded. `shelf-layout` passed. `LibraryJourneyTest.importsBooksEditsSearchesAndRestoresCovers`
  timed out at line 190 waiting for **Edit book details** to disappear after the title and cover
  checks had passed. The `visual-review` job could not emit the collapsed/revealed PDF,
  post-restart detail, or shelf images because instrumentation stopped before those captures.
- At code head `35f1063`, **all 13 integrated CI jobs** passed in run `49680185927`, including the
  strict detail-dialog close wait, shelf-layout, and complete visual-review capture. The separate
  build-artifact run `49680185929` also succeeded. To investigate the previous timeout without
  weakening it, `LibraryJourneyTest` now captures a failure-only emulator screenshot and reports
  persisted-title, dialog, save-in-progress, and save-error state if the same wait expires again.
  That diagnostic was not triggered in the green run. The EPUB position-quote assertion was not
  changed, and none of these CI runs establish live Google Books/Drive behavior.
- At `1b1ba36`, the build-artifact run `49696400048` passed, but integrated run `49696400064` was
  cancelled when the next commit superseded it. At `2984bea`, build-artifact run `49696497584`
  passed and visual-review check `153087656053` passed; integrated run `49696497660` failed during
  its final empty-library reboot smoke. It reported `sys.boot_completed=1` and the same installed
  package path before/after reboot, but `cmd user is-user-unlocked` was unsupported on that API 29
  image, `am start` reported the launcher as resumed, and `pidof` found no app process. The cause
  was not established. At `2afd3df`, the workflow added API 29 `dumpsys user` polling and a 15-second
  app-process wait, but integrated run `49698760081` still exited code 2 in the same long step
  without focused diagnostics. At `8fa6afe`, build-artifact run `49701022494` and visual-review
  check `153103518732` passed; integrated run `49701022352` again exited code 2 in
  `foundation-instrumentation`, after reboot and before the post-reboot offline-network helper
  emitted its success notice. There was no `Empty-library reboot smoke failed` annotation, so the
  app-process gate appears to have passed; the exact failing command remained unknown. The restart
  verification emitted its success notice, but `detail-restart.jpg` still showed the shelf despite
  the sheet/body/action semantics passing. At `e47cbff`, build-artifact run `49782226347` passed;
  integrated run `49782226349` had 11 successful jobs and two failures. The restart test's semantics
  passed, but its pre/post `UiAutomation` screenshots were pixel-identical (`changedFraction=0.0`),
  so it failed before exporting the image; `visual-review` then failed because that capture was
  missing. The check annotation confirms the assertion; full log download returned EOF. The cause
  was unknown. At `3d2a0e5`, build-artifact run `49784565619` passed, and 12 of 13 integrated jobs
  passed, including `visual-review` check `153382162367`; its `detail-restart.jpg` now visibly shows
  the open detail sheet and pinned Read/Close actions. `foundation-instrumentation` still exited
  code 2 later in the long step. Paginated annotations expose only the generic `/usr/bin/sh` exit-2
  error, and both full-log and instrumentation-artifact downloads returned EOF, so the failing
  later command remains unknown. At `b5d9635`, integrated run `49787073450` failed within 78 seconds
  of the instrumentation step starting, before any screenshot artifact was produced; the later
  `visual-review` job consequently could not download its input. The build-artifact run
  `49787073296` passed. The check reports only a generic exit 1, and the inline Bash-wrapper attempt
  did not surface a command-level diagnostic. At `e27d68f`, after moving the instrumentation body
  into `crimson/ci/foundation-instrumentation.sh`, both build-artifact run `49789028302` and
  integrated run `49789028356` passed; **all 13 integrated jobs**, including
  `foundation-instrumentation` and `visual-review`, succeeded. The restart screenshot's visual
  change assertion passed and the emitted image shows the open detail sheet after force-stop.
  The Bash `ERR` trap remains in place for future diagnosis, but was not needed on the green run.
- The latest `detail.jpg` and post-restart `detail-restart.jpg` visibly show the rounded,
  bottom-anchored sheet and pinned Read/Close actions. The 84% cap still occupies most of a
  320 × 640 screen, while secondary actions remain reachable by scrolling. The strict edit-dialog
  close assertion and EPUB position-quote assertion remain unchanged; no CI run establishes live
  Google Books/Drive behavior.
- PR #23 remains **OPEN / unmerged** on `arena/26a6227c-lantern`; no merge without your approval.
- Still requires your phone/console: live Drive/Books authorization and requests, Firebase/FCM
  behavior, a visual review on your phone against the five boards, and a performance measurement.
  The separate Google audit and phone-only Cloud checklist is in
  `google-cloud-requirements-2026-12-15.md`.
