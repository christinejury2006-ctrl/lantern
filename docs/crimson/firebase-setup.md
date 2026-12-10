# Crimson Firebase setup

Crimson intentionally reuses the existing Firebase project lore-digital-library.
Do not create a second Firebase project and do not change Crimson's Android
applicationId to Lore's package name.

## One project, two Android apps

Firebase projects can contain multiple Android app registrations. Register Crimson
inside the existing lore-digital-library project:

1. Open Firebase Console and select lore-digital-library.
2. In Project Overview, choose Add app and select Android.
3. Register the exact package name com.crimsonlibrary.app (case-sensitive).
4. Use Crimson as the app nickname.
5. Download the app-specific google-services.json.
6. Place it at crimson/app/google-services.json locally. It is ignored by Git.
7. Keep Lore's existing com.lantern.library app registration and config untouched.

Firebase app registrations have immutable package names. The display nickname can
be Crimson; the Firebase project ID remains lore-digital-library. This gives
Crimson its own Android identity while reusing the approved Firebase project.

## Enable services and preserve the existing project

- Authentication: enable the Anonymous provider for Crimson's initial per-install
  push identity. This identity is separate from Lore's signed-in Firebase session.
  Cross-device account linking is not implemented and must not be implied.
- Cloud Firestore: root firestore.rules keeps Lore under /users/{uid} and Crimson
  under /crimsonUsers/{uid}, with owner-only access. Before deployment, export and
  compare the currently deployed Lore rules. Deploying firestore.rules replaces the
  project's entire ruleset, so preserve every existing Lore rule before applying it.
- Cloud Messaging: enable Firebase Cloud Messaging API for the project.
- Android 13+: allow the app's existing notification-permission flow to request
  POST_NOTIFICATIONS.

Never deploy crimson/firebase/firestore.rules to the shared project. It is a
standalone-project template and would replace the combined ruleset.

## Android configuration

The Google Services Gradle plugin is applied only when the app-specific config file
exists. This keeps local and CI builds reproducible before console provisioning.
Once the config is present, the plugin validates the client package name.

Crimson never reads or writes Lore's /users documents. Its device tokens are stored
under /crimsonUsers/{uid}/devices/{sha256-token}. The registration worker uses
network-constrained WorkManager, retains pending tokens until Firestore confirms
the write, appends work when tokens rotate during an active upload, and retires
the previous token only after the replacement is accepted.

## Trusted push delivery

A separate Cloudflare Worker lives in workers/crimson-notification-relay. It
verifies a Firebase ID token, derives the recipient UID from that token, reads
only Crimson device registrations and optional notification settings, and sends
data-only FCM messages. It does not touch Lore's notification relay or /users data.
It is designed for Cloudflare Workers Free and does not require Firebase Blaze.

Create a dedicated Google service account for the relay with only:
- roles/datastore.viewer for reading Firestore device/settings records.
- roles/firebasecloudmessaging.admin for sending FCM messages.

Keep its key in Cloudflare Worker secrets only. Never put it in Android, GitHub,
the repository, or chat. See workers/crimson-notification-relay/README.md.

The relay is a delivery endpoint, not an event scheduler. App/backend event
producers must call it. A per-install anonymous identity can notify only devices
sharing that same Firebase UID; cross-device notifications require a deliberate
account-linking identity shared by those devices.

## Operational acceptance still requiring project access

- Register Crimson's Android app and supply its own google-services.json.
- Verify Anonymous sign-in and the currently deployed Firestore rules in the
  existing Firebase project; do not overwrite Lore's rules without comparison.
- Provision the least-privilege relay service account, enable FCM API, and deploy
  the separate Cloudflare Worker.
- Test real token registration, rotation, offline retry and an actual server-originated
  FCM delivery to an installed Crimson build.
- Confirm Drive backup/restore separately. Firebase metadata and FCM registration
  do not replace the user's Drive-backed library payloads.
