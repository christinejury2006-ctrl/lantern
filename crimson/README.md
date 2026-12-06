# Crimson Android — phase 0

Crimson is a separate Gradle project, not a replacement for Lore. Current code contains an **unverified early offline library implementation**. EPUB reading, metadata/cover extraction, cloud and the acceptance tests are not complete. Do not rely on it for personal files. The architecture, security, engine feasibility and verification gates are documented in [`../docs/crimson/phase-0-audit.md`](../docs/crimson/phase-0-audit.md).

From the repository root, with JDK 17 and Android SDK 34 installed:

```sh
./gradlew -p crimson :app:testDebugUnitTest :app:assembleDebug --no-daemon
```

Debug APK: `crimson/app/build/outputs/apk/debug/app-debug.apk`. It uses the debug signing key of the build machine. A GitHub Actions debug artifact signed by another key cannot update an existing installation signed with a different key. No Firebase project or OAuth credentials are configured. Do not reuse Lore's `google-services.json` or release signing key.

## Build and integrated verification

From the repository root, run the Crimson module checks with:

```bash
crimson/ci/gradle-retry.sh :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

The single Crimson GitHub Actions workflow is `.github/workflows/crimson-ci.yml`. It retains foundation, storage inventory, EPUB position/recovery, PDF, MOBI, and audiobook API 29/API 33 checks as jobs against the same integrated application branch.


## Supported reader scope

Crimson's product formats are PDF, EPUB, legacy MOBI (KF7 subset), audiobooks, and comics. DOCX, TXT, HTML/HTM and AZW3/KF8 are not supported. Comics are planned as a dedicated CBZ/CBR image-page reader; they must not be routed through EPUB or PDF readers. See `docs/crimson/format-capabilities.md` and `docs/crimson/research/heavy-book-rendering-and-comics.md`.
