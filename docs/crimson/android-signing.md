# Crimson Android release signing

Crimson's immutable Android application ID is **`com.crimsonlibrary.app`**. Android permits an in-place update only when the new APK has that same ID, is signed by an accepted certificate, and has a greater `versionCode`. Losing or replacing the release private key makes direct-distribution installs permanently non-upgradeable.

> **Migration hold:** Do not generate a key, change certificates, clear storage, or uninstall an existing Crimson install until its data and installed certificate have been audited. Crimson sets `android:allowBackup="false"`, and its current Drive export is not comprehensive. Android-only operators must complete the [phone-only signing and installed-data migration runbook](android-phone-signing-and-migration.md) first.

## Security model

- The release keystore and passwords are never stored in Git, Gradle properties, workflow artifacts, or command arguments.
- `crimson/app/build.gradle.kts` reads signing inputs only from environment variables and refuses release packaging when any input is absent.
- Gradle also rejects a release keystore whose canonical path is inside the repository checkout.
- The production key is available only to the `crimson-release` GitHub environment. Pull-request workflows never receive it.
- The signed-release workflow runs only for a manual dispatch from `main`, decodes the keystore into the ephemeral runner temp directory with owner-only permissions, removes it before emulator/artifact actions run, and repeats cleanup in an `always()` step.
- `CRIMSON_SIGNING_CERT_SHA256` pins the public signing-certificate digest. CI compares both the baseline and candidate APK against it without writing the digest to logs.
- Base64 is transport encoding, **not encryption**. Never save the encoded keystore in the repository, an issue, a log, or an ordinary file share.

## One-time manual provisioning

Perform these steps only after the migration hold above is cleared. Use a trusted persistent device with `keytool`, `gh`, GNU `coreutils`, and durable encrypted backup destinations. A current official Termux installation on Android is supported; a traditional workstation is not required. Do not generate the only copy on a temporary CI runner, cloud shell, or Codespace.

1. Check out this repository outside the keystore directory and authenticate `gh` to `christinejury2006-ctrl/lantern`. Android operators should first follow the Termux preparation and certificate-audit steps in the phone-only runbook.
2. Run:

   ```sh
   bash crimson/ci/provision-release-signing.sh
   ```

   By default this creates or reuses `~/.config/crimson/signing/crimson-release.p12`, which is outside Git. Password prompts are silent. The script validates the key and streams these values directly into encrypted secrets in the GitHub Actions environment named `crimson-release`:

   - `CRIMSON_KEYSTORE_BASE64`
   - `CRIMSON_KEYSTORE_PASSWORD`
   - `CRIMSON_KEY_ALIAS`
   - `CRIMSON_KEY_PASSWORD`

   It records the public certificate digest separately as the environment variable `CRIMSON_SIGNING_CERT_SHA256`. On later runs, the script compares the local key with that readable pin and refuses to replace a different key accidentally.

   To reuse an existing release key at another external path, pass that path as the first argument. **Reuse the existing key if Crimson has ever shipped with it; do not generate a replacement.**

3. Immediately make at least two encrypted backups of the keystore in separately controlled locations. Store its password and alias in a password manager separately from at least one backup. GitHub Actions secrets cannot be read back and are not a disaster-recovery backup.
4. In GitHub, open **Settings → Environments → crimson-release**. Add required reviewers and restrict deployment branches to `main`. The workflow also enforces `main`, but the environment rule provides a second administrative boundary.
5. After this change is reviewed and merged, run **Actions → Crimson signed release → Run workflow** from `main`. Use a monotonically increasing `version_code`; the first persistent-key build defaults to `2` because the source tree currently uses version code `1` for development.

The provisioning script does not print the private key or passwords. Do not run it with shell tracing, redirect its process environment, or paste any secret into chat or an issue.

## Release and upgrade verification

`.github/workflows/crimson-signed-release.yml` performs all of the following before exposing the signed APK artifact:

1. Builds a release APK with environment-only credentials.
2. Uses `apksigner` to validate the APK signature and compare its signing-certificate SHA-256 digest with the protected pinned value.
3. Uses `aapt` to assert the application ID remains `com.crimsonlibrary.app` and the version code is parseable.
4. Installs a lower-version, same-certificate baseline on a clean API 29 emulator.
5. Runs `adb install -r` with the candidate, with no uninstall in between.
6. Confirms the package UID and `firstInstallTime` are unchanged, the candidate version is installed, and package-scoped data survives.

For the first signed release, CI creates a lower-version baseline from the same source and persistent key. For later releases, pass the prior successful signed-release workflow run ID as `previous_run_id`; CI downloads that actual prior artifact and proves that it upgrades to the candidate. Use the run that produced the APK actually distributed to users.

The verified artifact is named `crimson-signed-release` and is retained for 90 days. Preserve every distributed APK and its release metadata in durable release storage; Actions retention is not archival storage.

The same checks can be run against two APKs on a clean emulator:

```sh
CRIMSON_SIGNING_CERT_SHA256='<expected public certificate digest>' \
  crimson/ci/verify-upgrade-path.sh previous.apk candidate.apk
```

The digest is public certificate metadata, not a private key. The standard workflow reads it from the protected environment's configuration so subsequent provisioning can detect configuration drift.

## Existing debug installs, Google OAuth, and Google Play

A debug APK is signed by a machine-specific disposable debug key. Android cannot update a debug-signed install with a different release certificate. **Do not respond by uninstalling the current app.** First complete the phone-only data and certificate audit. If the debug key is unavailable, use only a reviewed and restore-tested migration path; uninstalling deletes app-private data.

Google authorization also binds an Android OAuth client to the package name and signing-certificate fingerprint. Before a newly signed Crimson build reconnects to Drive or personalized Books access, register that certificate for `com.crimsonlibrary.app` in the applicable Google/Firebase configuration. Never remove the old client until the old install's migration is complete.

If Google Play App Signing is enabled later, distinguish the Play-managed **app-signing key** from the local **upload key**. Users receive APKs signed by Play's app-signing key, so pin and verify the Play app-signing certificate for Play-delivered builds. Do not rotate or enroll keys without recording the distribution-specific upgrade implications.

## Local signed build

After provisioning, a local signed build can use the external keystore without writing credentials to a file:

```sh
export CRIMSON_KEYSTORE_PATH="$HOME/.config/crimson/signing/crimson-release.p12"
read -r -s -p 'Keystore password: ' CRIMSON_KEYSTORE_PASSWORD; export CRIMSON_KEYSTORE_PASSWORD; printf '\n'
export CRIMSON_KEY_ALIAS='crimson-release'
export CRIMSON_KEY_PASSWORD="$CRIMSON_KEYSTORE_PASSWORD"
./gradlew :app:assembleRelease -PcrimsonVersionCode=2 -PcrimsonVersionName=0.1.0
unset CRIMSON_KEYSTORE_PASSWORD CRIMSON_KEY_PASSWORD
```

If the key password differs, prompt for it separately rather than placing it in shell history. Never use `-P` or `-D` for passwords because command arguments can be exposed to other processes and logs.
