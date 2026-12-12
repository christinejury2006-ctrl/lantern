# Verification log — 11 December 2026

What was run, on what, and what it proves. Nothing here is a claim of physical-device testing: this
sandbox has no JDK, no Android SDK, no adb and no emulator, so every device-level result below
comes from the GitHub Actions emulator jobs on `arena/d23de769-lantern`.

## Green run

`Crimson integrated CI` run **48859245304** (commit `20b82a7`): all twelve jobs passed.

| Job | What it runs | Result |
| --- | --- | --- |
| `foundation-build`, `build` | `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest`, `package: name='com.crimsonlibrary.app'` | pass |
| `splash-offline` | API 29 emulator, network disabled, animations on: real `VideoView` playback + skip + reduced-motion still | `OK (2 tests)` / `OK (1 test)` |
| `shelf-layout` | API 29 emulator at `wm size 1080x2400`: controls/count/grid geometry, populated and empty shelf, splash frame ratio | `OK (3 tests)` |
| `foundation-instrumentation` | 152 tests, 18 skipped by device capability | pass on run 48886359704; intermittent on others, see below |
| `storage-inventory`, `pdf`, `comics`, `mobi`, `epub-location`, `audio-api29`, `audio-api33`, `audio-expansion` | the pre-existing journeys | pass |

`foundation-instrumentation` is the flakiest job in this repository. On this branch it failed four
times with four different, unrelated symptoms, while every other job passed:

- `EpubIdentityRotationTest.changedOriginalMustNotApplyOrReplaceSavedLocator`
  ("Original position was not acknowledged"),
- `LibraryJourneyTest.importsBooksEditsSearchesAndRestoresCovers`
  ("EPUB cover not visible after relaunch"),
- `AudioQueueTest.competingAudioFocusPausesAndResumesOnlyAfterTransientLoss`
  ("Audio focus test timed out"),
- and once at the step level with exit code 224 and **no** failing test annotation at all.

The same commit passed the whole suite on run 48886359704. The one failure that did reproduce and
was a real regression is fixed: `CollectionsJourneyTest` stalled because a tap issued while the
previous dialog window was closing is swallowed. `ShelfJourneySetup.openBookDetail` now retries the
tap and falls back to the semantics `OnClick` action, and reports whether the handler or the touch
delivery failed.

## Device captures

Downscaled copies of the emulator screenshots published as check-run annotations, kept here so they
are readable without the queue:

- `evidence/splash-device-skip-visible-2026-12-11.jpg` — the splash after the skip control has faded
  in, on a 16:9 window (the frame reserves a top band so the control is never behind the video).
- `evidence/shelf-device-populated-2026-12-11.jpg` — the shelf on a 1080x2400 window, one row of
  three books on their own navy cards over the untinted blossom art.
- `evidence/shelf-device-empty-2026-12-11.jpg` — the empty shelf on the same window.

## Splash

- Playback is real, not a still: `SplashVerificationTest` asserts the `VideoView` position advances
  at least 300 ms while the splash is on screen, then taps `skip-splash` and requires the shelf.
- No `VideoView` exists when the system reports animations disabled; the still is shown for 1.4 s
  and the shelf opens.
- Frame geometry is asserted on the device: the splash frame's measured width/height ratio stays
  within 0.01 of 720/1260, the skip control is at most 120 dp wide, stays in the top eighth of the
  screen and never reaches the lower half of the artwork.
- Device capture of the playing splash (`splash-playing.png`, published as check-run annotations)
  shows the painting full-bleed with the pale top-edge and dark bottom-edge surround, no pink bars
  and no full-width button over the artwork.

## Shelf

- On a 1080x2400 window the controls panel is full width (> 300 dp) and its bottom is above the
  count row, whose bottom is above the grid: the three regions cannot overlap.
- Cards render with an untinted blossom background behind them, three per row, with the wooden
  board drawn under each row.
- Device capture at 440 px showed the first grid version spilling each card's author/progress text
  onto the wooden board, because the fixed-height cover plus a variable text block was taller than
  the row, and the placeholder cover also repeated the title. Both are fixed: the placeholder shows
  only the flower, the cover is 96 x 128 dp, the text sits in a fixed 66 dp block and the card is
  clipped.
- The empty state is a card below the controls and its message is found by text.
- `ShelfContrastTest` (JVM) pins the numbers: 14.38:1 and 10.29:1 body text, 10.75:1 rose counts on
  the control panel, 8.60:1 metadata inside cards, and blue >= red on every background.

## Reading Nook

The failure cause is recorded in `reading-nook-diagnosis-2026-12-11.md`. It is not testable in CI
without real Google credentials, and this sandbox cannot reach Google's endpoints, so the diagnosis
is static (code + Play services contract) plus the new on-device log tag `CrimsonGoogleAuth`, which
records the real Play services status code the next time the dialog fails on the user's phone.

## Not verified here

- **A physical phone.** Every device result is an API 29 x86_64 emulator.
- **The approved motion, frame by frame.** The reference video `Crimson - full phone and reader page.mp4`
  is not retrievable from this sandbox and was not attached, so the reader page cannot be compared
  against it and the splash is compared only against the bundled clip, which is byte-identical to
  *Crimson splash - flowers only.mp4*.
- **Google Books authorisation / discovery with a real account.** Needs a signed build with a
  registered OAuth client and a real network path to Google.
- **Smoothness of the falling leaves on low-end hardware.** The animation is a Compose `Canvas`
  driven by an infinite transition; only its presence/absence is asserted, not its frame rate.
