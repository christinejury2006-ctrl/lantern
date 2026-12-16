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

A successful sign-in alone earns none of B or C.

## 1. Configuration reality check — verified in repository vs unverified

**Verified in this repository (code, build files, workflows):**

- Drive sign-in (`storage/GoogleDriveAuthorization.kt`, `MainActivity.kt` ~125–175) uses Google
  Identity `AuthorizationClient.authorize()` with the `drive.file` scope **only**. No OAuth
  client ID appears anywhere in code or resources; Play services resolves the client from the
  package name + signing certificate. The token is held in memory for the session; a relaunch
  silently re-checks existing access. Failure handling reports the Play services status code
  and explicitly never reports an unregistered client/certificate or disabled API as a user
  cancellation.
- Google Books (`discovery/GoogleBooksClient.kt`) has **three distinct things** (see section 2).
- The Books API key is a build-time value only: `-PcrimsonGoogleBooksApiKey=…` or
  `CRIMSON_GOOGLE_BOOKS_API_KEY` → `BuildConfig.GOOGLE_BOOKS_API_KEY`. No workflow in
  `.github/workflows/` passes it — CI builds carry an empty Books key.
- `google-services.json` is not in the repository (correctly). CI decodes it from the
  `CRIMSON_GOOGLE_SERVICES_JSON_BASE64` secret **if that secret is set** and tolerates its
  absence; the Gradle plugin applies only when the file exists.

**NOT verified from this environment — every Google Cloud console and secret claim below is a
requirement to confirm, not a confirmed fact:**

- Whether the `CRIMSON_GOOGLE_SERVICES_JSON_BASE64` secret exists, or which Google Cloud
  project/Firebase app it points to (listing repository secrets returns 403 to this token — a
  permission boundary, not an authentication failure).
- Whether an Android OAuth client is registered for `com.crimsonlibrary.app`, with which
  certificate fingerprints; whether Drive API / Books API are enabled; the consent screen's
  scopes, publishing status, and test-user list; whether the Books API key exists and how it is
  restricted.

## 2. Google Books: authorization ≠ public search ≠ recommendations

| Path | Endpoint(s) | Needs OAuth `books` scope? | Needs API key? |
| --- | --- | --- | --- |
| Public volume search/discovery | `books/v1/volumes` | **No** — this is not authorization | Optional in the client/build; absent a key, the request is anonymous. A key changes quota attribution, but its effect depends on project quota and key restrictions and is not guaranteed. |
| Personalized recommendations (Reading Nook opt-in) | `books/v1/volumes/recommended` | **Yes** (sent as `Authorization: Bearer`) | No (key may be appended but does not grant this) |
| Recommendation ratings | `books/v1/volumes/recommended/rate` | **Yes** | No |

The API key is **not** an authorization and proves nothing about the `books` scope; the `books`
scope is needed **only** for personalized recommendations and ratings. Public search working
(or failing) says nothing about that OAuth scope. No Books key is needed to build or sign this
release: Gradle defaults it to empty, while release signing is gated separately on the configured
permanent signing key. Without a Books key, public search is sent anonymously; success and quota
behavior still require a live test. A key may help attribute traffic to a project, but a new key
is not a guaranteed fix for rate limiting.

## 3. Google configuration the permanent certificate requires (to confirm, not confirmed)

In **Crimson's own** Google Cloud project (never Lore's Firebase project). Console actions are
yours; I only read public fingerprint metadata:

1. **Fingerprints**: record the permanent certificate's SHA-1 and SHA-256 from a signed APK via
   `apksigner verify --print-certs` (or `crimson/ci/verify-signed-apk.sh`).
2. **OAuth client (Android)** for `com.crimsonlibrary.app` with the permanent certificate's
   SHA-1 — the thing Drive sign-in binds to. Per `docs/crimson/android-signing.md`: keep the
   previous certificate's client registered until the old install's migration is complete.
3. **Books API key**: restrictions are not satisfied by the key alone. A key restricted to
   Android apps requires every request to carry `X-Android-Package` and `X-Android-Cert`
   headers; Google's client libraries add them automatically, but this app's hand-rolled
   `HttpURLConnection` client did not — a correctly restricted key would have been refused no
   matter the console state. The client now sends both headers (computed from the live signing
   certificate; see the follow-up report). Restriction headers are self-asserted: they are
   deterrence, not cryptographic proof, and the permanent SHA-1 + package must still be among
   the key's registered restrictions (a restricted key rejects any other package/certificate —
   including a clone).
4. **APIs & services**: Google Drive API and Books API enabled for the project.
5. **Consent screen**: `drive.file` and `books` scopes; while publishing status is *Testing*,
   the disposable account must be a listed **test user**; the "unverified app" screen is
   expected and acceptable for a test account. Production verification (`drive.file` is a
   sensitive scope) is a later decision.
6. **Clone registration (for the clone route)**: a separate Android OAuth client for the clone
   package + test-certificate SHA-1, and a Books key that accepts it (or accept that Books is
   untestable in the clone). This registration exists **because** the clone is a different
   package-and-certificate pair; it does not make the clone isolated from shared services —
   see section 4.

## 4. Clone route: what is isolated, what is shared (no "zero-risk" claim)

- **Isolated**: app-private data between the two packages. The clone cannot touch the real
  app's Room database, files, or preferences; removing the clone deletes only its own sandbox.
- **Shared — the residual exposure that keeps this from being zero-risk**:
  - The **device Google account picker** (Play services) shows all signed-in accounts. Choosing
    the real account by mistake is the primary hazard.
  - The **same Google Cloud project**: `drive.file` visibility covers objects created through
    the project's clients. A clone signed in to the **real** account can see or act on
    project-created backup objects (the production `Crimson Library` folder) — including
    destructive actions from its own UI.
  - Device-level surfaces: notifications, clipboard, network conditions, shared storage.
- **Mitigations (deliberate safeguards, not automatic isolation)**: the disposable account for
  every Google step; the test book as the only content; the no-deletion rule; and the test-user
  listing on the consent screen. If the account picker offers the real account, stop and
  re-select — do not proceed on the assumption that the clone "can't reach" shared services.

## 5. The safe phone test (disposable account + test book)

Preconditions (all user actions; no credentials shared with me):

- A **disposable Google account** you create and control, added as a **test user** on the
  consent screen (section 3, step 5).
- A **test book**: one small synthetic EPUB imported on-device (throwaway content; a known
  title/quote makes verification objective).
- Install: the **Phase-1 clone** (phone-test plan, approval gate 1) with its own Google
  registration — or the real app only under the phone-test plan's gates 2 and 3. The
  disposable-account rules apply in **both** cases; they are what makes the exercise acceptably
  safe, not the clone by itself.

**Step A — Authorization (verdict A only)**
1. Storage → **Authorize Google Drive** → account picker → select the **disposable** account
   (verify the address before accepting) → accept the `drive.file` consent (the "unverified
   app" screen is expected).
2. Expect **"Google Drive permission granted"** and "Drive permission granted for this session."
3. Tap **Refresh Google Drive permission**, then force-stop and relaunch: existing access should
   resolve without a new consent screen.
4. Record exact status text on any failure — the app distinguishes a decline from a
   configuration error (developer error = unregistered client/certificate or disabled API).

**Step B — Backup (verdict B only; run after A passes)**
1. Test book details → **Back up to Drive** → must end with exactly "Verified book and
   catalogue manifest backed up to Google Drive: _title_. Local original retained."
2. **Back up library organization** → "Library organization backed up and independently
   verified in Google Drive."; **Back up listening queue** → "Listening queue backed up to
   Google Drive."
3. **Discover cloud library** → the test book appears, no unexplained ambiguous/rejected
   objects.
4. Secondary check in the Drive app on the **same disposable** account: `Crimson Library`
   folder, `crimson-library-state.json`, `crimson-listening-queue.json`, book/manifest objects.

**Step C — Restore / recovery (verdict C only; the sole recovery evidence)**
1. A **separate, isolated install** (clone reinstalled fresh, or an emulator) with the same
   disposable account and its own registration.
2. Authorize (verdict A again), **Discover cloud library**, restore the test book payload and
   **Restore listening queue**.
3. Verify title, content, saved position, bookmarks/annotations match the Step B state.
4. Never rehearse recovery by deleting local copies on the only current install (runbook rule).

**Step D — Google Books (each path checked separately)**
1. Public search (no OAuth): verify volume search works — proves only the `volumes` path (and,
   if a key is present at build time, the key's project/restriction state).
2. Reading Nook opt-in → `books` consent → recommendations load — proves the `books` OAuth
   path (OAuth client + scope + Books API). Ratings send as Bearer on the same scope.
3. Record the soft-degradation behaviors (no scope, no key) — the app must degrade, not crash.

**Step E — Teardown: nothing is deleted**
Drive files, the test book, and the account grants all remain in place. Deleting Drive objects,
removing the book, removing the account, or changing consent-screen entries each requires your
**separate** explicit approval.

## 6. What is verified vs what still needs a real-account test

| Claim | Status |
| --- | --- |
| Code paths, scopes requested, error taxonomy, session-only token | **Verified** (repository) |
| Books split: public search vs `books`-scope recommendations/ratings | **Verified** (repository, endpoint mapping) |
| CI exercises no live Google services; its green state proves none of A/B/C | **Verified** (workflows) |
| Google Cloud registration for the permanent certificate (OAuth client, key restrictions, APIs, consent screen) | **Unverified** — console inspection required |
| `CRIMSON_GOOGLE_SERVICES_JSON_BASE64` secret presence/project binding | **Unverified** (403 on secret listing) |
| Verdict A (sign-in), B (backup), C (restore) | **Unverified** — need the real-account phone test (section 5) |
| Books key present and valid at release build time | **Unverified** — build-time property, supplied locally |
| API-key restriction compatibility of the client (attestation headers sent) | **Verified** (code + unit tests); server-side acceptance needs a live call |

The production library's Drive checkpoint (runbook section 1) remains the protection for real
data; this disposable-account test does not substitute for it. The unexplained CI failures
remain documented in `docs/crimson/investigation/pr20-followup-2026-12-14.md`; none involves
Google services. Approval gates for clone testing, any replacement build, installation, and
merges are separate and all currently withheld (phone-test plan, section 4).
