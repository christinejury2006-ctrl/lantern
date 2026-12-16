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
| Part 2 — mobile: full-bleed home, off-screen drawer, 3D book bottom sheet, breakpoints | `MainActivity` home + book detail dialog | Book tap still opens the detail/expansion sheet (title, author, description, progress, Listen/Read, Queue, editions, Drive actions) — the Android equivalent of the bottom-sheet modal. Shelf tabs (Library / **Audiobooks** / Archive / Trash) act as the collapsible navigation; all previous actions (Import, Collections, Reading Nook, notifications, storage, licences) remain in the header action flow. |
| Part 3 — immersive reader, collapsible HUD, chapters drawer, text customization | EPUB (Readium) / PDF / MOBI / comic readers | EPUB/MOBI/comic readers kept as-is; PDF in-app HUD now collapses by default, toggles by tap, and keeps save feedback inside the revealed HUD. The OS status bar remains visible (see rendered comparison below). |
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

## Round 2 (same day): PDF in-app HUD collapsed by default + detail actions kept on-screen

Per review feedback, the PDF reader was **not** treated as complete just because EPUB controls
exist — it previously showed permanent top/bottom control bars, the opposite of the design.

- `PdfReader.kt` opens with its **in-app HUD collapsed** (`hudVisible = false`): the top bar
  (`pdf-topbar`: ← Library, title, Contents, Marks) and bottom HUD (`pdf-hud`: zoom, page
  navigation, bookmark) render only when revealed. A single page tap toggles the HUD and a
  double-tap bookmarks; pinch zoom and single-finger pan remain. The corner `✿ Tools` cue is the
  only *in-app* chrome in the collapsed state; save feedback now appears only when the HUD is
  revealed. The CI capture still shows the Android system status bar, so this is **not** claimed
  as OS-level immersive/fullscreen. Contents/Marks remain modal overlays and Go-to-page is
  unchanged. Existing test tags are preserved; journeys reveal the HUD before using controls.
- **Book-details actions made reachable on short phones**: the screenshot review exposed that
  putting every action in AlertDialog's fixed button area pushed `Close` below the visible
  viewport. The dialog is now capped to the available screen height; its cover, metadata and
  secondary actions live in a vertically scrollable body, with secondary actions wrapped to the
  phone width. Only **Read/Listen** and **Close** remain fixed in the bottom action row. The
  instrumentation journey asserts both fixed actions are actually displayed and captures the
  open dialog after it has entered the UI tree.

## Rendered comparison against all five attached boards

I reviewed the **actual Android emulator renders**, not just hidden-control assertions. The complete
five-image set compared below came from integrated CI run `49680185927` at code head `35f1063`; its
`visual-review` check was `153034182398`. Each JPEG was scaled to **320 × 640** for the GitHub
annotation. They are emulator screenshots with synthetic books/PDF data, not your phone or live
Google services, and are not committed as image assets. The screenshots were surfaced for review as
`shelf.jpg`, `detail.jpg`, `detail-restart.jpg`, `pdf-collapsed.jpg`, and `pdf-revealed.jpg`.

| Attached board | Actual render reviewed | Honest comparison |
|---|---|---|
| Overview / brand and reader/detail callouts | `shelf.jpg`, `detail.jpg`, `pdf-collapsed.jpg` | **Partial brand direction only:** the rendered home has the CRIMSON serif wordmark, serif tagline, dark surface and rose accents. It does not render the board's emblem, richly illustrated cover art or floral/ornamental system. The sample PDF is a white page with “PDF TEST PAGE 1” and a red rectangle, not the board's parchment page. Not a visual match. |
| Part 1 — desktop architecture | `shelf.jpg` (phone viewport) | The Android version has no desktop sticky 72 px header or collapsible 240/64 px sidebar; navigation is the app's actions and tab chips. This capture shows the wordmark, search/actions, tabs, a filter panel and only the tops of shelf cards; the recommendation shelf is below this 640 px viewport. The screenshot does **not** prove the full desktop layout, 3D shelf, footer, or recommendation carousel matches. |
| Part 2 — mobile home, drawer, 3D book/detail sheet | `shelf.jpg`, `detail.jpg`, `detail-restart.jpg` | Home/controls are visible, but no drawer-open state was captured. The latest detail is a rounded dark AlertDialog with a small left-aligned cover and metadata; all secondary operations are visible in wrapping rows, with fixed **Close / Read** buttons. The journey also scrolls to and uses **Edit details**. This is not the board's blurred-backdrop bottom sheet with a large centered cover, reading summary, and full-width Read Now/Close layout. Not a visual match. |
| Part 3 — immersive reader and expanded controls | `pdf-collapsed.jpg`, `pdf-revealed.jpg` | **Behavioral state is evidenced:** collapsed capture has the rendered page and `✿ Tools` cue without the app's save-status text or reader HUD; revealed capture shows Library/title/Contents/Marks, page/zoom/navigation/bookmark controls and save feedback. The Android status bar is still visible. The generated fixture page is plain white/red, unlike the floral parchment/serif design, and this is not OS-level fullscreen. Controls-hidden alone is not being treated as visual parity. |
| Part 4 — physical 3D books, recommendation pipeline, performance | `shelf.jpg` plus source paths in `discovery/` | The actual shelf capture shows the top of the book cards under the filter panel; it does not show physical 3D perspective, a shelf ledge, hover/tilt states, or the recommendations carousel in this viewport. Recommendation data/cache wiring exists in code, but this render does not establish live Google Books results. **60 fps has not been measured.** |

## Verification status

- Local gate: `python3 -m unittest discover -s crimson/tests -p 'check_*.py'` → **48 tests OK**.
- Last fully green integrated run: code head `b459f2f`, run `49672202342` (**13/13 jobs passed**);
  build-artifact run `49672202346` passed too.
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
- The screenshot work caught and fixed two earlier issues: the first `detail.jpg` was taken before
  the dialog finished drawing, and the `Close` action had been pushed off-screen. The journey now
  asserts visible **Read** and **Close** and captures the real open dialog. The latest capture shows
  all secondary actions in wrapping rows; journeys exercise scrolling and the detail remains unlike
  the design board's bottom sheet.
- PR #23 remains **OPEN / unmerged** on `arena/26a6227c-lantern`; no merge without your approval.
- Still requires your phone/console: live Drive/Books authorization and requests, Firebase/FCM
  behavior, a visual review on your phone against the five boards, and a performance measurement.
  The separate Google audit and phone-only Cloud checklist is in
  `google-cloud-requirements-2026-12-15.md`.
