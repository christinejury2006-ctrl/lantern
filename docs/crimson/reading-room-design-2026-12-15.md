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
| Part 3 — immersive reader, collapsible HUD, chapters drawer, text customization | EPUB (Readium) / PDF / MOBI / comic readers | Already present in the reader screens (tap-to-toggle controls, chapter/table-of-contents navigation, font size, theme); no change needed — kept as is per "keeping the others". |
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

## Round 2 (same day): PDF reader made truly immersive + clipped detail panel fixed

Per review feedback, the PDF reader was **not** treated as complete just because EPUB controls
exist — it previously showed permanent top/bottom control bars, the opposite of the design.

- `PdfReader.kt` now opens **immersive** (design Part 3, View 1: "100% focused text display, all
  menus, navigation and controls collapsed"): `hudVisible` defaults to `false`; the top bar
  (`pdf-topbar`: ← Library, title, Contents, Marks) and the bottom HUD (`pdf-hud`: zoom −/%, +,
  reset, Previous / page / Next, Bookmark page) render only when visible. A **single center tap
  on the page toggles the HUD** (`detectTapGestures(onTap = …)` on `pdf-viewport`) and
  **double-tap bookmarks the current page** (`onDoubleTap = { bookmarkCurrentPage() }`); pinch
  zoom is unchanged and only consumes multi-touch, so single-finger pan/scroll still works. While
  collapsed, one tiny corner cue (`✿ Tools`, `pdf-hud-show`) remains — matching View 1's
  "only tap-to-reveal cue". Contents/outline and Marks remain drawer-style modal dialogs
  (Part 3, "Chapter navigation overlay"), Go-to-page dialog unchanged. All previous test tags
  (`pdf-viewport`, `pdf-zoom`, `pdf-zoom-reset`, `pdf-retry`, `pdf-page-input`, `pdf-save-status`)
  are preserved; the instrumentation journeys now call `revealPdfHud()` (new helper in
  `ShelfJourneySetup.kt`) before driving controls — updated in `PdfJourneyTest`,
  `PdfRestartTest`, `HeavyPdfJourneyTest`.
- **Clipped book-details panel fixed**: the `book-detail-dialog` content in `MainActivity` was an
  unbounded `Column` (cover 120×160 + metadata + audiobook details + action buttons), which
  clipped on short screens. It is now `Column(Modifier.heightIn(max = 420.dp).verticalScroll(...))`
  — the same capped-scroll pattern the edit-details dialog already used — so every action stays
  reachable by scrolling instead of being cut off.

## Screen-by-screen comparison against the five attached boards

| Board | Compared against | Result |
|---|---|---|
| Brand/cover board (CRIMSON wordmark, serif crimson-gold) | App wordmark `CRIMSON` + serif hero in `MainActivity`, `CrimsonPalette` navy/crimson | Matches in code; on-device render needs your phone/emulator. |
| Part 1 (desktop: sticky header, collapsible sidebar, hero, 3D shelf + progress, recs shelf, footer) | Android home: header (scroll-capped), shelf tabs, hero, hardback cards with progress bar, inline `RecommendationShelf` | Sidebar→tab chips (no desktop sidebar on Android); footer quote not added (not in the Android app's prior screens; kept as-is). |
| Part 2 (mobile home, off-screen drawer, 3D book bottom sheet, breakpoints) | Home view + detail/expansion sheet + responsive `BoxWithConstraints` header cap | Detail sheet = book dialog; shelf tabs scroll horizontally on narrow screens. |
| Part 3 (immersive reader, tap-to-toggle HUD, chapters drawer, text size/font/brightness/theme) | **PDF reader now immersive** (this round); EPUB Readium reader has header + Chapters/Navigate/Appearance/Settings/Bookmarks strip; MOBI/comic readers unchanged | PDF parity with the HUD spec implemented in code; visual render verification needs a device. |
| Part 4 (3D book engine states, recs pipeline, stack, checklist) | Shelf card = resting book; hover/highlight = selection mode; click/tap = detail sheet → reader; recs pipeline shared with Reading Nook | Implemented; 60 fps on mobile is a device measurement, not verifiable here. |

## Verification status

- `python3 -m unittest discover -s crimson/tests -p 'check_*.py'` — **46 tests OK**, including the
  new `check_reading_room_design.py` (tab wiring, audio filter, shelf offline-safety, immersive PDF
  HUD with tap-to-toggle + double-tap bookmark + `revealPdfHud()` in the PDF journeys, scrollable
  detail panel, applicationId `com.crimsonlibrary.app`, in-place-update signing hooks,
  `allowBackup="false"`, schema version unchanged, no `com.lantern.library` references, no committed
  `google-services.json`).
- Local (this sandbox, no JDK/SDK): `python3 -m unittest discover -s crimson/tests -p 'check_*.py'` → 46 OK.
- PR #23 CI (runs 49651193407 / 49651193647, head `6ec3101`): **all 13 checks pass** — the build
  artifact gate plus the integrated emulator suites (foundation-build, foundation-instrumentation,
  pdf, mobi, comics, epub-location, audio-api29, audio-api33, audio-expansion, shelf-layout,
  splash-offline, storage-inventory). Earlier iterations of this branch caught and fixed three real
  compile errors and three journey regressions (PDF HUD reveal in the HeavyPdf/Library journeys;
  header scroll for the collections action).
- Not merged: PR #23 left OPEN on `arena/26a6227c-lantern` for your approval.
- Still needs your phone/console (see `google-cloud-requirements-2026-12-15.md`): real Google
  sign-in / OAuth client registration, Books/Drive API enablement and key restrictions, live
  FCM/Firestore behaviour, on-device visual comparison against the boards, and 60 fps measurement.
