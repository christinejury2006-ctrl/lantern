# Crimson phone-only signing and installed-data migration

This runbook is for an Android-only operator. It proves that Crimson's signing tools can be prepared and APKs can be audited from a phone, but it deliberately does **not** create, upload, rotate, or replace a signing key.

## Stop conditions

Do not uninstall Crimson, clear its storage, press **Remove local copy**, generate a new signing key, or distribute an APK under a different certificate yet.

Crimson currently declares `android:allowBackup="false"`. Android system backup therefore is not a recovery path for its private Room database, originals, covers, or preferences. Android also refuses to install an APK with a different signing certificate over `com.crimsonlibrary.app`; uninstalling first would delete that private data.

Recording the installed certificate is necessary, but the certificate is public metadata and cannot sign an update. A no-uninstall update is possible only if the private key corresponding to the installed certificate is still available. If it is unavailable, use the decision gate below before changing certificates.

## 1. Make and verify the built-in Drive checkpoint

These steps preserve the data covered by Crimson's current cloud formats. They are a checkpoint, not a complete app backup.

1. Open Crimson's main shelf. In the horizontally scrolling action row below the search box, scroll sideways if necessary and tap **Storage**. This is Crimson's Storage dialog, not Android's App info screen.
2. Tap **Authorize Google Drive**, select the intended Google account, and wait for **Google Drive permission granted**. Crimson requests only `drive.file`, so it can access files it created or that the user explicitly opened—not the account's other files.
3. Tap **Back up library organization**. Do not continue until the status says **Library organization backed up and independently verified in Google Drive.**
4. Tap **Back up listening queue**. Wait for **Listening queue backed up to Google Drive.** The queue is separate from each audiobook's manifest.
5. Make a written checklist of every book in **Library** and **Archive**. Also inspect **Trash**. A trashed book cannot be backed up from its details; restore any trashed book that must be preserved before continuing.
6. For each book that still has a local payload:
   - tap the shelf entry to open its details;
   - tap **Back up to Drive**;
   - wait for **Verified book and catalogue manifest backed up to Google Drive: _title_. Local original retained.**;
   - tick that title on the checklist only after that exact verified result.
7. Return to **Storage** and run **Back up library organization** and **Back up listening queue** again so edits made during the per-book pass are represented by the newest snapshots.
8. Tap **Discover cloud library**. The result must report the expected cloud books with no unexplained ambiguous or rejected objects. Discovery verifies catalogue metadata and materializes metadata-only shelf entries; it does **not** download book payloads.
9. In the Google Drive app, confirm that the selected account contains a visible **Crimson Library** folder, `crimson-library-state.json`, `crimson-listening-queue.json`, and the expected book/manifest objects. File presence is only a secondary check; Crimson's independently verified success messages are the primary check.

Do not test recovery by deleting a local copy. A real restore rehearsal must use a separate test install/device or an isolated emulator, never the only current copy.

### What this checkpoint does and does not cover

| Data | Current Drive coverage |
| --- | --- |
| Original book/audiobook payload and cover | Per-book **Back up to Drive** |
| Book metadata and lifecycle | Per-book manifest |
| Collections and per-book memberships | Per-book manifest plus global organization snapshot |
| Bookmarks, EPUB annotations, reading progress | Per-book manifest |
| Audiobook checkpoints | Per-book manifest |
| Recommendation decisions, edition links, recommendation genres | Global organization snapshot |
| Listening queue | Separate queue snapshot |
| Reader display preferences (EPUB/PDF/MOBI/comics) | **Not covered** |
| Notification history/state | **Not covered** |
| Google authorization and Firebase tokens | Intentionally not portable; reauthorize instead |
| Miscellaneous private preferences | **Not proven covered** |

There is no current bulk **back up every book** action. Every local book must be checked individually.

## 2. Audit the APK actually installed on the phone

The following commands inspect existing APKs only. They do not invoke `keytool -genkeypair` and do not create signing material.

### Prepare Termux

Use the current official Termux build rather than an obsolete Play Store build. In Termux:

```sh
pkg update
pkg install android-tools apksigner aapt coreutils
mkdir -p "$HOME/crimson-audit"
chmod 700 "$HOME/crimson-audit"
```

The Termux `apksigner` package supplies its Java runtime. `android-tools` supplies `adb`; `aapt` reads the package/version metadata.

### Connect Termux to the same phone

On Android 11 or later:

1. Enable **Developer options → Wireless debugging**.
2. Open **Pair device with pairing code**. Keep that screen open or use split screen.
3. In Termux, use the address, pairing port, and six-digit code shown by Android:

   ```sh
   adb pair PHONE_ADDRESS:PAIRING_PORT
   ```

4. Back on the main **Wireless debugging** screen, note its normal debugging port. It is usually different from the pairing port. Connect with:

   ```sh
   adb connect PHONE_ADDRESS:DEBUGGING_PORT
   adb devices
   ```

Only continue when `adb devices` shows one `device` entry. Turn Wireless debugging off after the audit.

### Pull and report the installed base APK

```sh
PACKAGE=com.crimsonlibrary.app
REMOTE_APK=$(
  adb shell pm path "$PACKAGE" | tr -d '\r' |
    sed -n 's/^package://p' | grep '/base\.apk$' | head -n 1
)
[ -n "$REMOTE_APK" ] || {
  echo "Could not locate Crimson's installed base APK" >&2
  exit 1
}

INSTALLED_APK="$HOME/crimson-audit/current-installed.apk"
adb pull "$REMOTE_APK" "$INSTALLED_APK"
chmod 600 "$INSTALLED_APK"

REPORT="$HOME/crimson-audit/current-installed-report.txt"
{
  printf 'Package audit (UTC): '
  date -u '+%Y-%m-%dT%H:%M:%SZ'
  apksigner verify --verbose "$INSTALLED_APK"
  apksigner verify --print-certs "$INSTALLED_APK" 2>&1
  aapt dump badging "$INSTALLED_APK" |
    grep -E "^(package:|sdkVersion:|targetSdkVersion:|application-debuggable$)"
  sha256sum "$INSTALLED_APK"
} | tee "$REPORT"
chmod 600 "$REPORT"
```

Keep the report and APK together. The report must show:

- package name `com.crimsonlibrary.app`;
- the installed `versionCode` and `versionName`;
- `Signer #1 certificate SHA-256 digest`;
- whether `application-debuggable` is present;
- successful APK signature verification.

The certificate digest is not a private key. It is safe certificate metadata, but keep the complete report private because it also describes the installed build.

### Inspect an already-downloaded APK

If a prior release or Actions artifact is already in Android's Downloads folder, grant Termux shared-storage access only if needed, then copy it into the private audit directory:

```sh
termux-setup-storage
cp "$HOME/storage/downloads/FILE.apk" "$HOME/crimson-audit/downloaded.apk"
chmod 600 "$HOME/crimson-audit/downloaded.apk"

apksigner verify --verbose "$HOME/crimson-audit/downloaded.apk"
apksigner verify --print-certs "$HOME/crimson-audit/downloaded.apk" 2>&1
aapt dump badging "$HOME/crimson-audit/downloaded.apk" |
  grep -E "^(package:|sdkVersion:|targetSdkVersion:|application-debuggable$)"
sha256sum "$HOME/crimson-audit/downloaded.apk"
```

Do not install it yet. Its certificate digest must equal the installed digest for an in-place update, its package must remain `com.crimsonlibrary.app`, and its `versionCode` must be greater. A matching APK file does not prove possession of the corresponding private key.

## 3. Optional encrypted safety snapshot for a debuggable install

This is a contingency capture, not a completed restore path. It works only if the installed APK report contains the exact line `application-debuggable` and `run-as` succeeds. It does not work for a normal non-debuggable release.

First install the encryption tool and test access:

```sh
pkg install age
PACKAGE=com.crimsonlibrary.app
adb shell run-as "$PACKAGE" id
adb shell run-as "$PACKAGE" pwd
```

If Android reports that the package is not debuggable, or `pwd` does not resolve to Crimson's private data directory, stop. Do not root the phone or weaken Android security for this migration.

If both checks succeed, force-stop Crimson so Room and its write-ahead log are quiescent, then stream the `run-as` working directory directly into passphrase encryption. No unencrypted tar archive is written:

```sh
set -o pipefail
STAMP=$(date -u '+%Y%m%dT%H%M%SZ')
SNAPSHOT="$HOME/crimson-audit/crimson-private-$STAMP.tar.age"

adb shell am force-stop com.crimsonlibrary.app
adb exec-out run-as com.crimsonlibrary.app \
  sh -c 'tar -cf - .' |
  age -p -o "$SNAPSHOT"
chmod 600 "$SNAPSHOT"

age -d "$SNAPSHOT" | tar -tf - >/dev/null
sha256sum "$SNAPSHOT" | tee "$SNAPSHOT.sha256"
chmod 600 "$SNAPSHOT.sha256"
```

Use a unique, high-entropy passphrase and store it in a password manager. Keep at least two copies of the encrypted `.tar.age` file in separately controlled locations. Do not put an unencrypted snapshot in Downloads, Drive, Git, an issue, or chat.

A raw snapshot must not be restored casually. A reviewed migration bridge would have to be signed by the eventual persistent certificate, be explicitly debuggable only for migration, restore while the app is stopped, preserve ownership, validate the Room schema and files, and then be upgraded immediately to a non-debuggable release signed by the same persistent key. This bridge has not been implemented or validated yet.

## 4. Certificate-transition decision gate

Do not proceed to signing-key creation until one of these paths is complete:

### Path A — installed private key is available

1. Derive its public certificate digest without printing the password.
2. Confirm it exactly matches the installed APK report.
3. Build an export-capable update with that existing key and a higher version code.
4. Install it in place; do not uninstall.
5. Produce and independently validate the comprehensive export described below.

This is the preferred zero-loss route.

### Path B — installed app is debuggable, but its key is unavailable

1. Preserve the verified Drive checkpoint.
2. Preserve and test-decrypt the encrypted `run-as` snapshot.
3. Implement and test the one-time migration bridge on disposable data/emulators.
4. Create the persistent key only after the bridge and rollback plan are reviewed.
5. Uninstall only when the encrypted source snapshot, restore bridge, ordinary release upgrade, and post-restore checks have all passed a rehearsal.

### Path C — installed key is unavailable and app is not debuggable

Android provides no supported way to extract all private data when `allowBackup=false`. The existing Drive checkpoint is the recoverable subset. Remain on the installed app until either an existing matching private key is found or the user explicitly accepts loss of uncovered preferences/state after a verified cloud-restore rehearsal.

## 5. Required comprehensive export/import before a zero-loss transition

The migration feature should be delivered as an in-place update signed with the currently installed key whenever that key exists. It should:

- use a versioned, documented archive format and retain `com.crimsonlibrary.app`;
- export all user-owned Room entities, originals, covers, bookmarks, annotations, progress, collections, edition links, recommendation state, queue state, notification history, and allowlisted reader preferences;
- deliberately exclude OAuth access tokens, Firebase tokens, and other device credentials, which must be reacquired;
- stream through authenticated encryption using a user-held passphrase and write through Android's Storage Access Framework, with no plaintext temporary archive;
- include per-entry sizes and SHA-256 hashes plus an authenticated top-level manifest covered by the archive's AEAD integrity check;
- validate format version, hashes, paths, free space, and database compatibility before mutating the destination;
- stage files, import database state transactionally, reject path traversal/duplicates, and roll back on failure;
- provide a dry-run inventory and a post-import report comparing record counts and payload hashes;
- be tested with EPUB, PDF, comics, single-file audio, grouped audio, archived/trashed books, annotations, and non-default reader settings.

An export is not accepted merely because a file was created. It needs a successful decrypt/validate pass and a full restore rehearsal on disposable storage.

## 6. Phone-only signing setup after the migration gate

Secure provisioning is feasible from Android because Termux currently supplies `git`, `gh`, GNU `coreutils`, `apksigner` (and Java/keytool), `aapt`, and `age`. After—not before—the decision gate is approved:

1. Install the tools in a current official Termux build and authenticate GitHub CLI with its browser/device flow. Never paste a GitHub token into chat or save it in the repository.
2. Clone the reviewed repository into Termux private storage. Keep the PKCS12 keystore under Termux's private `$HOME/.config/crimson/signing/`, outside the clone.
3. Reuse a matching existing key if one exists. Never create a replacement for an already distributed certificate.
4. Before enabling releases, make two separately controlled encrypted backups and keep the alias/password in a password manager separate from at least one backup. Termux app data and GitHub Actions secrets are not backups.
5. Run the repository provisioning script only after explicit approval. It streams the PKCS12 and passwords into the protected `crimson-release` GitHub environment and pins the public certificate digest; it does not commit them.
6. In GitHub's mobile web UI, protect the `crimson-release` environment with required reviewers and a `main`-only deployment rule.
7. Register the new signing certificate fingerprint for Crimson's Android OAuth client before testing Drive authorization. Certificate changes can otherwise break Google authorization even though the package ID is unchanged.
8. Run the signed-release workflow, retain its APK durably, and require both the certificate check and real `adb install -r` upgrade check to pass before distribution.

The companion signing controls and CI workflow are documented in [android-signing.md](android-signing.md).

## Go/no-go checklist

- [ ] Current installed APK, package, version, debuggable status, APK hash, and certificate digest recorded.
- [ ] Matching installed private key found, **or** an approved debuggable-snapshot migration path exists.
- [ ] Every irreplaceable Library/Archive/Trash item accounted for.
- [ ] Every local book has an independently verified Drive payload and manifest.
- [ ] Global library organization and listening queue backed up last.
- [ ] Cloud discovery result reconciled with the written inventory.
- [ ] Uncovered preferences/state either exported and restore-tested or explicitly accepted as loss.
- [ ] New certificate registered for Android Google OAuth.
- [ ] Persistent keystore has two encrypted backups outside Git and outside Termux app data.
- [ ] Same-certificate, higher-version in-place upgrade test passed.

Until every applicable item is checked, the decision is **NO-GO**: keep Crimson installed and keep the signing PR unmerged.
