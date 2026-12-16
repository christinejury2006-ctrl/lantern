# Google Books & Drive connection failure audit — 2026-12-15

**Scope:** repository/code audit only. No Google Cloud console, account, API response, phone, or live
Drive/Books call was available in this review. I cannot identify the exact cause of the reported
connection failures or claim either service works until the phone test below succeeds. No password,
OAuth token, API key, private key, keystore, or `google-services.json` contents are needed here or
should be pasted into chat.

## What the repository proves

### Project and app identity

- The root `.firebaserc` defaults Firebase CLI to **`lore-digital-library`** and
  `docs/crimson/firebase-setup.md` documents a separate Crimson app registration there. However,
  `docs/crimson/investigation/google-auth-review-and-phone-test-2026-12-15.md` says to use a
  Crimson-owned project, not Lore's Firebase project. Those instructions conflict. The actual
  approved Google Cloud project is therefore **unverified**; `.firebaserc` is only a Firebase CLI
  target and does not prove which project owns the OAuth client, APIs, Books key, or CI secret.
  Resolve the project choice before changing any console settings; do not copy or alter Lore's
  credentials.
- Crimson's immutable installed package is **`com.crimsonlibrary.app`** (`crimson/app/build.gradle.kts`).
  The Storage dialog now shows this build's package and signing-certificate SHA-1 under
  **“Google Cloud app identity (this install)”**. It is computed from the installed APK; the
  keystore is not read or exposed.
- The checkout has no `crimson/app/google-services.json` (and that filename is gitignored). The
  Gradle plugin is applied only when the file exists. CI can optionally materialize a file from
  `CRIMSON_GOOGLE_SERVICES_JSON_BASE64`; whether that secret is set or what project it references
  was **not** verified here.
- Important distinction: the app's Google Identity authorization code does **not** read
  `default_web_client_id` or `google-services.json`. The absent file disables Firebase wiring in a
  build without it; by itself it does **not** prove Drive or Google Books OAuth is broken. Do not
  copy Lore's app-specific JSON or credentials into Crimson. If Firebase is configured, use a
  distinct `com.crimsonlibrary.app` registration and its own JSON. Do not deploy the combined
  Firestore rules without first comparing the live rules; deployment replaces the ruleset.

### Google Drive

- `storage/GoogleDriveAuthorization.kt` calls Google Play services Identity's
  `AuthorizationClient.authorize()` and requests **`https://www.googleapis.com/auth/drive.file`**.
  The app does not hard-code an OAuth client ID. The Android app registration in the intended
  Cloud project must match package **`com.crimsonlibrary.app`** and the SHA-1 of the certificate
  signing the installed APK. A debug-signed APK and a permanently signed APK can have different
  SHA-1 values.
- The Drive gateway calls Drive API v3 (`drive/v3` and resumable `upload/drive/v3`) with a Bearer
  token; it does not use the Books API key. The OAuth flow stores its access token in activity
  state, not as a durable credential.
- Code maps HTTP 401 to reauthorization and HTTP 403 to a generic “denied access or insufficient
  quota” message. It does not currently surface Google's specific 403 `reason`, so the app's
  message alone cannot distinguish a disabled API from a scope, account, or quota problem.

### Google Books

- Public volume search (`books/v1/volumes`) is coded as an **unauthenticated** request. It can
  append an optional API key; it does not use Drive authorization. The local build key defaults to
  empty and is supplied only through `-PcrimsonGoogleBooksApiKey=…` or
  `CRIMSON_GOOGLE_BOOKS_API_KEY`. The CI workflow does not pass that key. This describes the
  request path, **not** a successful live search; an empty key may encounter quota or API
  configuration errors.
- Personalized recommendations and ratings use a Bearer token for
  **`https://www.googleapis.com/auth/books`**. The recommendation request uses locale `en_NG`.
  This is a separate authorization path from public search.
- The client sends `X-Android-Package` and `X-Android-Cert` on Books requests, deriving the
  package and signing SHA-1 from the installed app. This supports an Android-restricted Books
  key; it does not authenticate the user or repair an OAuth registration.
- Network/5xx failures use the bounded retry budget. HTTP 429 is retried at most once, and only
  when Google supplies a short explicit `Retry-After`; otherwise the client stops the remaining
  query wave and surfaces the failure. It parses Google's stable reason code and bounded
  `Retry-After` without retaining raw response bodies or API-key values. A 429 or quota-related
  403 identifies a rate/quota condition, not proof that a missing key caused it. Live project
  quota and key restrictions remain unverified.

### Firebase is a separate path

Without an app-specific `google-services.json`, Firebase Auth/Firestore/FCM initialization is
skipped in that build, by design. That affects anonymous Firebase Auth, Firestore-backed Crimson
metadata, and FCM registration—not the Identity-based Drive authorization or public Books search.
The optional file is therefore not a general-purpose fix for Google connection errors.

## What remains unverified

The repository cannot show whether the installed phone reports a Play services status code, what
HTTP status/body Google returned, whether the Android OAuth client exists for the phone's exact
package/signature, which Cloud project the current client belongs to, whether Drive/Books APIs are
enabled, whether the consent screen/test-user list is right, or whether a Books API key is valid
and restricted correctly. CI green checks are emulator/code tests, not live Google account tests.

**Current verdict:** exact root cause **unknown** pending the phone's non-secret status text and
Cloud-console inspection. If Drive authorization reports status 10 / `DEVELOPER_ERROR`, first
check the Android OAuth client against the package and SHA-1 shown in Storage. Do not infer that
missing `google-services.json` caused it. If authorization succeeds but a Drive request fails,
check the Drive API, granted scope, selected account and quota. For Books, distinguish public
search from the OAuth-only personalized feed before changing credentials.

## Phone-only Google Cloud checks

Use the Firebase/Google Cloud console in the phone browser. These are checks and optional
configuration steps; they do not require sharing secrets. First resolve the conflicting project
instructions noted above. Select the project explicitly approved for Crimson; do not assume the
`.firebaserc` default is correct and do not copy or modify Lore's credentials. If the chosen
project is shared, add/verify a **separate Crimson app/client** and leave Lore's Android app,
credentials, data, and deployed rules untouched.

1. **Read the installed identity.** In Crimson open **Storage → Google Cloud app identity (this
   install)**. Note `com.crimsonlibrary.app` and the displayed signing-cert SHA-1. These are
   registration values, not passwords or tokens. Use the SHA-1 from the build currently installed.
2. **Check the project and Android app.** In the phone browser open Firebase Console and select
   only the intended project. Under **Project settings → Your apps**, check for an Android app
   with package `com.crimsonlibrary.app`. If adding it, register a new Crimson app entry; do not
   edit or replace Lore's app entry. Add the SHA-1 shown on the phone (and SHA-256 if Firebase
   asks for it). A Firebase JSON download is not required just to authorize Drive or Books.
3. **Check the OAuth client.** In Google Cloud Console → **APIs & Services → Credentials**, verify
   an **Android OAuth client** for package `com.crimsonlibrary.app` and that same SHA-1. Firebase
   may create it after adding the fingerprint; otherwise create a separate Android client. Do not
   remove or overwrite another app's client.
4. **Check APIs.** In **APIs & Services → Enabled APIs & services**, verify **Google Drive API**
   and **Google Books API** are enabled in the project that owns the OAuth client. Enable only a
   missing API after confirming this is the intended project.
5. **Check OAuth consent.** On the OAuth consent screen, confirm the app's audience/status and that
   the account used on the phone is a test user if the app is in Testing. The requested scopes are
   `drive.file` for Drive and `books` only for personalized Books recommendations/ratings. Do not
   add unrelated scopes.
6. **Test on the phone, without changing library data.** In Storage tap **Authorize Google Drive**
   and record the displayed result/status code. For Books, test ordinary search separately from
   **Connect Google Books** / personalized recommendations. A successful sign-in alone does not
   prove Drive backup/restore works. Do not upload, delete, or restore real library files as a
   diagnostic; any write/read round trip should use a disposable account and synthetic test book.
7. **Only if Books reports a key/quota problem:** an optional Books API key can be restricted to
   **Google Books API** and Android app `com.crimsonlibrary.app` + the on-phone SHA-1. The app
   already sends the required package/certificate headers. Creating the key in the phone console
   will not change an already-installed APK: a later build must receive it through the build-time
   property/environment. Do not create or share a key just to test OAuth; never commit it or paste
   it in chat.
8. **Firebase-only setup (optional, not a Drive/Books fix):** if FCM/Firestore is also needed,
   verify Anonymous Auth/FCM and the app-specific Crimson Firebase registration. Its own
   `google-services.json` must be installed into a trusted build environment and the app rebuilt;
   that cannot be activated by changing Cloud Console alone. Never copy Lore's JSON or deploy
   Firestore rules without a live-rules comparison.

If reporting back, the safe useful detail is the screen's **status code and non-secret error
text** (for example, `status 10` or `HTTP 403`). Do not send an email address, access token, API
key, password, private key, keystore, or JSON file contents.

## Error-to-check map (conditional, not a claim about the current phone)

| Observed result | What code tells us | First check |
| --- | --- | --- |
| Play services status 10 / `DEVELOPER_ERROR` during authorization | OAuth/configuration failure; code reports the status but cannot name the Cloud-side mismatch | Android OAuth client project, `com.crimsonlibrary.app`, and the installed SHA-1 |
| Play services status 7 / `NETWORK_ERROR` | Network failure | Phone connectivity; do not change OAuth config first |
| Play services status 12501 | Authorization flow was cancelled | Retry only if the user intended to continue |
| Drive HTTP 401 | Token expired/invalid | Re-authorize the same account |
| Drive HTTP 403 | Gateway message is generic; can be API disabled, scope/account denial, or quota | Drive API enabled, `drive.file` consent, account/project/quota |
| Drive HTTP 404 | Requested Drive object not found | Confirm the selected object still exists; do not delete/recreate library data as a test |
| Books public-search HTTP 401/403 | Not a Drive OAuth failure; 403 may reflect API/key configuration, and body may name the server reason | Books API enabled; if a key is present, its API/app restrictions |
| Books personalized HTTP 401/403 | OAuth token/scope/configuration failure is possible | Re-authorize Books and verify the `books` scope/client/consent screen |
| Books HTTP 429 after retries | Rate limited | Check the returned response and usage/quota; only then consider an optional restricted Books key |
| Firebase features absent in a build without JSON | Firebase initialization is skipped | Separate Crimson Firebase registration/configuration; this does not diagnose Drive or Books |

## Test status

- Source tests cover request construction, scopes, Android package/certificate headers, and error
  mapping; they do not call Google's live services.
- No phone authorization, live Books query, Drive discovery/upload/download, Firebase token
  registration, or FCM delivery was run here. None is claimed to work until tested on a phone with
  the intended project/account.
