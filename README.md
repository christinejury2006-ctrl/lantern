# Crimson

Crimson is the Android personal-library app maintained on `main`. Its independent Android application ID is `com.crimsonlibrary.app`; the app source and its dedicated test fixture live under `crimson/`.

The former Lore application is not part of this tree. Its full pre-separation snapshot is preserved on `arena/6506ffb7-lantern` at commit `2f673189b731627624c4ea69ac70bf96c7c0a7da`. That branch and the existing Git history are left intact.

## Repository layout

- `crimson/app/` — Crimson Android app, readers, catalogue, storage and tests.
- `crimson/focus-fixture/` — auxiliary Android fixture used by audio-focus instrumentation.
- `crimson/ci/` and `.github/workflows/crimson-*.yml` — Crimson verification workflows and emulator helpers.
- `docs/crimson/` — architecture, format boundaries, setup notes and verification reports.
- `workers/crimson-notification-relay/` — separate notification relay source and typecheck workflow.
- The root Gradle wrapper/settings expose `:app` and `:focus-fixture` as Crimson modules. Their sources remain grouped under `crimson/`; the shared build entry point is at the repository root.

## Build and test

Prerequisites: JDK 17 and Android SDK 34.

From the repository root:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :focus-fixture:assembleDebug
python3 -m unittest discover -s crimson/tests -p 'check_*.py' -v
```

The integrated emulator suites are in `.github/workflows/crimson-ci.yml`; the smaller build/artifact gate is `.github/workflows/crimson-build-gate.yml`. The notification relay typecheck is in `.github/workflows/crimson-notification-relay-check.yml`.

## Firebase and external services

Crimson uses package-specific Firebase configuration; no `google-services.json` is committed. If provisioned, place Crimson's own file at `crimson/app/google-services.json` locally or supply the `CRIMSON_GOOGLE_SERVICES_JSON_BASE64` CI secret. Do not copy Lore's old package-specific config.

The repository-level Firebase project selection is intentionally unchanged. The checked-in shared Firestore rules retain the existing `/users/{uid}` policy and add the separate `/crimsonUsers/{uid}` namespace; the default remains deny. `firebase.json` points to those shared rules. The stricter template at `crimson/firebase/firestore.rules` is not selected by that root config. This separation change does not deploy rules or verify live Firebase, Drive, FCM or Worker credentials. Compare against the live rules and complete the service-specific acceptance steps before any deployment.

There is no signed Crimson release/deployment workflow in this change. Build outputs and external-service readiness must not be treated as release acceptance.

## Project documentation

Start at [`docs/crimson/architecture.md`](docs/crimson/architecture.md), then see [`docs/crimson/format-capabilities.md`](docs/crimson/format-capabilities.md), the Firebase notes in [`docs/crimson/firebase-setup.md`](docs/crimson/firebase-setup.md), and the current limits in [`docs/crimson/build-verification.md`](docs/crimson/build-verification.md). The browser-facing Crimson concept page is [`docs/crimson-library.html`](docs/crimson-library.html).
