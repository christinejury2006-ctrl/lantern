# Crimson Firebase setup

Crimson intentionally reuses the existing Firebase project `lore-digital-library`.
Do **not** create a second Firebase project and do not change Crimson's Android
`applicationId` to Lore's package name.

## One project, two Android apps

Firebase projects can contain multiple Android app registrations. Register Crimson
inside the existing `lore-digital-library` project:

1. Open Firebase Console and select `lore-digital-library`.
2. In Project Overview, choose **Add app** and select Android.
3. Register the exact package name `com.crimsonlibrary.app` (case-sensitive).
4. Use **Crimson** as the app nickname.
5. Download the app-specific `google-services.json`.
6. Place it at `crimson/app/google-services.json` locally. It is ignored by Git.
7. Keep Lore's existing `com.lantern.library` app registration and config untouched.

Firebase app registrations have immutable package names. The display nickname can
be Crimson; the Firebase project ID remains `lore-digital-library`. This is the
supported way to give Crimson its own Android identity while reusing Lore's Firebase
project and services.

## Enable services

- Authentication: enable the **Anonymous** provider for the current per-install
  Crimson push identity. A proper Crimson account-linking flow is still separate work.
- Cloud Firestore: the repository's root `firestore.rules` already keeps Lore under
  `/users/{uid}` and Crimson under `/crimsonUsers/{uid}`, with owner-only access.
  Review and deploy the combined ruleset only after confirming it preserves the
  currently deployed Lore rules.
- Cloud Messaging: enable FCM for the project. Android 13+ notification permission
  is requested by the app's existing notification journey.

## Build behavior

The Google Services Gradle plugin is applied only when the app-specific config file
exists. This keeps local and CI builds reproducible before console provisioning.
Once the config is present, the plugin validates that it contains a client matching
`com.crimsonlibrary.app`.

Crimson never reads or writes Lore's `/users` documents. Its device tokens are
stored below `/crimsonUsers/{uid}/devices/{tokenHash}`. Token registration is
queued through network-constrained WorkManager and retained locally until Firestore
confirms the write.

## Remaining operational acceptance

- Add the Crimson Android app registration and supply its config file.
- Verify anonymous sign-in is enabled and the deployed Firestore rules permit only
  the authenticated owner's Crimson namespace.
- Test token registration, rotation, app reinstall, offline retry, and an actual
  server-originated FCM delivery.
- Server-side FCM sending must use a trusted backend / Firebase Admin SDK. Never put
  a service-account key or FCM server credential in the Android app.
- Confirm Drive backup/restore separately. Firebase metadata and FCM registration
  do not replace the user's Drive-backed library payloads.
