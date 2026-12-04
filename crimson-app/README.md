# Crimson Android foundation

This is a standalone Android application project. It is deliberately isolated from the existing Lantern/Lore application module.

- **Application ID:** `com.crimson.library`
- **Package:** `com.crimson.library`
- **Minimum Android:** API 26
- **UI:** Jetpack Compose, dark plum library shell and parchment text reader
- **Catalogue:** Room database with separate Work, Edition, FileAsset, ReadingPosition, Bookmark and ListeningPosition entities
- **Imports currently implemented in code:** TXT, MP3 and M4A through Android's Storage Access Framework
- **Audio engine:** AndroidX Media3 ExoPlayer and MediaSessionService, with service-owned playback

## Build

From the repository root:

```bash
./gradlew -p crimson-app :app:assembleDebug :app:testDebugUnitTest
```

The standalone project has its own settings and dependencies. It does not join or replace the existing `:app` project.

## Current scope and limitations

The first vertical slice imports a TXT file into Crimson-managed private storage, computes SHA-256 while copying, re-reads the managed copy to verify the checksum, commits the Work/Edition/FileAsset records transactionally, and displays the imported text. The TXT reader recognises UTF-8/UTF-16 byte-order marks, stores a line-and-scroll-offset locator per edition, restores that position when reopened, rejects stale out-of-order progress writes, and supports edition-scoped bookmarks with jump-back chips. The reader's Back action explicitly awaits a final position write before returning to the shelf.

The audiobook path currently accepts MP3 and M4A, copies each selected file into Crimson-managed private storage, verifies the copy with SHA-256 before committing its catalogue records, and gives it its own edition-scoped listening position. A Media3 service owns the player/session so playback can continue outside the Activity; listening checkpoints are written during playback and on pause/seek events. The Listen shelf includes a Now Playing strip with play/pause and ten-second skip controls; the MediaSession notification/system controls remain available outside the app.

EPUB, PDF, MOBI, AZW3, HTML and DOCX are not implemented yet. M4B chapter parsing, multi-file audiobook chapter grouping, audio metadata extraction, playback speed, sleep timer and headset/lock-screen runtime verification remain outstanding. Journal and Profile are navigation placeholders. It is currently line/scroll-offset based and should not be represented as a reflow-stable locator for other formats.

This is an implementation foundation, not a release-ready library. The audiobook code has been added but is not yet build-verified or runtime-tested. CI, real MP3/M4A playback, background playback, notification controls, source-removal behaviour, offline playback and force-stop/reopen position restoration must pass before the audiobook milestone is accepted.
