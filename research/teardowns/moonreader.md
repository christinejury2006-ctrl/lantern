# Moon+ Reader — Teardown (Priority 4)

**Evidence:** [DOC] official site (moondownload.com) + Play Store listing fetched. Closed source. **The supplied Crimson concept video is not present anywhere in this repository** (searched the tree; no video assets), so pixel-level visual comparison is an evidence gap; comparison below is against Moon+'s documented interaction model.

## Reader experience (borrow heavily)
- **Typography [DOC]:** line spacing, font scale, bold/italic/shadow, alpha colours, justified alignment + hyphenation, intelligent paragraph handling (indent/trim blank lines), fading edge, 10+ themes incl. day/night, blue-light filter to 95%, eye-health breaks.
- **Input model [DOC]:** 24 customisable operations (tap zones, swipes, hardware keys) mapped to 15 events (search, bookmark, theme, navigation, font size…); volume/camera/search/back keys page; left-edge slide = brightness; multi-point touch; tilt-to-turn (Pro).
- **Page motion [DOC]:** 5 page-flip animations incl. real page-curl with speed/colour/transparency; 5 auto-scroll modes (rolling blind, pixel, line, page) with live speed control.
- **Annotations & stats [DOC]:** highlight, annotation, dictionary/translation, share; **reading statistics per book (time, speed)**; bookmarks/highlights/notes sync via Dropbox/WebDAV backup-restore.
- **Library [DOC]:** bookshelf with Favorites/Downloads/Authors/Tags, custom covers, OPDS + personal Calibre server browsing, formats: EPUB, PDF, DJVU, AZW3, MOBI, FB2, PRC, CHM, CBZ, CBR, UMD, DOCX, ODT, RTF, TXT, HTML, MD, archives.

## Visual comparison (vs concept, where the video is unavailable)
Sequence Moon+ is documented to follow: library shelf → tap cover → full-bleed page, chrome fades → tap centre = controls, tap edges/volume = flip (curl) → long-press = selection/highlight → slider = chapter scrubbing with stats. Any Crimson reader must meet: gesture-remappability, brightness edge-slide, 5+ paging modes, per-book typography overrides, reading-time statistics. These are encoded as backlog items B-R1..B-R6 with the video comparison marked BLOCKED until the concept file is supplied.

## Reject
- Feature sprawl without information hierarchy (46 localisations, dozens of toggles) — Crimson should ship curated defaults + remappable gestures, not a settings swamp.
- Dropbox/WebDAV as the *only* sync (no conflict model documented) — Crimson needs versioned progress records with last-write-wins + tombstones (Lore's Phase-0 audit pattern).

**Sources:** MR-1..MR-3.
