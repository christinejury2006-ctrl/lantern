# Crimson — concise unresolved issues

Last updated: Assignment 08H. This is a working register, not an acceptance declaration.

## Defects

- EPUB text locator capture has failed intermittently on an emulator (08G run 47357764192). The visible-node selector and guarded checkpoint changes now avoid silently overwriting an exact locator when text capture fails. ID-less generated content and three force-stop cycles pass in 08H CI, but stress coverage and root-cause confirmation are incomplete.
- One audio force-stop restoration check failed on displayed time in 08I run 47387276783; later runs passed. Media-item transition and error paths were guarded against overwriting saved position, but the exact cause and sustained reliability need further investigation.
- Emulator reboot smoke intermittently resolved to the launcher or reported Error type 3 in earlier runs; app versus emulator versus harness cause is not established.

## Known limitations

- EPUB image-only content has approximate progression/bookmark fallback, explicitly labelled; exact legacy chapter/offset mapping is unavailable. No promise is made for all complex text layouts or changed EPUB contents.
- Collections are local named groups, and series metadata is manually entered per book. No sync, collection rename/reorder, automated series discovery or fractional series numbering yet. Removing a collection does not delete books.
- Audiobook coverage is limited to generated samples on API 29; broad codec/container diversity and API 33+ notification permission behavior remain unverified. See Assignment 10 below.
- AZW3 is unsupported; MOBI and DOCX have bounded readers with substantial limitations described below. PDF zoom is button-driven; text selection and annotations remain unimplemented.
- Readium runtime license declarations and notices require pinned provenance, shipping/NOTICE review and legal sign-off before release; see assignment 08E. Media3 adds transitive dependencies; refresh the runtime inventory and distribution notices before release.

## Unverified behaviour / acceptance gates

- Real process death during every SAF import boundary, third-party provider diversity, and historical device database/media migration remain unverified.
- Offline reboot with a saved book and reconnect without restarting remain unverified. 08G corrected earlier claims that disabling radios alone established network disconnection.
- PDF/EPUB coverage remains limited to tested fixtures and API 29 emulator; multi-device compatibility, complex PDFs and broad real-world EPUB corpus remain unverified. Overall offline acceptance remains **FAIL**.

### PDF zoom and DOCX increment
- PDF zoom is button-driven and scales a bounded raster; high magnification may be soft. Zoom/pan are not persisted, and pinch/tiling have not been implemented or proven.
- DOCX is a bounded simplified text reader, tested with a generated fixture on API 29 only. Rich formatting, images, links, table layout, complex numbering, footnotes and tracked changes are not faithfully supported; save/restore is paragraph-level. Independently authored files, force-stop and reboot need testing. See `assignment-08j.md`.
- This branch still has no grouped work/edition picker and its existing per-book position cannot be represented as independent progress for multiple editions of one work.

### HTML bundle increment
- ZIP bundle reader is tested with a generated HTML/CSS/PNG fixture on API 29; fonts, independently authored bundles, real-device behavior and actual process death during import are not proven. External content and scripts are blocked; other-document links are not supported. Position is approximate WebView pixel offset and can shift with layout.
- There is no product UI for deleting books or their retained files; HTML bundle deletion integration is therefore not implemented. Reconstructible extraction caches are removed on normal reader close, but crash leftovers can remain until reopen or OS cache cleanup. See `html-bundle-increment.md`.

### Assignment 09 partial reader expansion
- This supersedes the earlier DOCX note that said images/table layout were wholly absent: simple rows/cells and bounded embedded images now render, but rich Word fidelity and real-world DOCX compatibility remain unproven. Headers/footers, merged/nested table fidelity, page navigation, complex numbering and style inheritance remain incomplete.
- An independently authored legacy MOBI sample passed an offline emulator journey, but the custom reader is intentionally limited to unencrypted KF7 BOOKMOBI with uncompressed/PalmDOC text and UTF-8/CP1252. HUFF/CDIC and AZW3/KF8 are unsupported. Do not interpret one sample as broad Kindle compatibility. See `format-capabilities.md` and `assignment-09.md`.

### Assignment 10 audiobook increment
- MP3 ID3 CHAP, MP4 Nero `chpl`, and FLAC Vorbis comment `CHAPTERnnn` lists are supported; QuickTime chapter tracks, chapters in other containers and complex metadata remain unverified. Unsupported chapter metadata falls back to file-track navigation. Chapter sleep checks the boundary periodically, so it may pause slightly after it. Track-end sleep pauses after the next track transition, not sample-exactly at the boundary.
- Queue snapshots now restore multiple books after force-stop and process kill in targeted API 29 tests. Recovery validation and failure coverage have gaps detailed in `assignment-11.md`; added books start at their beginning. Progress is per file-track, not an independently persisted chapter record; chapter is derived from current position.
- MediaExtractor checks the first sample for encryption, but this is not proof that every encrypted/partially encrypted file is rejected; no DRM circumvention is implemented. Container acceptance does not prove the audio decoder can play every encoding.
- No real-device, actual wired headset/Bluetooth control, lock-screen interaction, or diverse independently authored audiobook verification. API 29 and 33 emulator tests exercise notification controls/background/screen-off and generated files, not a hardware route. No general book deletion UI exists. See `assignment-10.md`.

### Assignment 11 remaining acceptance gaps
- Queue reconstruction skips unavailable items and warns; if the active item is missing it selects the first remaining entry paused rather than applying the missing item's position to another book. The snapshot is bounded to 4,096 entries; validation is based on source ID, track ID and title, not a content hash. Current position is periodically checkpointed (two seconds while playing), so sudden death can lose the latest interval. Restart after device reboot, missing active book, invalid saved JSON, disappearing files during playback, repeat/shuffle and duplicates under races have not received targeted tests.
- Simulated noisy broadcast pauses playback; physical wired/Bluetooth routes, calls, focus ducking/resume policy, service-stop behavior and Android 13 denied-permission notification visibility/control remain unverified. No blanket claim of complete interruption coverage.
- Earlier foundation [47503067116](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067116) failed from unstaged fixtures and a lazy-list UI assertion. The staged tests now run in dedicated workflows and the sort check accounts for lazy viewports; [47528254995](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254995) passed the broad suite. See `assignment-11.md` for explicit staged-test exclusions and focused runs.

### Assignment 11B follow-up
- Missing current track/book, actual emulator reboot with explicit app relaunch, and repeated transient/permanent focus requests from a separate test APK were exercised on API 29. The fallback is paused and warns; its position is not transferred to another book. Missing-file behavior after reboot is tested separately rather than in one combined scenario.
- Physical headphones, Bluetooth and telephony remain unverified; one-service/two-controller testing does not prove every possible session race. See `assignment-11.md` for actual results.

### Assignment 12 HTML increment (partial)
- Standalone HTML/HTM imports one selected document, not its sibling resources; relative CSS, fonts and images must currently be supplied inside a ZIP bundle. Standalone loading is confined to a per-book resource directory and no longer exposes the entire private originals directory.
- Bundles allow entry-document fragment links but not navigation to other HTML files. Bookmark/progress positions are pixel offsets and may shift with font size, theme, layout or device. Force-stop restoration is proven only for a generated ZIP fixture.
- Theme selection exists; dark rendering for one generated HTM was exercised on API 29. System-theme behavior, bundle themes, independent fonts, real-device selection/copy, missing resources, malformed content and broader security probes need targeted verification. ZIP extraction is into per-book private cache, not a persistent private resource directory. There is no Archive, Trash or restore feature in this Crimson branch; none was removed.
- Broad foundation [47539469199](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469199) failed its real EPUB saved-location assertion; attribution to the HTML changes is not established. A manual workflow rerun request returned HTTP 403. Focused HTML, audio, PDF and document workflows passed on the same application commit.
