# Crimson Android — phase 0

Crimson is a separate Gradle project, not a replacement for Lore. Current code contains an **unverified early offline library implementation**. EPUB reading, metadata/cover extraction, cloud and the acceptance tests are not complete. Do not rely on it for personal files. The architecture, security, engine feasibility and verification gates are documented in [`../docs/crimson/phase-0-audit.md`](../docs/crimson/phase-0-audit.md).

From the repository root, with JDK 17 and Android SDK 34 installed:

```sh
./gradlew -p crimson :app:testDebugUnitTest :app:assembleDebug --no-daemon
```

Debug APK: `crimson/app/build/outputs/apk/debug/app-debug.apk`. It uses the debug signing key of the build machine. A GitHub Actions debug artifact signed by another key cannot update an existing installation signed with a different key. No Firebase project or OAuth credentials are configured. Do not reuse Lore's `google-services.json` or release signing key.
