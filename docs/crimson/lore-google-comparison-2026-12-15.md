# Lore snapshot review vs Crimson Google integration — 2026-12-15

Scope: the preserved Lore snapshot was reviewed **read-only** from `arena/6506ffb7-lantern` at
commit `2f673189b731627624c4ea69ac70bf96c7c0a7da` (extracted to a temp dir; the branch itself was
not modified). No Lore credential, `google-services.json` value, key, token or package name was
copied into Crimson, Git, logs or chat; only field *names* and behaviour are described here.

## What Lore's working implementation does (snapshot)

- `app/src/main/java/com/lantern/library/data/GoogleBooks.kt` — OkHttp client for
  `GET books/v1/volumes` with `q`, `orderBy`, `maxResults`, `startIndex`, `printType=books` and a
  project `key` from `BuildConfig.GOOGLE_BOOKS_API_KEY` (env/Gradle property, never committed);
  3 retries with quadratic backoff on 429/5xx/-1; parses volume id, volumeInfo, imageLinks,
  industryIdentifiers (ISBN-13 preferred), saleInfo/accessInfo links, ratings.
- `Recommendations.kt` — Reading Nook pipeline: 24 h file cache (`recommendations.json`), interest
  phrases from genre labels, taste profile built from the user's library and want-to-read list,
  query waves, lane-based ranking (relevance/popularity/recency/discovery buckets), author
  diversity cap, avoid-list of recently shown ids, work-identity dedup (ISBN or normalized
  title/author), exclusion of anything already in the library.
- `GoogleAuth.kt` — `GoogleSignIn` + `requestIdToken(FIREBASE_WEB_CLIENT_ID)` (read from
  `google-services.json` via the plugin/BuildConfig) with scope `drive.appdata`; tokens minted
  per-scope with `GoogleAuthUtil.getToken`; reports the app's own SHA-1 signing fingerprint and
  status codes (e.g. error 10 / DEVELOPER_ERROR) so a missing OAuth client registration is
  diagnosable from the app.
- `DriveLibrary.kt` — Drive v3 against the hidden `appDataFolder` (`spaces=appDataFolder`,
  requires `https://www.googleapis.com/auth/drive.appdata`): `multipart/related` uploads
  (`uploadType=multipart`) and `uploadType=media` replaces, `appProperties` (`loreId`,
  `loreCoverId`) as the stable per-app identity, resumable-style retry with a swappable
  `Transport` for JVM tests, per-transfer abort, SHA/MD5 verification after upload and download.
- `app/google-services.json` (Lore's, package `com.lantern.library`) — shape: `project_info`,
  one `client` entry with `mobilesdk_app_id`, `android_client_info.package_name`, an
  `oauth_client` list (type 1 = Android client bound to package + `certificate_hash`; the type 3
  web client used for sign-in lives under `services.appinvite_service`), `api_key[].current_key`,
  and `configuration_version`. **Values not reproduced here.**

## How Crimson's implementation compares

| Concern | Lore (snapshot) | Crimson (current branch) | Decision |
|---|---|---|---|
| Books HTTP client | OkHttp 4 | `HttpURLConnection` in `discovery/GoogleBooksClient.kt` | Keep Crimson's; it needs no new dependency and sends serial query waves with bounded retries, stable quota-reason diagnostics and `Retry-After` handling, interleaving, and the `volumes/recommended` + `recommended/rate` endpoints with locale `en_NG`. A 429 is only retried once when Google supplies a short explicit wait. |
| API key | `BuildConfig.GOOGLE_BOOKS_API_KEY` | `-PcrimsonGoogleBooksApiKey` / `CRIMSON_GOOGLE_BOOKS_API_KEY` → `BuildConfig.GOOGLE_BOOKS_API_KEY`; never committed | Same pattern, Crimson-named property. Additionally Crimson sends `X-Android-Package`/`X-Android-Cert` (`googleBooksAndroidHeaders`) so an **Android-restricted** key works with a plain-HTTP client — Lore's client did not need this because the key was not Android-restricted. |
| Ranking engine | `Recommendations.kt` lanes/profile | `discovery/RecommendationEngine.kt` — documented as adapted from Lore (core/popular/recent/discovery lanes, author cap, avoid-list, work dedup) | Reused/adapted already; the new home shelf calls the same engine. |
| Personalized feed | not present in snapshot (public search only) | `volumes/recommended` behind an explicit, optional Books-scope authorization; `HAVE_IT`/`NOT_INTERESTED` feedback via `rateRecommendation`; session-only token | Keep Crimson's stricter model: no Drive auth needed to browse; feedback best-effort; decisions persisted in Room `recommendation_decisions`. |
| Sign-in API | `GoogleSignIn` + `GoogleAuthUtil.getToken`, web client id from `google-services.json` | `Identity.getAuthorizationClient` (`AuthorizationClient`) in `storage/GoogleDriveAuthorization.kt`, scopes requested on demand | Keep Crimson's Identity API (fewer moving parts, no web client id needed in code). Consequence: the **Android OAuth client** for package `com.crimsonlibrary.app` + the app's signing-cert SHA-1 must exist in the Cloud/Firebase console — same requirement Lore met via Firebase's auto-created client. Status codes are surfaced via `describe(error)` (DEVELOPER_ERROR = unregistered client/cert). |
| Drive scope/folder | `drive.appdata` + hidden `appDataFolder` | `drive.file` + an explicit app folder, Drive v3, resumable chunked upload, `objectKey`/`appProperties`-style identity, SHA-256 verify after upload/download (`storage/GoogleDriveV3Gateway.kt`, `GoogleDriveStorageProvider.kt`) | Keep Crimson's: `drive.file` only touches files this app created, which matches Crimson's consent text; `appDataFolder` would need `drive.appdata`. Both require the Drive API enabled and an authorized account. |
| Firebase config | committed `app/google-services.json` for `com.lantern.library` | **not committed** (`**/google-services.json` gitignored); plugin applied only if `crimson/app/google-services.json` exists; Firebase calls degrade to no-ops (`CrimsonFirebase.appOrNull`) | Keep: Crimson gets its own per-app `google-services.json` after the `com.crimsonlibrary.app` registration exists; Lore's file is never copied. |
| App identity / data | `com.lantern.library`, own DB/paths | `com.crimsonlibrary.app`, Room `crimson-library.db`, `filesDir/originals`, Firestore `/crimsonUsers/{uid}` | Unchanged; the new check script asserts no `com.lantern.library` reference remains in Crimson sources. |

## Reuse/adaptation outcome

Crimson already reuses Lore's *approaches* (query recipes and genre vocabulary in `GenreCatalog`,
the lane ranking engine, wave fetching, cache-first offline behaviour, work-identity exclusion,
verified Drive transfers, status-code diagnostics) with Crimson's own IDs, scopes, storage layout
and configuration. The new home `RecommendationShelf` plugs into that same pipeline. Nothing from
Lore's config files or credentials was copied; the snapshot branch was only read.
