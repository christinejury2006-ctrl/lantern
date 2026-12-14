# Crimson Android

Crimson is the standalone Android personal-library application maintained on `main`, with application ID `com.crimsonlibrary.app`.

## Supported formats

Crimson's active format paths are PDF, EPUB, legacy MOBI (KF7 subset), audiobooks, and comics (CBZ/CBR). DOCX, TXT, HTML/HTM, HTML bundles, and AZW3/KF8 are retired or unsupported. See [`docs/crimson/format-capabilities.md`](../docs/crimson/format-capabilities.md) for boundaries and verification gaps.

## Build

Use JDK 17 and Android SDK 34. The repository-root Gradle project maps `:app` to `crimson/app` and `:focus-fixture` to `crimson/focus-fixture`:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :focus-fixture:assembleDebug
```

The debug APK is produced at `crimson/app/build/outputs/apk/debug/app-debug.apk`. It uses the build machine's debug key and is not a signed release. Release packaging is fail-closed and requires the persistent external signing key; follow the [Android signing and upgrade runbook](../docs/crimson/android-signing.md).

The integrated emulator suites are defined in `.github/workflows/crimson-ci.yml`; the artifact build gate is `.github/workflows/crimson-build-gate.yml`. The protected, manual release path is `.github/workflows/crimson-signed-release.yml`. All use the repository-root Gradle project. Do not weaken or skip the required instrumentation suites.

## Firebase and releases

No Firebase app config or service credentials are committed. Provision Crimson as its own Android app, then provide its own `google-services.json` at `crimson/app/google-services.json` locally or through the `CRIMSON_GOOGLE_SERVICES_JSON_BASE64` CI secret. Never reuse Lore's old package-specific config or access its `/users` collection. The shared Firestore rules preserve `/users/{uid}` and isolate Crimson under `/crimsonUsers/{uid}`; do not deploy rules without comparing them with the current live rules first.

Live-account Drive/Firebase/FCM acceptance and signed release readiness remain separate gates. This repository separation does not claim those external checks have passed.
