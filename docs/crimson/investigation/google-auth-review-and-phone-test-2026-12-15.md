# Google Drive / Google Books review and disposable-account phone test (proposal)

Status: **proposal only**. Nothing is built, installed, signed, deleted, or merged under this
document. No passwords, OAuth tokens, API keys, or key files are requested here or should ever
be placed in this repository, an issue, or chat. Certificate fingerprints are public metadata
and may be recorded. The controlling runbooks stay
`docs/crimson/android-phone-signing-and-migration.md` and `docs/crimson/android-signing.md`.

## 0. The three verdicts are separate

| Verdict | What it proves | What it does **not** prove |
| --- | --- | --- |
| **A. Authorization** | The OAuth client registration matches the installed package + signing certificate; the account granted `drive.file`; the app stores a session token | Nothing about backup content, manifests, or recovery |
| **B. Backup** | The app produced verified snapshots/manifests in Drive (independently verified messages) | Nothing about whether any of it can be restored |
| **C. Restore / recovery** | A separate install can discover and restore the backed-up book, queue, and state | Nothing about the health of the original install's local data |

A successful sign-in alone earns none of B or C. Each verdict is recorded separately below.

## 1. How the app's Google flows actually work (code review)

- **Drive sign-in** (`storage/GoogleDriveAuthorization.kt`, `MainActivity.kt` ~125–175):
  Google Identity `AuthorizationClient.authorize()` with a scoped request for
  `https://www.googleapis.com/auth/drive.file` **only**. There is no client ID in code — Play
  services resolves the OAuth client from the calling package + signing certificate. If a
  resolution is returned, the consent screen runs through an `ActivityResultLauncher`; on
  success the access token is held **in memory for the session only** ("Drive permission granted
  for this session"), and a relaunch re-checks existing access silently. Failure handling
  explicitly refuses to call `RESULT_CANCELED` a user decision: an unregistered OAuth client or
  signing certificate, or a disabled API, surfaces as a connection that "didn't finish", logs
  `CrimsonGoogleAuth`, and `GoogleDriveAuthorization.describe()` reports the Play services status
  code so a configuration error is distinguishable from a genuine dismissal.
- **Google Books** (`discovery/GoogleBooksClient.kt`): two independent paths.
  1. API key `key=` query parameter from `BuildConfig.GOOGLE_BOOKS_API_KEY`
     (`-PcrimsonGoogleBooksApiKey=…` or `CRIMSON_GOOGLE_BOOKS_API_KEY` at build time; never
     stored in Git).
  2. OAuth `https://www.googleapis.com/auth/books` scope, requested only when the user opts into
     personalized recommendations (the **Reading Nook** dialog), sent as `Authorization: Bearer`.
     Without the scope the client fails softly: "Google Books rejected the request; the Books
     OAuth scope is not available to this build."
- **Storage dialog actions** (`StorageOverview.kt`): Authorize/Refresh Google Drive, Back up
  library organization, Back up listening queue, Restore listening queue, Discover cloud
  library, per-book Back up to Drive, and per-book remote restore. Drive REST calls
  (`GoogleDriveV3Gateway.kt`) run off the session token and refuse with "Reconnect Google Drive
  to continue." when it is absent.
- `google-services.json` is optional (the Gradle plugin applies only if the file exists).

## 2. Google configuration needed for the new permanent signing certificate

Anchored to `docs/crimson/android-signing.md`: "Google authorization also binds an Android OAuth
client to the package name and signing-certificate fingerprint… register that certificate for
`com.crimsonlibrary.app` in the applicable Google/Firebase configuration. Never remove the old
client until the old install's migration is complete."

All of this happens in **Crimson's own Google Cloud project** (never Lore's Firebase project).
Console steps, to be done by you (I only read public fingerprint metadata; I never handle
credentials or key material):

1. **Fingerprints**: record the SHA-1 **and** SHA-256 of the permanent certificate from a signed
   APK via `apksigner verify --print-certs` (or `crimson/ci/verify-signed-apk.sh`). Public
   metadata; safe to keep in the runbook.
2. **Credentials → OAuth client (Android)**: for package `com.crimsonlibrary.app`, register the
   new permanent certificate's SHA-1. The app passes no client ID; if this registration is
   missing, authorization fails as a Play services developer error exactly as the code comments
   describe. **Keep the previous certificate's client registered** until the old install's
   migration is complete.
3. **Credentials → API key** (Google Books): if the key is Android-restricted, add the new
   SHA-1 + package to its application restrictions. A side-by-side clone build (different
   package, test certificate) is rejected by such a key — the clone needs its own restricted
   test key, or the Books test runs only on the real package.
4. **APIs & services**: enable **Google Drive API** and **Books API** for the project.
5. **OAuth consent screen**: scopes `drive.file` and `books`. While the app's publishing status
   is **Testing**, add the disposable account as a **test user** — external accounts cannot
   complete consent otherwise, and the "Google hasn't verified this app" screen is expected and
   acceptable for a disposable account. Production verification for `drive.file` (a sensitive
   scope) is a later, separate decision; not needed for this test.

Optional, but it is what makes the zero-risk route below possible: register the **clone**
package (e.g. `com.crimsonlibrary.app.phonetest`) + its test certificate as its own Android
OAuth client, and give it its own Books test key. That registration touches nothing about the
production package.

## 3. The safe phone test (disposable account + test book)

Preconditions (all user actions; no credentials shared with me):

- A **disposable Google account** you create and control, added as a **test user** on the
  consent screen (step 5 above).
- A **test book**: one small synthetic EPUB imported on-device (content is throwaway; use a
  known title/quote so verification is objective).
- Install: the **Phase-1 clone** from the phone-test plan, with its own Google registration
  (section 2, optional step). The real install is untouched. Running any of this on the real
  app instead requires the Phase-2 approval from the phone-test plan first.

**Step A — Authorization (verdict A only)**
1. Open Storage → **Authorize Google Drive** → account picker → choose the disposable account →
   accept the `drive.file` consent (expect the "unverified app" screen).
2. Expect **"Google Drive permission granted"** and "Drive permission granted for this session."
3. Tap **Refresh Google Drive permission** (must succeed), then force-stop and relaunch the
   app: existing access should resolve **without** a new consent screen.
4. Record the exact status text on any failure — the app distinguishes a user decline from a
   configuration error; a developer error (unregistered client/cert, disabled API) is a
   configuration finding, not a user action.

**Step B — Backup (verdict B only; run after A passes)**
1. Test book details → **Back up to Drive** → must end with exactly
   "Verified book and catalogue manifest backed up to Google Drive: _title_. Local original
   retained."
2. **Back up library organization** → "Library organization backed up and independently
   verified in Google Drive."; **Back up listening queue** → "Listening queue backed up to
   Google Drive." Re-run both after any book-level change.
3. **Discover cloud library** → the test book appears with no unexplained ambiguous or rejected
   objects.
4. Secondary check in the Drive app (same account): a `Crimson Library` folder,
   `crimson-library-state.json`, `crimson-listening-queue.json`, and the book/manifest objects.

**Step C — Restore / recovery (verdict C only; the sole recovery evidence)**
1. On a **separate, isolated install** (the clone removed and reinstalled fresh, or an
   emulator) with the same disposable account and its own Google registration.
2. Authorize (verdict A again), **Discover cloud library**, then restore the test book payload
   and **Restore listening queue**.
3. Verify title, content, saved reading position, bookmarks/annotations match the Step B state.
4. Per the runbook: **never** rehearse recovery by deleting local copies on the only current
   install.

**Step D — Google Books / Reading Nook (independent of Drive)**
1. Opt into personalized recommendations in Reading Nook → accept the `books` consent.
2. Expect recommendations to load (proves Books API enabled + OAuth client + scope; with the
   API-key path also configured, search-backed calls work too).
3. Also record the no-key/no-scope behavior: the app must degrade softly, not crash.

**Step E — Teardown: nothing is deleted**
Drive files, the test book, and the account grants all remain in place. Deleting Drive objects,
removing the book from the library, removing the account, or changing consent-screen entries
each requires your **separate** explicit approval.

## 4. What this test does not cover

- The production library's Drive checkpoint (runbook section 1) remains the protection for your
  real data; a disposable-account test does not substitute for it.
- CI exercises none of these Google services — its 13/13 green state says nothing about
  authorization, backup, or restore. The unexplained CI failures remain documented in
  `docs/crimson/investigation/pr20-followup-2026-12-14.md` and none involves Google services.
- OAuth scope verification for production users, Play App Signing implications
  (`android-signing.md` §"Existing debug installs, Google OAuth, and Google Play"), and API-key
  hardening are later decisions.
