# Reader page parity with the approved walkthrough

The reader page is judged against **Crimson - full phone and reader page.mp4**, the walkthrough the
user approved as the exact interface. This note records what the video actually contains, how it was
measured, and how far the app's reader now matches it.

## How the reference reached the workspace

The sandbox that runs this work cannot reach Google hosts (TLS is reset for `drive.google.com`,
`www.googleapis.com` and `*.googleusercontent.com`), so the Drive connector can list and describe the
file but cannot deliver its bytes. The file was uploaded to GitHub instead and fetched from the git
remote:

| Property | Value |
| --- | --- |
| Source | `Crimson - full phone and reader page (1).mp4`, committed in [#21](https://github.com/christinejury2006-ctrl/lantern/pull/21) |
| Size | 812,101 bytes (identical to the Drive listing for `1c8utdjsh6zZj7Oc1XSiE5GJrjAJnkeH7`) |
| sha256 | `9676bc6ffa92933bc64eed860efba2e911a370dc07b97f238068cdde8eaa1d63` |
| Stream | H.264 (`yuvj420p`), 540 x 1120, 24 fps, 31.0 s, 744 frames |
| Decoder | PyAV 18.1.1 in the sandbox; frames written with Pillow 13.0.0 |

Stills extracted from the video are committed next to this note:
`evidence/reader-reference-page-2026-12-11.jpg` (15 s), `evidence/reader-reference-chapters-2026-12-11.jpg`
(17 s) and `evidence/reader-reference-settings-2026-12-11.jpg` (25 s).

## What the video shows

The clip is a portrait concept board: a captioned dark stage with one phone screen in the middle.

| Time | Caption | Screen |
| --- | --- | --- |
| 0-8 s | "A shelf that feels like home" | Library shelf: hero title, "Browse classics", reading shelf with cards and one placeholder |
| 9-10 s | - | Book detail sheet over the shelf: cover, blurb, "Continue reading" |
| 11-16 s | "Your new reader page" | Reader, page 1 of 2, 50 % |
| 17-19 s | "Lore-inspired chapter controls" | Reader with a **Chapters** panel raised over the page |
| 20-24 s | - | Reader, page 2 of 2, 100 %, chapter two |
| 25-27 s | "Adjust the text size" | Reader with a **Settings** panel: `Text size`, `A−`, `A+`, `Done` |
| 28-31 s | - | Back to the shelf |

## Measurements (540 x 1120 frame)

| Element | Measured value | App colour/asset |
| --- | --- | --- |
| Surround | `#0A0B19` | `SCREEN_BACKGROUND` |
| Header bar / control surface | `#171220`, 14 dp corners | `CHROME_SURFACE` |
| Button chips | `#2A2130` | `CHROME_CHIP` |
| Page | 390 x 721 px in a 408 px wide screen: 95.6 % of the width, aspect 0.541 | `reader_parchment` as the page card |
| Page ground | `#F4E3CB` edges to `#FAF0D8` centre, painted botanical border, gold double rule, rose hairline | the bundled `reader_parchment.png` frame |
| Body ink | `#3B2C26` | injected page style |
| Chapter eyebrow | letterspaced small caps, muted rose-brown, above the title | injected page style |
| Chapter title | serif display, ~34 px on 540 (6.3 % of the screen width) | injected page style |
| Body | serif ~19 px, line height ~34 px (1.6), ragged right, blank line between paragraphs | injected page style |
| Progress row | `n / m` left, rose track with a round thumb, `NN%` right | `progressChapter`, `ProgressBar`, `progressPercent` |
| Control strip | five labelled items under the progress row | `Contents · Marks · Highlight · Highlights · Aa` |
| Page turn | horizontal progress fill; the panel slides up over the lower page | `goBackward` / `goForward`, dialogs |

## State of the app

Before this change (`evidence/08e-reader.jpg`) the reader was a flat beige screen: a row of grey
Material buttons (`Library`, `Contents`, `Marks`, `Aa`), a status line, plain text on paper, and a grey
`Previous / Bookmark / Next` footer. Nothing of the concept's frame, surround or progress was present.

The reader now draws the concept's structure:

- navy `#0A0B19` surround instead of a full-bleed beige page;
- one parchment **page card** - the bundled frame asset, clipped to 16 dp corners, with the document
  inset 26 dp by 30 dp so the painted border stays clear of the text column;
- a plum **header bar** carrying the back control, the book title and the bookmark control;
- the document made transparent and re-set to the serif face, so the frame shows behind the text
  (a style element reused by id, re-applied on each chapter change; if injection is ever refused the
  page keeps Readium's sepia theme and stays readable);
- a **progress row** - chapter index, a rose progress fill and the saved percentage - driven by the
  same progression value that writes the checkpoint;
- the existing controls restyled as chips in the header, the control strip and the footer.

## Still to do before this page can be called finished

1. **Concept labels.** The control strip still reads `Contents / Marks / Highlight / Highlights / Aa`
   because the reader journeys click those exact strings. The concept's strip is
   `Chapters / Navigate / Appearance / Settings / Bookmarks`; adopting it means updating
   `EpubReaderJourneyTest`, `EpubReliabilityTest` and `HeavyEpubJourneyTest` in the same change.
2. **Panels as sheets.** Chapters and Settings are still system dialogs. The concept raises a plum
   panel over the lower page with a serif heading and outlined pill buttons (`Chapter one`,
   `Chapter two`, `Done` / `A−`, `A+`, `Done`).
3. **Page-turn motion.** A page flip was requested. The inspected chapter change in the reference
   video cuts between two static states; the clip does not establish a physical flip animation.
   At the time of this original assessment the app reflowed in place without a flip.
4. **Device check.** No emulator, SDK or device exists in this sandbox, so every visual claim above is
   from the code path plus CI; a device capture of the new reader is still required before the page is
   presented as matching the video.

## Verification performed

- The video was decoded and measured in the sandbox (PyAV), not inferred from thumbnails.
- Stills for the three states above are committed for review.
- `python3 -m unittest discover -s crimson/tests -p 'check_*.py'` covers the structural checks.
- CI compiles the app and runs the reader journeys; the run for this change is linked from PR #20.
- Reader behaviour (position checkpoints, bookmarks, highlights, settings) is unchanged: only the
  chrome around the document and the injected page style are new.

## Follow-up status — 2026-12-14

The five tabs, raised Chapters and Settings sheets and page-flip motion listed above are **still outstanding**. No reader UI was changed in this follow-up. The earlier visual analysis of the two Drive videos is historical evidence, not a new rendered-app comparison. This environment has no Android SDK, emulator or physical device; current rendering, motion, accessibility and offline reader journeys were not checked. The reference screenshots and Drive videos cannot establish the current app's appearance without that comparison.

## Draft implementation — 2026-12-14 (follow-up PR #22)

The EPUB Readium screen now exposes the five requested labels. Chapters and Settings open bottom-anchored, scrollable plum sheets; Appearance holds the existing theme, spacing and margin options, while Settings holds text-size controls. Navigate opens previous/next actions. Existing bookmark and highlight actions remain accessible, including direct Highlight/Highlights controls so selecting text need not pass through a modal. The existing Readium locator, preference reflow and offline paths were not intentionally changed. EPUB instrumentation selectors were updated and a five-tab/navigation-sheet check added.

Previous/Next controls now perform a brief card rotation around the existing navigator call, with direct navigation when Android animations are disabled. This is a visual transition, not a physical page-curl or new pagination engine: the EPUB navigator remains in scroll mode and swipe scrolling is unchanged. The exact timing, whether the new content is visible during the transition, reduced-motion behavior, accessibility, layouts and preservation of selection/position require device testing. Other format readers were not changed. No current rendered-app comparison with either Drive video or screenshots was possible locally.

Local Python structural tests passed (37); Android build and instrumentation were not available locally. The follow-up PR's CI runs are pending; see the dated handoff for run IDs and current limitations. Do not treat source inspection or the historical video analysis as visual acceptance.

CI update: the 13 PR checks on code-equivalent head `6debde3c62f235359a7b915cbfbe2f49561575ec` passed, including EPUB offline location and instrumentation. The emulator workflows disable animations, so this does not verify the visible flip or visual parity. See the dated handoff for run links and the unresolved MOBI failure investigation.

## Visual review of checked head `4f9ec11` — 2026-12-14

- The full-phone video in PR #21 was fetched as a Git blob; its MD5 `08fcd9f76d4259c7bb99e28d5eaeb368` matches the Drive file metadata. Examined the committed page, Chapters and Settings stills and decoded frames at 24 fps around 20.5–21.0 seconds. The chapter-one/raised-sheet image remains through 20.958 s, then the video cuts to chapter two at 21.000 s; **that segment does not show a page curl or flip**. The earlier statement claiming the concept video showed one was incorrect. The separate portrait walkthrough was identified in Drive (MD5 `6fd05300dce8c91df85e3c0fbf19b238`); its bytes were not freshly reviewed in this session. Previous handoff reports sampling it, not a fresh comparison.
- A CI-rendered synthetic EPUB screenshot from [foundation instrumentation at `6debde3`](https://github.com/christinejury2006-ctrl/lantern/actions/runs/49398469416/job/152041654025) was reconstructed from its screenshot annotations. `4f9ec11` differs only in documentation, so reader code is identical. Compared with the reference still: dark header and surround, floral frame and five labels are present; the app has a separate extra footer row, no reference tab icons, different progress placement, a broad flat light rectangle inside the border and a shorter page area. Content and sample image differ because the app uses an actual test EPUB, not the concept text. This is one low-resolution emulator still, not a visual acceptance test.
- Chapters/Settings sheets were not captured open in that screenshot. Source shows a bottom-window modal with a vertical list and dimmed backdrop, unlike the reference's compact horizontal controls raised within the page. Rendering, proportions, dismissal, accessibility and font scaling still require a capture.
- Source shows a whole-card Y-axis rotation (120 ms out, immediate navigation call, 160 ms back) for explicit Previous/Next, not a curl, and swipe remains scrolling. CI disables animations. No recording of the running transition exists, and the reference clip's cut provides no flip trajectory to match. Therefore **motion parity is unverified**, not approved; check actual old/new page content, timing, rapid taps and reduced-motion settings on device.

## Follow-up review — 2026-12-14

The second Drive video, `Crimson - portrait concept walkthrough.mp4`, was downloaded via the connected Drive tool and verified against MD5 `6fd05300dce8c91df85e3c0fbf19b238`. Sampled frames around 20–30 seconds show a serif reader, progress row immediately above five icon-and-label tabs, and a compact horizontal Settings panel; it uses a plain cream page rather than the floral frame of the later full-phone reference. It does not establish that the app's current page-turn animation matches the requested motion.

An initial icon attempt used Android's built-in icons and increased the tab strip height. CI at `3973aa8` then failed several EPUB position/scroll checks; causality is not yet established, but that unverified appearance change was backed out rather than risking reader behavior. The footer, exact icons, progress placement and page proportions are therefore **still outstanding**, not fixed. Preserve access to navigation, highlights and bookmarks in any redesign. Synthetic EPUB sheet capture was added to the journey and CI; results and screenshots must be examined before any visual acceptance. No animation-enabled recording or physical-device comparison was available locally.

### Synthetic sheet captures

The CI EPUB fixture at `95a288d` produced [Chapters](evidence/epub-sheet-chapters-95a288d.jpg) and [Settings](evidence/epub-sheet-settings-95a288d.jpg) screenshots. They show a dimmed page, a bottom-of-window panel covering the progress row and tabs, and vertically stacked full-width controls. Both reference videos show a compact panel raised over the lower page, horizontal controls and visible progress/tabs beneath it. These are **not visual matches**. The screenshots contain only the generated test book and were captured with animations disabled; they do not validate transition motion or physical-device layout.

## Compact-sheet pass

At code head `19c3bb6`, the synthetic [Chapters capture](evidence/epub-sheet-chapters-19c3bb6.jpg) shows an undimmed panel anchored above the progress row, with compact horizontal controls. Long labels are clipped within a horizontally scrollable region; Done remains fixed. Compared with the reference, the extra action footer and text-only tabs still reduce the page area, the panel has rounded rather than straight corners, and the long chapter control is not fully visible at once. The Settings image export was truncated by the GitHub per-step annotation cap; the exporter was adjusted to cap each image at five chunks and needs a fresh run. Actual page-turn animation and physical-device/large-font behavior remain unverified. No existing footer actions were removed.

The repaired exporter captured [Settings at `2bc007b`](evidence/epub-sheet-settings-2bc007b.jpg). Like Chapters, it leaves the progress row visible and uses horizontal controls without dimming the page. Compared with the reference, Done sits at the far right rather than beside A+/A−, the "Text size" caption is absent, corners are rounded, and the additional action footer and iconless tabs remain. The capture used an emulator with animations disabled and a synthetic book; it is not physical-device or animation evidence. The small-screen chapter label remains horizontally clipped, with horizontal scrolling available.

### 2026-12-14 follow-up: compact reader chrome

The two-entry chapter sheet now uses wrapping, full-width rows rather than placing a clipped label behind the fixed Done button. Long chapter lists remain vertically scrollable. Five native icon-and-label tabs are restored, page insets are reduced, and the persistent action row is tightened without removing Previous, Next, highlight or bookmark actions. This is an approximation: the reference has no second action row, and the chapter rows now stack rather than matching its horizontal buttons. Navigation and saved-position code were not intentionally changed. These latest changes still need rendered capture and accessibility/device verification; earlier captures are not evidence of the new layout.

The reference transition has not been matched or captured with animations enabled; CI's EPUB emulator disables animations, and an explicit rotation is not evidence of a page curl. Physical-device motion remains unverified.

On `ae8cd9a`, foundation instrumentation failed its saved-passage-after-swipe assertion and the idless reflow timeout, and EPUB location failed in the heavy fixture before producing sheet captures. The failures do not establish a cause, and the revised layout still has no rendered capture. The capture journey is now scheduled before the heavy test and retains the same assertions.

The synthetic captures for `60b3bbe` are `evidence/epub-sheet-chapters-60b3bbe.jpg` and `evidence/epub-sheet-settings-60b3bbe.jpg`. Both chapter labels are fully visible, progress remains visible, and the tabs have icons. Compared with the reference, the three stacked chapter buttons cover much more of the page, the separate footer remains, and the page is still shorter. The navigator's lower inset has subsequently been reduced to give its touch area more room; that follow-up requires a new capture and validation.

Captures after the lower-inset change are `evidence/epub-sheet-chapters-a9e3e7b.jpg` and `evidence/epub-sheet-settings-a9e3e7b.jpg`. Both labels remain visible and progress is unobscured. The stacked chapter panel, rounded corners, icon style and persistent footer still differ materially from the reference; the extra footer also limits page height. These are synthetic, animation-disabled emulator captures, not evidence of an animated or physical-device match.

### Compact panel and footer follow-up

The persistent second action row has been removed to return space to the page. Navigate now exposes Previous, Next, Highlight, Highlights and Bookmark; the header bookmark shortcut and selection-mode Highlight remain. Short chapter lists use weighted, wrapping horizontal buttons and Done; long labels, larger font settings and longer lists fall back to a vertical scrollable list. The native touch controls remain focusable with at least 48dp height. Sheet corners were reduced. These are implementation changes awaiting rendered CI evidence; exact reference parity, accessibility on a device and transitions are not yet established. The synthetic EPUB journey now attempts a screen recording with animations enabled and asserts animators are enabled; its video is retained as CI evidence when available.

On `b3a1e7c`, `evidence/epub-sheet-chapters-b3a1e7c.jpg` shows the shorter horizontal chapter panel, full labels, visible progress and restored page height with no extra footer. Its native icons, card art, heading, button wrapping and action placement still differ from the reference. `evidence/epub-sheet-settings-b3a1e7c.jpg` was captured while its window was entering and is not a valid settled-state comparison. The follow-up adds the reference's Text size caption and adjacent Done button and waits for window animation to settle before screenshots; this requires new captures. CI produced an animation-enabled synthetic journey artifact, but its video could not be downloaded from the sandbox's blocked artifact host, so its motion was not reviewed and a page-turn match is not claimed.

The settled animation-enabled captures at `evidence/epub-sheet-chapters-721a10f.jpg` and `evidence/epub-sheet-settings-721a10f.jpg` show visible progress, full chapter labels, the Settings caption and adjacent controls, and no extra footer. Compared with the references, the second chapter wraps, the panels extend across the page, icons and header differ, the status row remains, and the floral page styling/proportions are still not identical. These are synthetic fixture images, not physical-device captures. CI confirmed a 7,040,740-byte animation-enabled recording, available in the `crimson-epub-pending-write-evidence` artifact of run `49439910016`; the restricted artifact host prevents reviewing its frames here. Motion match therefore remains unverified.

## Evidence pass against PR #21

PR #21's video blob `fa6785fcb509697eede5bdaf759187ec4f6c6aba` was fetched again and its SHA-256 matches the source table above. The reference shelf frame at 4 seconds is `evidence/reader-reference-shelf-pr21.jpg`; the latest successful shelf-layout job's populated **isolated component fixture**, reconstructed from annotations, is `evidence/shelf-fixture-8a728fe.jpg`. The fixture has three placeholder cards in a three-column row, sort/filter controls, a shelf plank and blossom/tree background. The reference shows a branded header and large hero, then a two-column illustrated book shelf with progress lines and falling blossoms. The isolated test does not render the whole app header or hero, so their absence in that fixture is not proof that the full app lacks them; fixture placeholder covers also cannot be compared as real books. Petal motion, full-screen shelf composition and physical-device rendering are not established by the static fixture. No approved shelf art was changed.

Against the 721a10f reader captures, visible differences include the native generic menu/direction/day/preferences/star icons rather than the reference's list, search, moon, gear and outline-heart icons; a Library text chip rather than a back arrow; a separate status line; a plain progress indicator instead of the reference's thumb; a larger, differently proportioned parchment page with rounded corners; different floral edge treatment and text metrics; full-width sheet placement; the chapter title wrapping onto two lines; and non-outlined controls. Fixture text and image content also differ from the concept. The new CI evidence pass captures the reader and open Navigate panel, checks all five Navigate items for reachability, clickability and focusability, and extracts six approximate frames around the animation-enabled Next action. Screenshots cannot establish screen-reader announcement quality or touch exploration; TalkBack, large-font/device layouts and transition visual comparison remain pending CI evidence/review.

The latest rendered full reader and open Navigate panel from `a08bdca` are `evidence/epub-page-a08bdca.jpg` and `evidence/epub-navigate-a08bdca.jpg`. Navigate shows five vertically stacked controls and Done, occupying much more page area than the reference's closed strip; the other differences above remain. The synthetic journey passed the new scroll-to, clickable and focusable checks for all five actions; this is not a TalkBack audit. CI created the video but did not retrieve its timestamp marker, so frame extraction failed; the marker location was changed for the next run. A video was produced but no extracted transition frames were available at this point.

### Animation evidence — synthetic CI emulator

The animation-enabled reader journey at `4b52b0e` extracted six low-resolution frames, available as `evidence/epub-transition-4b52b0e-{1..6}.jpg` and in [CI job 152235747803](https://github.com/christinejury2006-ctrl/lantern/actions/runs/49454434503/job/152235747803). Frames 1–2 show the Navigate sheet, frame 3 the first page after dismissal, frame 4 a rigid page card rotated nearly edge-on, and frames 5–6 the second chapter. Capture offsets are approximate because the encoder starts after the device-clock sample; stills are not a frame-accurate timing measurement. The reference PR #21 video cuts directly between still chapter states at 20.958/21.000 s and does not demonstrate a physical page curl. The app's rigid-card rotation is visibly different from that cut; no page-flip match is claimed. Swipe scrolling, reduced motion and physical-device timing are separate from this sequence.

On the same code head, the generated EPUB journey passed assertions that each Navigate item can be scrolled to, is clickable and focusable, and still performs Previous, Next and Bookmark. The separately required highlight journey saves a selected passage and finds the saved quote via Navigate after reopening. These are synthetic UI and persistence checks, not proof of TalkBack announcements, touch exploration, all font scales, or selection survival through the Navigate dialog's Highlight shortcut.

## Reader parity pass — 2026-12-14/15 (`25f9cf5` → `e40f04c`)

The remaining reader differences were addressed against measured reference values, verified from
CI captures rather than source claims.

### What changed, with the measured basis

| Difference | Measured reference | Change | Verified in |
| --- | --- | --- | --- |
| Tab icons | list, search, moon, gear, outline-heart | five custom vectors `ic_crimson_{list,search,moon,gear,heart}` with the existing labels | `epub-page-e40f04c.jpg` (strip labels unchanged) |
| Library control | back arrow, not a text chip | icon button, contentDescription `Library`, 48 dp target | same capture; journeys keep passing |
| Progress styling | rose track with a round thumb | SeekBar styled with a 4 dp rose track and a 14 dp round thumb; `n / m` and `NN %` retained | same capture |
| Page proportions | 390×721 in the frame = aspect **0.541**, square corners | card fits aspect 0.541 inside the available box (aspect measured **0.540** in capture), square corners; width fraction follows screen shape: **73 %** of screen on the 2:1 emulator capture (height-constrained), up to ~95 % on 19.5:9+ phones like the reference | `epub-page-e40f04c.jpg`, transition frames |
| Floral edging | painted border, gold double rule, rose hairline, text clear of the rule | asset reshaped 848×1264→848×1568 by band-preserving 9-patch (corner florals bit-identical; only the clean interior stretches), so the border is undistorted at 0.541; insets 8.5 % width / 5.5 % top / 9 % bottom keep text inside the rule and above the dense bottom florals | asset ink-band map; capture |
| Chapter wrapping | title on one line | injected `h1 { font-size: 1.75em; line-height: 1.18 }`; body `line-height: 1.6` | transition frames 5–6 (`epub-transition-e40f04c-{5,6}.jpg`) show one heading band where `4b52b0e` wrapped two |
| Sheet placement | panel inset inside the page, flush to screen bottom | window width = 93.4 % of page width (reference measured 364/390), anchored to the screen bottom (covers progress row and strip while raised, as in the reference stills) | `epub-sheet-chapters-e40f04c.jpg` (panel x[51,270] of 320 within page x[42,276]) |
| Sheet/button styling | warm plum panel `#271F2C→#18121C`, pills `#462D39` with pale rose edge, square panel corners | sampled gradient, pill fill `#462D39`, 2 dp `#C9A5AD` stroke, 24 dp pill radius, 2 dp panel corners | same capture (pill row fills sampled `(70,53,72)` on panel `(26,24,38)`) |
| Chapter labels | one line per pill | short-chapter pills are single-line (`maxLines = 1`, auto-size 10–14 sp) with the full name kept as the accessibility text | code-constrained; `epub-sheet-chapters-e40f04c.jpg` |

The reference was not redrawn: the tab glyphs are standard icon shapes chosen to match the
reference's set, not pixel copies of the concept's art. On the CI emulator's 2:1 screen the page
is narrower than the reference's 95.6 % width because the 0.541 aspect is height-constrained;
the aspect itself now matches (0.540 measured vs 0.541).

### Selection through the Navigate sheet

A new journey, `EpubAnnotationJourneyTest.selectedPassageSurvivesOpeningNavigateAndUsingHighlight`
(passing in foundation instrumentation at `25f9cf5` and `e40f04c`), selects a passage with a
physical long press, opens **Navigate**, presses its **Highlight** pill and asserts that exactly
one record is stored with the selected fixture line as its quote, that the saved locator's
cssSelector and quote are byte-identical to the pre-flow checkpoint, and that the highlight
survives a reopen and is listed from **Highlights**. The reader now captures an
`EpubHighlightDraft` the moment the selection action mode starts and falls back to it when the
live selection is gone by the time the sheet's Highlight runs. The test proves the passage
survives the interaction functionally; it does not observe whether the DOM selection itself
remains visually selected under the sheet.

### Full-screen shelf capture and the two-column decision

`FullScreenShelfEvidenceTest` seeds three real imported books and captures the complete screen.
The capture at `a83d3d6` (`shelf-fullscreen-a83d3d6.jpg`) shows the full library screen — controls,
count row, grid, background art — with the covers in **three** columns (cover bands x[44,92],
x[156,204], x[268,317] in one row). The three-column look was therefore real app layout, not a
fixture artefact, so the grid now renders `chunked(2)`. The capture at `e40f04c`
(`shelf-fullscreen-e40f04c.jpg`) shows two columns (x[44,92], x[156,204]) with the third book on
the next row. Card cover proportions, the control panel and the count row remain the app's own
design and are not pixel-identical to the concept's cards with progress lines.

Tree and petals: both the full-screen capture and the reference contain blossom and wood tones
across the shelf region (app: ~2,700 petal-ish and ~13,500 wood-ish sampled pixels; reference:
~5,500 and ~4,300). Both show a tree with falling petals and wooden planks; placement and
density differ between the approved app art and the concept frame. **No shelf art was changed.**

### Still unverified

TalkBack announcements, touch exploration, large-font and split-screen layouts, physical-device
rendering and motion, and the production signing key remain unverified. The captured transitions
are synthetic emulator evidence with approximate timing. The earlier unexplained shelf-layout
exit 224 (`712e421`) and the library edit/save timeout (`2bc007b`) are unchanged and unexplained
by any later pass. At `e40f04c` the pdf job failed once with an emulator `System has crashed`
abort (infrastructure, not an assertion) and the run could not be re-run; the final
documentation head must show that job green before the branch is considered check-clean.

## Second parity pass — 2026-12-15 (`abe7d66` → `8d07db4`): both videos, shelf and chrome

Sources re-fetched from Drive and verified byte-identical to the recorded digests:
**Crimson - full phone and reader page.mp4** (`08fcd9f76d4259c7bb99e28d5eaeb368`) and
**Crimson - portrait concept walkthrough.mp4** (`6fd05300dce8c91df85e3c0fbf19b238`), plus the
web-concept walkthroughs **Crimson Library walkthrough.mp4** and **Crimson concept - reader and
ambience.mp4** as supplements. The videos were decoded (PyAV) and sampled at 2 fps; targeted
frames were extracted at full resolution for measurement. The downloads live outside the repo.

### Shelf vs the references

| Item | Reference says | Change |
| --- | --- | --- |
| Cards | "Hardback books with page edges and glass covers… cards float above the blossom backdrop" (both videos); the web concept adds a thin progress line with an "In progress · 68%" label | Glass cards (85 % surface over the backdrop, soft outline): 132×188 dp hardback cover (aspect 0.70 like the reference cover) with a cream page-edge strip on the right, diagonal glass sheen, soft shadow, one-line serif title with ellipsis, author, 2 dp rose progress line and the progress label. The wooden board under each row is removed; two cards per row now fill the row (the leftover third slot is gone). |
| Progress lines | A thin rose line beneath the cover metadata (phone reference y 851–852) with the label below | 2 dp track with a rose fill at `progressPercent` and the existing label text below. |
| Tree placement | Blossom canopy hangs from the top-left ("More blossoms, falling gently") | `crimson_rich_blossoms.png` is a top-left canopy; it was mirrored to the bottom edge before. Now un-mirrored, top-left anchored, cut by the screen edge, untinted, behind the cards. |
| Petal density | Falling blossoms drift across the whole screen: the reference shelf frame carries ~49 real petal glyphs below the canopy (pink blobs >= 60 px on the 540x1120 frame) at pale-blossom colour (mean R ~144) | Drift raised from 22 to 88 flecks (3:1 petals to leaves, same bounds, sizes, opacity cap and reduced-motion behaviour), and the petal/leaf sprites recoloured from dark crimson to pale blossom pink / deeper rose so they read like the reference at the <= 0.51 opacity the motion test pins. |

### Reader chrome vs both videos

Both videos agree on the reader chrome, so the remaining differences were fixable without
conflicts:

- The progress track is a light `#EFEFF0` capsule (measured 8 px ≈ 6 dp, rounded) with a solid
  rose `#BF6477` thumb (~12–14 px) — the app previously drew a rose track with a ringed thumb.
- The header buttons are transparent rounded chips with a 1 dp `#353240` edge (measured), not
  filled chips. The back arrow, book title and heart bookmark all remain, with their
  contentDescriptions (`Library`, `Add bookmark`) and 48 dp targets unchanged.
- Tabs (Chapters, Navigate, Appearance, Settings, Bookmarks), sheets, pills, the floral page
  frame and every tested string are untouched; highlights, navigation and saved position keep
  their journeys. The portrait concept's plain cream page and its "CHAPTER ONE" eyebrow remain
  content-dependent differences: the approved full-phone walkthrough (the "exact interface")
  uses the floral frame, and the eyebrow is that concept book's own content styling.

### Residual observation for the physical-phone list

The emulator screencaps show faint rounded-rect shading in *empty* grid cells (the cell a card
would occupy when a row has only one book). All visible cards render correctly — covers,
page-edges, sheen, titles, progress lines and labels — and every layout assertion passes; code
review finds nothing drawn in those cells (only an unstyled Spacer). It is reported as a
rendering artifact to re-check on a physical phone rather than claimed understood.

### Adaptive layouts and accessibility semantics (what this environment can test)

A new instrumented class `AdaptiveLayoutAndSemanticsTest` runs in the epub job and in the broad
suite: the shelf keeps controls, count row and grid separated at 1.6× font scale; the real
reader stays operable in a 320×568 window at 1.5× fonts (tabs, book title and the Navigate
actions reachable and clickable, with a screencap as evidence); and the reader chrome exposes
contentDescriptions, tab labels and ≥ 48 dp targets. **TalkBack itself — announcements, focus
order, touch exploration — cannot be exercised here and needs a physical phone**, as do
physical-device rendering, motion and the production signing key.

### Final verification — run 49554849361 (`fb1ed1ad`), 13/13 green

The parity-pass head passes every CI job, including the adaptive stage ("OK (3 tests)") and the
broad suite. Petal drift now measures 70 visible flecks below the toolbar versus the reference's
49 real petal glyphs (137 counting video specks) — visually matched in style, size and colour.
Reader chrome verified pixel-wise against the walkthrough frames (light track, solid rose thumb,
transparent chips with 1dp #353240 edges). One-off and unexplained CI failures from this pass
(sigkill exit 137 twice, one "Position quote not visible" restore miss) are recorded with their
evidence in docs/crimson/investigation/pr20-followup-2026-12-14.md and are not claimed fixed.
The faint rounded-rect shading in empty grid cells is a screencap-only artifact for the
physical-phone checklist.
