# Crimson Android foundation

This is a standalone Android application project. It is deliberately isolated from the existing Lantern/Lore application module.

- **Application ID:** `com.crimson.library`
- **Package:** `com.crimson.library`
- **Minimum Android:** API 26
- **UI:** Jetpack Compose, dark plum library shell and parchment text reader
- **Catalogue:** Room database with separate Work, Edition, FileAsset and ReadingPosition entities
- **Current working import:** unprotected TXT files selected through Android's Storage Access Framework

## Build

From the repository root:

```bash
./gradlew -p crimson-app :app:assembleDebug :app:testDebugUnitTest
```

The standalone project has its own settings and dependencies. It does not join or replace the existing `:app` project.

## Current scope and limitations

The first vertical slice imports a TXT file into Crimson-managed private storage, computes SHA-256 while copying, re-reads the managed copy to verify the checksum, commits the Work/Edition/FileAsset records transactionally, and displays the imported text. The TXT reader recognises UTF-8/UTF-16 byte-order marks, stores a line-and-scroll-offset locator per edition, restores that position when reopened, rejects stale out-of-order progress writes, and supports edition-scoped bookmarks with jump-back chips.

EPUB, PDF, MOBI, AZW3, HTML, DOCX and audiobook import/playback are not implemented in this foundation yet. Listen, Journal and Profile are navigation placeholders. Reading-position persistence and bookmarks are wired into the TXT reader. It is currently line/scroll-offset based and should not be represented as a reflow-stable locator for other formats.

This is an implementation foundation, not a release-ready library. Runtime and CI verification must pass before the milestone is accepted.
