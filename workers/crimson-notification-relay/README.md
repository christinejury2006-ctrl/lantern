# Crimson notification relay

A separate Cloudflare Worker for Crimson. It does not read Lore's /users documents and does not modify the existing Lore notification relay. It verifies the caller's Firebase ID token, derives the recipient UID from that token, reads only /crimsonUsers/{uid}, and sends data-only FCM messages to that user's registered Crimson devices.

The Worker is intentionally deployable on Cloudflare Workers Free; it does not use Firebase Cloud Functions and does not require enabling Blaze. Firebase Authentication, Firestore and FCM remain in the existing lore-digital-library project.

## Required Firebase provisioning

1. Register a second Android app in the existing Firebase project with package com.crimsonlibrary.app.
2. Enable Anonymous Authentication for the initial per-install Crimson identity.
3. Enable the Firebase Cloud Messaging API.
4. Create a dedicated service account for this relay. Grant only:
   - roles/datastore.viewer to read Crimson device registrations and optional notification preferences.
   - roles/firebasecloudmessaging.admin to send FCM messages.
5. Keep the service-account key outside the repository and Android app.

## Deploy

From this directory:

~~~sh
npm install
npx wrangler secret put FIREBASE_PROJECT_ID
npx wrangler secret put GOOGLE_CLIENT_EMAIL
npx wrangler secret put GOOGLE_PRIVATE_KEY
npm run typecheck
npm run deploy
~~~

Use project ID lore-digital-library. Paste the private key only into Wrangler's secret prompt. Never put service-account credentials in GitHub source, Android resources, build artifacts, or chat. Keep the Cloudflare account on its Free plan.

## Request contract

Send an HTTPS POST with Authorization: Bearer <Firebase ID token> and JSON:

~~~json
{
  "eventId": "stable-event-id",
  "category": "sync",
  "title": "Library synced",
  "body": "Your latest changes are available.",
  "target": "library"
}
~~~

Allowed categories: library, sync, downloads, account, recommendations. The recipient UID is taken exclusively from the verified Firebase token, never from the request body. The relay respects optional preferences at crimsonUsers/{uid}/notificationSettings/default; absent settings default to enabled. It reads tokens only from crimsonUsers/{uid}/devices and prunes tokens that FCM reports as unregistered.

This is the trusted delivery endpoint, not an event scheduler. Product event producers (sync completion, download completion, account events, recommendation refresh) must call it with the user's Firebase ID token. A per-install anonymous identity can notify only that installation's Firebase UID; cross-device notifications require a deliberate account-linking identity shared by the user's devices.

## Security and cost

- The service account is read-only for Firestore and can send FCM; it cannot modify library metadata.
- Firebase ID tokens are verified against Google's Secure Token JWKS and the expected project audience/issuer.
- The relay ignores caller-supplied recipient IDs.
- FCM data messages contain no book titles, file paths, or other library contents unless a caller explicitly supplies them.
- No Firebase Cloud Function is used. Keep Cloudflare on its Free plan and monitor Google API usage.
