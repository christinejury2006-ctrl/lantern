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

Everything below is doable in the phone browser (console.firebase.google.com and
console.cloud.google.com both work on mobile). **Never paste passwords, tokens, private keys, the
keystore, or `google-services.json` contents into chat** — the app now shows you the two
non-secret values you need (package + SHA-1) directly on screen.

1. Open the **Firebase console** on the phone → select project **`lore-digital-library`**
   (from this repo's `.firebaserc`; confirm the project name/number there, not from memory) →
   **Project settings (⚙) → Your apps**. If there is no Android app for **`com.crimsonlibrary.app`**,
   **Add app → Android**, package `com.crimsonlibrary.app`, nickname "Crimson", register.
2. On that app's page → **SHA certificate fingerprints → Add fingerprint**: open Crimson on the
   phone → **Storage dialog → "Google Cloud app identity"** → copy the **Package** and
   **Signing cert SHA-1** shown there (this is the SHA-1 of the permanent key currently signing
   the installed APK) → paste both fingerprints (SHA-1 and SHA-256 if offered).
3. Still on that page, **download `google-services.json`** (phone download is fine). Then on a
   computer, move it to `crimson/app/google-services.json` in the Crimson checkout — it is
   gitignored (`**/google-services.json`) and must stay local; never commit or paste it. Rebuild
   and reinstall in place with your permanent key (`adb install -r`, never uninstall —
   `allowBackup=false` means uninstall deletes the imported library).
4. In **Google Cloud console → APIs & Services → Enabled APIs**, confirm for
   `lore-digital-library`: **Google Books API** and **Google Drive API** are enabled
   (enable from **Library** if missing); Firebase/FCM/Firestore/Auth are managed under Firebase.
5. **APIs & Services → OAuth consent screen**: add scopes
   `https://www.googleapis.com/auth/drive.file` and `https://www.googleapis.com/auth/books`;
   while "External", add your Google account as a **test user** (these scopes need verification
   before going public — test users work without it).
6. **APIs & Services → Credentials**: verify an **Android OAuth client** exists for
   `com.crimsonlibrary.app` + your SHA-1 (step 2 usually creates it; otherwise **Create
   credentials → OAuth client ID → Android** with the values from the app screen).
7. Optional, to stop the anonymous-quota 429s on Books search: **Create credentials → API key** →
   restrict to **Google Books API** and to **Android apps** (package + SHA-1 from the app screen) →
   at build time only: `CRIMSON_GOOGLE_BOOKS_API_KEY=<key> ./gradlew :app:assembleDebug` (or
   `-PcrimsonGoogleBooksApiKey=…`). Never commit it, never paste it in chat.
8. **Firebase → Authentication → Sign-in method** → enable **Anonymous**; **Cloud Messaging**
   is on by default with the json present; in **Firestore → Rules**, compare deployed rules with the
   repo's `firestore.rules` before any deploy (deploying replaces the whole ruleset — Lore's
   `/users` rules must be preserved).

After steps 1–6, the real test is on the phone: open Crimson → Storage → **Authorize Google
Drive** (consent screen appears, grant `drive.file`) → **Discover cloud library**; and in the
Reading Nook → **Connect Google Books** → `volumes/recommended` loads personalized recs. Until
then, none of this is claimed to work — see testing status below.

## Connection failure diagnosis (code audit, 2026-12-15)

What fails **today, in the current tree**, and why — all verifiable from source:

1. **Connect Drive / Connect Google Books fail deterministically right now.**
   `crimson/app/google-services.json` is absent (gitignored), so the google-services Gradle
   plugin is skipped (`crimson/app/build.gradle.kts:11`) and no `default_web_client_id` /
   OAuth client resource is generated. `Identity.getAuthorizationClient(...).authorize(...)`
   (`storage/GoogleDriveAuthorization.kt:16-27`) then fails with a Play services `ApiException`,
   typically **status 10 (DEVELOPER_ERROR)** — no registered Android OAuth client for
   `com.crimsonlibrary.app` + signing-cert SHA-1, or the wrong project. The app surfaces this
   verbatim in the Storage dialog (`MainActivity.kt:125-230`, `GoogleDriveAuthorization.describe`)
   as e.g. "Google Drive authorization failed: Google Play services status 10 (…)". Fix path is
   console step 1–3 below — no code change needed.
2. **Public Books search works today** (`GoogleBooksClient` → `GET books/v1/volumes`, no auth), but
   the build has **no API key** (`GOOGLE_BOOKS_API_KEY` empty unless
   `CRIMSON_GOOGLE_BOOKS_API_KEY` / `-PcrimsonGoogleBooksApiKey` is supplied at build time), so
   it uses the **anonymous per-IP quota** → intermittent **HTTP 429** on mobile networks (client
   retries 3× with backoff + Retry-After; then shows "Google Books is rate-limiting…").
3. **Personalized recommendations are blocked** behind the same missing OAuth client:
   `volumes/recommended` needs a Bearer token with scope `auth/books`
   (`GoogleBooksClient.personalizedRecommendations`); without consent-screen scope + Android
   client you get 401/403.
4. **Drive REST never runs without a token** — the UI gates every backup/discovery/restore on
   `driveAuthorized` (`MainActivity.kt:296,480` → `GoogleDriveV3Gateway`), and the gateway calls
   `drive/v3` + `upload/drive/v3` (`GoogleDriveV3Gateway.kt:603-604`) with `drive.file` scope.
   With Drive API disabled in the project you'd see 403 "API has not been used…"; with the scope
   not granted, 403 PERMISSION_DENIED; with a bad/expired token, 401.
5. **Firebase features (anonymous Auth, Firestore `/crimsonUsers`, FCM) silently no-op** when
   `google-services.json` is missing: `CrimsonFirebase.appOrNull()` returns null and token
   registration is skipped — by design, no crash.

Error → cause cheat sheet (watch the Storage dialog text or `logcat | grep CrimsonGoogleAuth`):

| Symptom | Meaning | Fix |
|---|---|---|
| Play services status 10 / DEVELOPER_ERROR | No Android OAuth client for package `com.crimsonlibrary.app` + cert SHA-1, wrong project, or missing `google-services.json` (no `default_web_client_id`) | console steps 1–3 |
| Play services status 7 / NETWORK_ERROR | No connectivity — not a config problem | reconnect |
| Play services status 12501 | User actually cancelled (app already distinguishes a lost resolution from a cancel) | retry |
| Books 403 "API key not valid" / Android-key restriction | API key restricted to Android apps but package/SHA-1 not listed (app auto-sends `X-Android-Package`/`X-Android-Cert`, `GoogleBooksClient.androidAttestationHeaders`) | add package+SHA-1 to the key's restriction |
| Books 403 "SERVICE_DISABLED / not been used" | Books API not enabled in the project | enable Google Books API |
| Books 429 | anonymous per-IP quota exhausted | supply `CRIMSON_GOOGLE_BOOKS_API_KEY` at build time (never commit) or retry later |
| Books `recommended` 401/403 | no/expired token, or `auth/books` scope not granted/in consent screen | steps 1–4 |
| Drive 401 | token invalid/expired | re-authorize |
| Drive 403 PERMISSION_DENIED / SERVICE_DISABLED | `drive.file` not granted, or Drive API not enabled | steps 2–4 |
| Drive 404 on a file id | object gone or wrong folder | rediscover |

**New in-app aid (this branch):** the Storage dialog now shows a read-only
"Google Cloud app identity (this install)" block — package name and signing-cert SHA-1 of the
currently installed build (`StorageOverview.kt`, via `discovery.googleBooksAndroidHeaders`) — so
you can read the exact values to register **on the phone** without any keytool command.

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
