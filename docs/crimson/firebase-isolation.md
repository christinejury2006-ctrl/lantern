# Crimson Firebase isolation

Crimson uses the existing Firebase project lore-digital-library with a separate
Android app registration and an isolated Firestore namespace. It must not reuse
Lore's Android app registration, app configuration file, user documents, or
Firebase account session.

## Required project provisioning

1. Add a new Android app to lore-digital-library with package com.crimsonlibrary.app.
2. Download that app's own google-services.json to crimson/app/google-services.json.
   Do not copy Lore's app/google-services.json or edit its package name by hand.
3. Enable Anonymous sign-in for Crimson's initial per-install push identity.
4. Keep the app-specific config out of Git. The Google Services Gradle plugin is
   conditional so CI remains buildable before console provisioning.

## Data boundary

- Lore records remain under /users/{uid}.
- Crimson records and FCM registrations live under /crimsonUsers/{uid}.
- Root firebase.json points to the combined root firestore.rules file. That ruleset
  preserves the Lore /users owner rule and adds Crimson's /crimsonUsers owner rule.
- crimson/firebase/firestore.rules is a standalone-project template. Never deploy
  it to the shared Lore project.
- Deploying root firestore.rules replaces the entire project's active ruleset.
  Export and compare the live rules first; preserve any existing Lore-specific
  constraints before deploying.

The Firebase project and Authentication service are shared at project level.
Crimson's anonymous UID is distinct from Lore's signed-in identity. The app code
does not read or write Lore's collection. This is collection/session isolation,
not separate Firebase service billing or a separate Auth tenant.

## Push notifications

Crimson has five Android channels: library, sync, downloads, account and
recommendations. Data messages are persisted in the local notification centre.
Tokens are stored under crimsonUsers/{uid}/devices/{sha256-token}. Token refresh
work is network constrained; a replacement token is confirmed before the previous
token document is retired.

A separate sender lives in workers/crimson-notification-relay. It validates the
Firebase ID token, derives the UID from that token, reads only the Crimson namespace
and sends FCM data messages. It does not use Lore's existing notification relay.
The service account is read-only for Firestore and can send FCM. Credentials belong
only in Cloudflare Worker secrets.

The sender endpoint is implemented but not deployed. The Android app registration,
google-services.json, Anonymous provider, service-account roles, Worker secrets and
live delivery test still require authorized access to the Firebase and Cloudflare
projects. Per-install anonymous IDs do not provide cross-device delivery; that
requires an explicit account-linking design.
