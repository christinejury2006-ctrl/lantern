# Reading Nook: "authorization was cancelled" and "some searches failed" — investigation

Date: 2026-12-11. Scope: `discovery/` and the authorization callbacks in `MainActivity`.

## Symptom A — "Google Books authorization was cancelled."

### Where the text comes from

`MainActivity` registers a `StartIntentSenderForResult` launcher for the Books scope. Its
callback had exactly two branches:

```kotlin
if (result.resultCode == Activity.RESULT_OK && result.data != null) { …grant… }
else { booksStatus = "Google Books authorization was cancelled." }
```

Every non-`RESULT_OK` outcome, and every `RESULT_OK` without an intent, was reported as a user
cancellation. That is the bug in the message, and it is not evidence that the user tapped Back.

### What actually returns `RESULT_CANCELED` here

`GoogleDriveAuthorization.booksRequest()` asks Play services' Identity `AuthorizationClient` for
`https://www.googleapis.com/auth/books`. Play services returns a resolution `PendingIntent` that
must be launched by the activity. The result is `RESULT_CANCELED` in all of these cases, not only
a deliberate dismissal:

1. **OAuth client / signing certificate mismatch.** The Android OAuth client must be registered
   for package `com.crimsonlibrary.app` *and* for the certificate that signed the installed APK.
   A rebuilt or differently-signed APK produces `DEVELOPER_ERROR` (status 10) and the consent
   activity finishes without a result. This app is under active signing-key work, which makes
   this the most likely external cause.
2. **Books API or scope not configured** on the OAuth consent screen / Google Cloud project, or
   the consent screen itself in "testing" without this account as a test user. The consent
   activity then errors and returns `RESULT_CANCELED`.
3. **Lost resolution.** If the activity is recreated (rotation, dark-mode switch, process death
   while the consent UI is on top), the pending result is not delivered and the registry replays
   `RESULT_CANCELED` to the new launcher registration.
4. **No usable Google account** on the device, Play services out of date, or the account picker
   closed by the system.
5. A genuine user dismissal — which is only *one* of the five.

The status also lived in `remember`, not `rememberSaveable`, so a rotation mid-flow reset it and
made the flow harder to understand.

### Fixes in this change

- `GoogleDriveAuthorization.describe(error)` turns an `ApiException` into
  `Google Play services status <code> (<message>)`. The message is shown in the dialog and logged
  with `adb logcat -s CrimsonGoogleAuth`.
- On any non-OK result the app now **re-checks the grant** instead of accusing the user: it calls
  `authorize()` again and, if the scope is already granted, Play services returns a token without
  a prompt and the connection succeeds. If a resolution is still required, the status reads
  *"Google Books connection didn't finish. Google returned no authorization; this is not the same
  as declining. Tap Connect Google Books to try again."*
- `booksStatus` / `driveStatus` are `rememberSaveable`, and the `AuthorizationClient` is created
  at click time rather than remembered from a possibly-recreated activity.
- The `RESULT_OK` + null-data case is reported as "returned no authorization data", never as a
  cancellation.

### To confirm the external cause on the phone (not done here)

1. `adb logcat -c && adb logcat -s CrimsonGoogleAuth` and tap **Connect Google Books**.
2. Read the logged `resultCode` / `data` and any status code:
   - `10` / `DEVELOPER_ERROR` → the OAuth Android client does not match
     `com.crimsonlibrary.app` + the signing certificate SHA-1 of the installed APK.
   - `12500` / `SIGN_IN_REQUIRED`-family or "12501" → no eligible Google account.
   - `RESULT_CANCELED` with no status and an immediate return → consent screen rejected the
     request (Books API/scope not enabled).
3. Compare the APK signer with the registered certificate:
   `apksigner verify --print-certs <apk>` and the SHA-1 in Google Cloud console → APIs & Services →
   Credentials → Android OAuth client → *Google Books API* consent screen scopes.

The app ID is unchanged, so fixing the registration does not require reinstalling or losing data.

## Symptom B — "Some Google Books searches failed. Showing available discoveries; retry…"

### Where the text comes from

`searchQueryWavesDetailed` sets `complete = false` if *any* query in the page fails, and the
dialog printed the same generic sentence regardless of the cause. A single transient failure
therefore looked like a broken feature.

### Why queries fail

The client sends public volume searches with **no API key**, three concurrent queries per wave,
280 ms apart, and `loadRecommendationPages` can run six pages per refresh (up to 24 requests).
With the three selected genres (Fantasy, Romance, Romantasy) that is four query recipes per page:
`subject:Fantasy`, `subject:Romance`, `romantasy`, `subject:Fantasy subject:Romance`.

Anonymous Google Books traffic is quota'd **per client IP**. On a mobile network (shared carrier
NAT address) a burst of 3 concurrent requests every ~300 ms is very likely to hit HTTP 429 or a
transient 5xx. The client had:

- no API key (so the quota is not attributed to Crimson's project),
- no retry or backoff,
- no distinction between 429 / 5xx / 403 / offline,
- and it discarded the response body that names the cause.

So the banner was reporting rate limiting or a transient server error as "searches failed".

### Fixes in this change

- Optional project key: `-PcrimsonGoogleBooksApiKey=…` or `CRIMSON_GOOGLE_BOOKS_API_KEY` becomes
  `BuildConfig.GOOGLE_BOOKS_API_KEY` and is appended as `&key=…`. It is never committed, and an
  empty key keeps anonymous requests working.
- Two queries per wave, 350 ms apart.
- Retry (up to three attempts) for 429/5xx and I/O failures, with exponential backoff and
  `Retry-After` honoured (capped at 3 s).
- Failures now carry the HTTP status and the start of Google's error body, exposed as a short
  user-facing note:
  - 429 → "Google Books is rate-limiting searches right now."
  - 5xx → "Google Books returned a temporary server error."
  - 401/403 → "Google Books rejected the request; the Books OAuth scope is not available to this
    build."
  - otherwise → "A Google Books search could not be completed."
- `RecommendationPageLoader` carries the first note, and Reading Nook shows it followed by
  *"Showing the discoveries that loaded; retry to fetch the rest."* instead of a generic failure.

### Unit coverage added

`GoogleBooksClientTest` now asserts that a 429 is described as rate limiting (not a cancellation),
that a 403 points at OAuth/API configuration, that 5xx is described as temporary, and that the
optional key is appended without changing anonymous URLs.

## Honest limits of this investigation

- No live Google Books or consent-screen traffic was possible from this sandbox: the app's network
  path, the account, and the Google Cloud project are not reachable here. The fixes are
  defensive and diagnosable, not proof that the account-level cause is resolved.
- The PR includes emulator instrumentation only; it does not sign in to Google.
- If the 429s persist after adding a key, the remaining cause is the account/project quota, which
  must be checked in the Google Cloud console.
