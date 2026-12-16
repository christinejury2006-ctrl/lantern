# Reading Nook: "authorization was cancelled" and "some searches failed" — investigation

Date: 2026-12-11. Scope: `discovery/` and the authorization callbacks in `MainActivity`.

> **Current status:** This document preserves an earlier diagnosis, not a confirmed root cause.
> Its original shared-IP/burst explanation for HTTP 429 was a hypothesis; no phone response,
> Google error reason, project usage data, or signed-release request was captured. The client and
> retry behavior described below have since changed. A Books API key is optional for building and
> signing, and adding one is not a guaranteed rate-limit fix. See the current Books client and
> `docs/crimson/google-cloud-requirements-2026-12-15.md` for the request-path details and live-test
> limits.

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

At the time of the original investigation, the public volume search sent no API key and the
client issued concurrent genre queries. The code was described as running up to 24 requests per
refresh. That request pattern was subsequently changed, so it is not a description of the current
client.

The original report attributed intermittent HTTP 429s to anonymous requests sharing a client-IP
quota and a burst of concurrent requests. **That was an unverified hypothesis, not an observed
Google diagnosis.** No live response reason, signed-app request, or Google Cloud quota/usage record
was captured. A 429 alone cannot establish whether the limiting dimension was request rate,
project quota, a key restriction, or another service-side condition. The earlier report also
incorrectly implied that adding a key would leave the project quota as the remaining explanation;
that conclusion was not supported by evidence.

The historical client had no bounded retry/backoff or useful error classification and discarded
the response detail, so a partial search failure was shown generically.

### Current behavior in code (supersedes the historical rollout notes)

- The optional project key can be supplied with `-PcrimsonGoogleBooksApiKey=…` or
  `CRIMSON_GOOGLE_BOOKS_API_KEY`; it is compiled into `BuildConfig.GOOGLE_BOOKS_API_KEY` and
  never committed. It defaults to empty and is **not required to build or sign a release**;
  permanent release signing is checked separately. A key changes request attribution but does
  not guarantee relief from quotas, restrictions, or rate limits.
- Search queries are sent serially with 750 ms spacing. If a query returns an HTTP 4xx, the
  remaining queries in that wave stop, while successful results already collected are retained.
- Network and 5xx failures use the bounded retry budget (three attempts by default), with
  backoff and bounded `Retry-After` handling. A 429 is retried at most once and only when Google
  supplies an explicit short `Retry-After`; otherwise the client surfaces the failure instead
  of retrying against a rate-limited service.
- Errors expose the HTTP status and Google's stable reason code when present; raw response text
  and API-key values are not retained in the error message. The shelf can keep partial results
  and show an actionable failure note.

### Regression coverage

Client tests cover anonymous and keyed URL construction, Android key-restriction headers,
OAuth-versus-public-search separation, quota reason handling, bounded retry behavior, and
ensuring diagnostics do not echo key values or raw server response text. These are deterministic
unit tests; they do not call Google's live service.

## Honest limits of this investigation

- No live Google Books or consent-screen traffic was captured: the actual signed-app request,
  account, and Google Cloud project are not verified here. The original shared-IP explanation
  remains a hypothesis, not a confirmed root cause.
- CI emulator instrumentation does not sign in to Google or verify real Books search,
  recommendations, or rate-limit behavior.
- If a live 429 occurs, use its non-secret status/reason/`Retry-After` and the corresponding
  Google Cloud usage/quota and key-restriction details to diagnose it. Do not infer that a
  missing key caused it or that a new key will fix it.
