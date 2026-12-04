# Crimson Android foundation

This is a standalone Android application project. It is deliberately isolated from the existing Lantern/Lore application module.

- **Application ID:** `com.crimson.library`
- **Package:** `com.crimson.library`
- **Minimum Android:** API 26
- **UI:** Jetpack Compose, dark plum library shell and parchment text reader
- **Catalogue:** Room database with separate Work, Edition, FileAsset, ReadingPosition, Bookmark and ListeningPosition entities
- **EPUB engine:** Readium Kotlin Toolkit 3.0.0, using its reflowable EPUB navigator
- **Book-file imports currently implemented:** EPUB, PDF, MOBI, AZW3, HTML, HTM, DOCX and TXT through Android's Storage Access Framework
- **Audiobook imports currently implemented:** MP3, M4A, M4B, AAC, FLAC, OGG and WAV
- **Audio engine:** AndroidX Media3 ExoPlayer and MediaSessionService, with service-owned playback

## Build

From the repository root:

```bash
./gradlew -p crimson-app :app:assembleDebug :app:testDebugUnitTest
```

The standalone project has its own settings and dependencies. It does not join or replace the existing `:app` project.

## Current scope and limitations

The current catalogue import path accepts EPUB, PDF, MOBI, AZW3, HTML/HTM, DOCX and TXT files into Crimson-managed private storage, computes SHA-256 while copying, re-reads the managed copy to verify the checksum, and commits Work/Edition/FileAsset records transactionally. The shelf now includes every non-audio imported book format rather than silently hiding EPUB or other document editions. Reader availability is intentionally explicit: TXT, EPUB, PDF, HTML/HTM and DOCX can currently be opened. PDF uses Android PdfRenderer with page navigation, pinch zoom, edition-scoped progress and page bookmarks. HTML uses an offline WebView with JavaScript and remote network requests disabled, local sibling assets restricted to the imported document folder, scroll restoration, zoom controls and edition-scoped bookmarks. DOCX is converted locally from its WordprocessingML document body into a readable HTML view, preserving paragraphs, bold/italic/underline runs and tables; advanced Word layout, tracked changes and embedded media are not yet supported. MOBI, AZW3 and DOCX are catalogued and preserved but their readers are still pending. TXT uses the line/scroll reader. EPUB package metadata (title, author, description, language, publisher and cover image) is extracted into the catalogue; the cover is stored privately and displayed on the shelf. EPUB opens through Readium's reflowable navigator, restores a serialized EPUB Locator, records progression, offers table-of-contents navigation, and stores locator-based bookmarks. The TXT reader recognises UTF-8/UTF-16 byte-order marks, stores a line-and-scroll-offset locator per edition, restores that position when reopened, rejects stale out-of-order progress writes, and supports edition-scoped bookmarks with jump-back chips. The reader's Back action explicitly awaits a final position write before returning to the shelf.

The audiobook path currently accepts files with MP3, M4A, M4B, AAC, FLAC, OGG and WAV extensions, copies each selected file into Crimson-managed private storage, verifies the copy with SHA-256 before committing its catalogue records, and gives it its own edition-scoped listening position. Extension acceptance is not a codec guarantee: actual decoding still depends on Android/Media3 support for the file's contained codec, and playback errors are surfaced in the app. The Listen shelf filters for all seven accepted formats and displays saved listening progress separately from reading progress. A Media3 service owns the player/session so playback can continue outside the Activity; listening checkpoints are written during playback and on pause/seek events. The Listen shelf includes a Now Playing strip with play/pause and ten-second skip controls; the MediaSession notification/system controls remain available outside the app.

MOBI and AZW3 reader implementations are not available yet; importing and catalogue preservation are implemented. DOCX conversion currently reads the main document body and supports paragraphs, basic bold/italic/underline runs, line breaks, tabs and tables. It does not yet render headers/footers, tracked changes, embedded images, charts, floating layout, footnotes or advanced page styling. DOCX parsing runs off the main thread and enforces compressed-file, entry-count, expanded-size and document-body limits. EPUB is an initial reader integration, not yet a fully accepted reader. Metadata extraction and shelf cover rendering are implemented; build run 47392120519 successfully assembled the metadata-extraction revision. Runtime import and cover display still need emulator acceptance. Remaining reader gaps include: broad publication compatibility, image-heavy and fixed-layout publications, accessibility, font/theme controls, robust bookmark navigation, and process-death restoration still require runtime acceptance. M4B chapter parsing, multi-file audiobook chapter grouping, and audio metadata extraction remain outstanding. Playback speed presets (0.75x, 1x, 1.25x, 1.5x, 2x) and 5/10/15/20/30/45/60/90-minute sleep timers are available in the in-app Now Playing panel; selected playback speed is stored with the edition's listening checkpoint and restored when reopened. Sleep timer countdown is owned by MediaSessionService, so it continues when the Activity is destroyed or the app is backgrounded. The timer is not persisted across service/process death. Headset/lock-screen runtime verification remains outstanding. Journal and Profile are navigation placeholders. It is currently line/scroll-offset based and should not be represented as a reflow-stable locator for other formats.

This is an implementation foundation, not a release-ready library. **Build status (4 December 2026):** GitHub Actions run [47360821397](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47360821397) successfully assembled the standalone debug APK and uploaded the `crimson-debug-apk` artifact (18.5 MB). This verifies compilation and unit-test task completion only. It does **not** verify runtime playback. Real MP3/M4A playback, background playback, notification controls, audio-focus/headphone interruption handling, source-removal behaviour, offline playback and force-stop/reopen position restoration remain unverified and must pass on an emulator before the audiobook milestone is accepted.

The EPUB integration uses Readium Kotlin Toolkit 3.0.0 under its BSD 3-Clause license. The reader uses the existing edition-scoped Room reading-position and bookmark records; it does not convert EPUB positions into TXT line offsets.

## Next verification gate

The next engineering gate is an emulator-backed runtime suite using real, known-good fixtures for every implemented reader and claimed audio format, including local HTML assets and blocked external requests, HTML/DOCX scroll and bookmark restoration, DOCX formatting/table fixtures, PDF page rendering/zoom/bookmarks, and codec/container variants of M4B and M4A. It must verify import into app-private storage and SHA-256 equality; successful decode and playback; play/pause/seek; background and screen-off playback; MediaSession notification controls; audio becoming noisy/headphone disconnect behaviour; offline playback after the original provider source is unavailable; and listening-position restoration after Activity recreation and genuine process death. Capture test logs and screenshots where visual state is relevant. Do not mark a scenario passed from compilation, mocked callbacks or UI assertions alone.
