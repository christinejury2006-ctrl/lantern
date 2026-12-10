# Crimson Android

Crimson is a separate personal Android library application inside the Lantern repository. It remains separate from Lore. The canonical working branch and review surface are `arena/a383a1e2-lantern` and PR #7.

## Supported formats

Crimson supports only:

- PDF
- EPUB
- Legacy MOBI (KF7 subset)
- Audiobooks
- Comics (CBZ and CBR)

DOCX, TXT, HTML/HTM and AZW3/KF8 are not supported. Each format has its own appropriate reader engine. The library, metadata, progress, bookmarks, offline handling, storage and backup services are shared.

## Build

From the repository root, with JDK 17 and Android SDK 34 installed:

```sh
./gradlew -p crimson :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

The integrated Crimson GitHub Actions workflow is `.github/workflows/crimson-ci.yml`. It contains build, instrumentation, storage, PDF, EPUB, MOBI, comic and audiobook checks against the same branch.

Debug APK: `crimson/app/build/outputs/apk/debug/app-debug.apk`. It uses the debug signing key of the build machine. A GitHub Actions artifact signed by another key cannot update an installation signed with a different key.

## Comic reader

The comic reader handles CBZ and CBR image archives independently from EPUB and PDF. It indexes image entries, sorts page numbers naturally, extracts only the requested page, bounds image dimensions and decoding memory, and saves the page position and bookmarks in the library database. Password-protected and multi-volume CBR archives are rejected. Large real-world comic collections and solid-RAR performance still require benchmark evidence.

## Storage

The ordinary import path retains verified originals under app-private `filesDir/originals`, with covers under `filesDir/covers`. Cloud backup and restore use the supported-format allowlist and checksum verification. Storage-budget policies must not be bypassed by a reader or cache.

See `docs/crimson/format-capabilities.md` for the exact format boundaries and current verification gaps.
