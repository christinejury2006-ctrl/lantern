# Crimson Firebase isolation

Crimson is configured to use the existing Firebase project `lore-digital-library`, but it must not reuse Lore's Android app registration, app configuration file, user documents, or account session.

## Required project provisioning

1. In Firebase Console, add a new **Android app** to `lore-digital-library` with package name `com.crimsonlibrary.app`.
2. Download that app's own `google-services.json` and place it at `crimson/app/google-services.json`. Do not copy `app/google-services.json` from Lore or edit its package name by hand.
3. Enable **Anonymous** sign-in in Firebase Authentication. Crimson uses a per-install anonymous Firebase identity for device push registration; it does not sign in as a Lore user.
4. Keep the Firebase project configuration file out of this branch until the new app registration exists. The Google Services Gradle plugin is conditional so CI and local builds remain usable before provisioning.

## Data boundary

- Lore's existing Firestore records remain under `/users/{uid}`.
- Crimson records and FCM device registrations live under `/crimsonUsers/{uid}`.
- The root `firebase.json` deploys the combined `/firestore.rules` file. That ruleset preserves Lore's existing `/users` rule and adds the Crimson-only `/crimsonUsers` rule.
- `crimson/firebase/firestore.rules` is a fail-closed Crimson-only policy template for a future standalone Firebase project. **Do not deploy that file to the shared Lore project**, because deploying a separate ruleset would replace the combined project rules.

The Firebase project and Authentication service are still shared at the project level. Crimson's anonymous UID is distinct from Lore's signed-in identity, and the Crimson app code never reads or writes Lore's collection. If strict service-level separation is required, use a separate Firebase project or provision an Identity Platform tenant rather than reusing the shared Auth tenant.

## Push notifications

Crimson creates five Android notification channels: library, sync, downloads, account, and recommendations. Data-message payloads are persisted in the local notification centre. FCM device tokens are registered under `crimsonUsers/{uid}/devices/{sha256-token}`; no token is written to Lore's user documents.

The app-side receiver and token registration are implemented. A trusted sender/backend that emits data-only FCM messages for Crimson events is still required for automated remote push delivery. Do not put Firebase service-account credentials in the Android app or repository.
