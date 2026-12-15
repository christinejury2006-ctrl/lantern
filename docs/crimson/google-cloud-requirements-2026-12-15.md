# What Crimson actually needs from Google Cloud / Firebase — 2026-12-15

No new Google project and no new API key is assumed. Crimson reuses the existing Firebase project
selected in `.firebaserc` (**`lore-digital-library`**) and the already-installed app identity
**`com.crimsonlibrary.app`** with its permanent signing key.

## Verifiable from this repository (no console access needed)

- **Project**: `.firebaserc` → `projects.default = "lore-digital-library"`. `firebase.json` only
  wires Firestore rules/indexes; root `firestore.rules` keeps Lore under `/users/{uid}` and adds
  Crimson's separate `/crimsonUsers/{uid}` (owner-only, default deny).
- **App ID**: `crimson/app/build.gradle.kts` → `applicationId = "com.crimsonlibrary.app"`
  (commented as the installed-app identity; changing it would break in-place upgrades).
- **google-services.json**: **not committed and not present in a fresh checkout**
  (`**/google-services.json` is gitignored; the google-services Gradle plugin is applied only
  `if (file("google-services.json").exists())`). Therefore in the current tree Crimson builds and
  runs fully offline/local, and all Firebase calls are graceful no-ops (`CrimsonFirebase.appOrNull`
  → null means FCM token registration is skipped). So: the file is **missing locally, not
  incorrect** — it simply has not been provisioned for Crimson yet. It becomes required only for
  Firebase features (FCM push registration via anonymous Auth + Firestore `/crimsonUsers`).
  Expected location: `crimson/app/google-services.json` (local only), or the
  `CRIMSON_GOOGLE_SERVICES_JSON_BASE64` CI secret. It must be the file for package
  `com.crimsonlibrary.app` — Lore's `com.lantern.library` file must never be copied.
- **APIs the code calls** (from source):
  - Google Books API v1: `www.googleapis.com/books/v1/volumes` (search) and, when the user opts in,
    `volumes/recommended` + `volumes/recommended/rate` with scope
    `https://www.googleapis.com/auth/books` and locale `en_NG` (`discovery/GoogleBooksClient.kt`).
  - Google Drive API v3: `drive/v3/files`, `upload/drive/v3/files` (resumable), scope
    `https://www.googleapis.com/auth/drive.file` (`storage/GoogleDriveV3Gateway.kt`).
  - Firebase: Auth (anonymous), Cloud Firestore, Cloud Messaging (FCM) —
    `notifications/CrimsonFirebase.kt`, manifest `CrimsonMessagingService`.
- **OAuth client requirement** (from source): `GoogleDriveAuthorization` uses Play services
  Identity (`AuthorizationClient`), which requires an **Android OAuth 2.0 client** registered for
  package `com.crimsonlibrary.app` + the SHA-1 of the signing certificate that signs the installed
  APK (the permanent key). Unregistered → Play services status 10 / `DEVELOPER_ERROR`, which the
  app reports with the code via `describe(error)`.
- **API key**: optional. `BuildConfig.GOOGLE_BOOKS_API_KEY` comes only from
  `-PcrimsonGoogleBooksApiKey=…` or env `CRIMSON_GOOGLE_BOOKS_API_KEY` (never committed). Empty =
  anonymous per-IP quota (the known cause of intermittent HTTP 429s). If a key is used and is
  restricted to Android apps, requests must carry `X-Android-Package` + `X-Android-Cert`
  (SHA-1, uppercase hex, no separators) — Crimson already sends these
  (`googleBooksAndroidHeaders` / `androidAttestationHeaders`). Drive traffic uses the OAuth token,
  not the API key.
- **Package/certificate registration**: the app's signing-cert SHA-1 must be added to the Android
  app registration for `com.crimsonlibrary.app` in Firebase (Project settings → Your apps), which
  also creates the Android OAuth client. SHA-256 is needed for some Play/FCM features. The keystore
  itself stays outside the repo; release signing reads `CRIMSON_KEYSTORE_PATH/PASSWORD/ALIAS/KEY_PASSWORD`
  from env only, and debug builds can reuse the installed key via `crimsonStoreFile/...` properties
  so updates install in place (`allowBackup="false"` means uninstalling would delete the library).
- **Notification relay**: `workers/crimson-notification-relay` expects a dedicated service account
  with only `roles/datastore.viewer` + `roles/firebasecloudmessaging.admin`, with its key in
  Cloudflare Worker secrets only.

## Requires checking your Google Cloud / Firebase console (cannot be verified from the repo)

1. In project `lore-digital-library`, an **Android app registration for `com.crimsonlibrary.app`**
   exists, with the **SHA-1 (and SHA-256) of Crimson's permanent signing key** added, and its
   `google-services.json` downloaded (place locally at `crimson/app/google-services.json`).
2. APIs enabled in that project: **Google Books API**, **Google Drive API**, **Firebase Cloud
   Messaging**, **Cloud Firestore**, **Firebase Authentication** (Anonymous provider enabled).
3. An **OAuth 2.0 Android client** exists for `com.crimsonlibrary.app` + cert SHA-1 (usually
   auto-created by the Firebase SHA-1 step; otherwise create under Credentials).
4. Whether a **Cloud API key** exists for Books and, if used, its restrictions: API restriction =
   Google Books API (Drive is OAuth-token based), app restriction = Android apps with package
   `com.crimsonlibrary.app` and cert SHA-1. Note the `google-services.json` `api_key` is
   Firebase-scoped and automatically restricted — a separate Cloud API key is needed if you want
   key-attributed Books traffic. Pass it via `CRIMSON_GOOGLE_BOOKS_API_KEY`; never commit it.
5. OAuth consent screen: `drive.file` and `books` are **sensitive/restricted scopes** — the project
   must be in Testing with your Google account added as a test user, or verified. (Only matters
   for the first real Drive/Books sign-in.)
6. Deployed Firestore rules actually match the checked-in combined rules (export/compare before any
   deploy; deploying replaces the whole ruleset — Lore's `/users` rules must be preserved).
7. The relay Worker's service account and FCM HTTP v1 delivery (see `docs/crimson/firebase-setup.md`).

## Phone-only instructions (if console changes are needed)

On your phone, open **Firebase console** (or Google Cloud console) in the browser:
1. Select project **lore-digital-library** → **Project settings (⚙) → Your apps** → select the
   Android app with package **com.crimsonlibrary.app** (if missing: **Add app → Android**, enter
   `com.crimsonlibrary.app`, nickname "Crimson").
2. Under **SHA certificate fingerprints → Add fingerprint**, paste the **SHA-1** of Crimson's
   signing key (and SHA-256). The app can print its own current SHA-1 in the authorization error
   detail; or use `keytool` on the keystore on a computer.
3. **Download `google-services.json`** on that page and move it to the Crimson project at
   `crimson/app/google-services.json` on your computer (it is gitignored; do not paste it anywhere).
4. Rebuild/install with the same signing key: `./gradlew :app:assembleDebug` (debug picks up the
   installed keystore via `crimsonStoreFile`… properties), then `adb install -r` — **never
   uninstall**, because `allowBackup=false` would delete the imported library.
5. In **Google Cloud console → APIs & Services → Library**, enable **Google Books API** and
   **Google Drive API** for `lore-digital-library`.
6. In **APIs & Services → Credentials**, check the Android OAuth client for
   `com.crimsonlibrary.app`; optionally create an API key restricted to the Books API and to the
   Android app (package + SHA-1), and pass it to the build via `CRIMSON_GOOGLE_BOOKS_API_KEY`.
7. In **Firebase → Authentication → Sign-in method**, enable **Anonymous**.
8. In **Cloud Messaging**, confirm FCM is enabled; in **Firestore → Rules**, compare the deployed
   rules with the repo's `firestore.rules` before deploying anything.

## Real-flow testing status (2026-12-15)

- Run here: `python3 -m unittest discover -s crimson/tests -p 'check_*.py'` → 44 tests OK
  (structure, identity, separation, signing hooks, schema unchanged).
- Not run here (no JDK/Android SDK/emulator in this sandbox): Gradle build, JVM unit tests,
  emulator journeys — run `./gradlew :app:testDebugUnitTest :app:assembleDebug
  :app:assembleDebugAndroidTest` and the `crimson-ci.yml` emulator suites where the SDK exists.
- Not verifiable without your console/account: real Google sign-in (OAuth client + cert),
  real Books API responses (429 vs 200, key restrictions), real Drive upload/download round-trip,
  real FCM delivery through the relay, deployed Firestore rules. The app degrades gracefully in
  each case (status-code messages, cached/offline recommendations, local-only library).
