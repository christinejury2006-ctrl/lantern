# Crimson splash and shelf visual parity — 2026-12-11

## What was compared

| Item | Source | Facts |
| --- | --- | --- |
| Approved splash video | Drive `Crimson splash - flowers only.mp4` (id `1jnJpj7VeRXr8FdMIkxRrV43VpQyQF5iW`) | 720 × 1260, 8.000 s, 24 fps, 389,530 bytes |
| Bundled splash video | `crimson/app/src/main/res/raw/crimson_splash.mp4` | 720 × 1260, 8.000 s, 24 fps, 389,530 bytes, sha256 `5fe52c5a…fc448` |
| Reduced-motion still | `crimson/app/src/main/res/drawable-nodpi/crimson_splash_still.webp` | 360 × 630 frame **from that video**, includes the finished `Crimson` lettering |
| Reported phone screenshots | user, 2026-12-11 17:56–17:59 | splash, shelf, Reading Nook at 1080 × 2400 logical |
| Concept walkthrough | Drive `Crimson - full phone and reader page.mp4` (id `1c8utdjsh6zZj7Oc1XSiE5GJrjAJnkeH7`) | 540 × 1120, 31 s — **not yet inspectable** (Drive download blocked in this sandbox) |

The bundled video is byte-for-byte the approved file, so the picture, framing, lettering and
petal motion were never wrong in the app. The defect was how the frame was placed in the window.

## Why the splash looked wrong

`CrimsonSplash` drew the still with `ContentScale.Fit` over a flat `#E5C6C7` box and let the
`VideoView` fill the window. On a 1080 × 2400 phone (aspect 0.45) a 720 × 1260 frame
(aspect 0.571) can only fill 1890 of 2400 px: **21 % of the screen became flat pink bars**
(~255 px top and bottom), and the full-width `Continue to library` pill sat in the bottom bar,
overlapping the painting. That is exactly what the 17:56 screenshot shows.

Frame analysis of the approved video (decoded locally with PyAV):

- 0.0 s — painting only, no lettering; petals already drifting.
- 3.5–4.0 s — the wide `Crimson` script lettering fades in over the water.
- 4.0–8.0 s — lettering stays; petals and birds keep moving; last frame is the finished card.
- Mean frame-to-frame luminance change is small (0.017/255), so the motion is gentle drift, not
  a zoom or pan. Any animation added by the app would be wrong.

## What changed

- **No bars.** The frame is centred at its exact 720 : 1260 aspect (never cropped, never
  stretched) and the space above and below is filled with a surround built from the same approved
  frame (`crimson_splash_backdrop.webp`, 108 × 240): a vertical gradient whose top stop is the
  frame's own top-edge colour (235, 209, 201) and whose bottom stop is its bottom-edge colour
  (82, 62, 49), with a translucently blurred copy of the frame over it for painterly texture.
  Because the surround starts on the exact edge colour, the seam is not visible; the flat
  `#E5C6C7` fill is gone. A light vignette only at the outermost edge keeps status-bar icons
  legible.
- **Unobtrusive skip.** A 64 × 44 dp `Skip` pill, 86 % opacity, Serif 13 sp, top-right inside
  the surround, fading in after 1.5 s. It is no longer a full-width pink button over the art.
  Back still skips, and an 11 s watchdog (paused in the background) still guarantees exit.
- **Reduced motion.** `ValueAnimator.areAnimatorsEnabled()` is still the switch: the completed
  frame, including the lettering, is shown for 1.4 s and the library opens. No video surface is
  created in that mode.
- **Shelf chrome is navy, not plum.** A complete crimson/navy `darkColorScheme` replaces
  Material's baseline purple secondary containers (which tinted chips, cards and dialogs), and
  book cards use navy `#1b2030` instead of plum `#271e2b`.
- **The blossom overlay is untinted.** `crimson_rich_blossoms.png` is drawn at full opacity with
  no plum wash. Readability comes from opaque panels on top of it, not from recolouring the art.
- **Falling leaves plus a few petals.** A new 96 × 96 crimson leaf asset drifts with the existing
  12-fleck motion; every fourth fleck is a blossom petal. Reduced-motion and backgrounded states
  still stop all motion.

## Shelf spacing and readability

The controls used to be three bare rows painted straight onto the blossom artwork, and the count
and empty message were unbacked text over pink flowers. Now:

- a rounded navy panel (`#f00e101d`) with a soft crimson hairline holds Sort / Format / List and
  Status / Duplicates / Select;
- the count row has 14 dp breathing room above and 10 dp below;
- the empty state is a 20 dp rounded card with a Serif heading, body copy and an import hint;
- book cards are 14 dp rounded, 12 dp padded, with 3–4 dp line spacing and a 14 dp/18 dp gap
  between rows;
- `ShelfContrastTest` (JVM) locks the palette: primary text ≥ 7:1, secondary and crimson
  metadata ≥ 4.5:1 even against a worst-case bright blossom showing through the 94 % panel, and
  every shelf background must stay navy (`blue ≥ red`).

## Verification status

Verified here: file identity and frame analysis of the approved video; static resource checks
(`python3 -m unittest discover -s crimson/tests -p 'check_*.py'`); emulator runs in CI (splash
playback, skip, reduced motion, phone-sized shelf screenshots).

Not verifiable here: the 31 s concept walkthrough (Drive downloads are blocked in this sandbox;
the user is attaching the file), and any visual judgement of the final render on the physical
phone. The PR carries emulator screenshots until the concept video can be matched frame by frame.

## Installing without losing the library

`com.crimsonlibrary.app` is unchanged, the database version is unchanged, and `allowBackup` stays
`false`, so an in-place update (`adb install -r`) keeps every installed book, the cloud catalogue
and the Reader state. Do **not** uninstall. An update requires the same signing key as the
installed copy:

- CI debug APKs are signed with the CI debug keystore and will be rejected by
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE` on a phone signed with another key.
- `crimson/app/build.gradle.kts` now optionally reuses the installed keystore when
  `crimsonStoreFile`, `crimsonStorePassword`, `crimsonKeyAlias` and `crimsonKeyPassword` are
  supplied (Gradle properties or `CRIMSON_KEYSTORE_*` environment variables). Without them the
  build is unchanged.
