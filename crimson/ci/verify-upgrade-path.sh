#!/usr/bin/env bash
# Prove that Android accepts a signed Crimson APK as an in-place update.
set -euo pipefail
set +x

if [ "$#" -ne 2 ]; then
  echo "Usage: CRIMSON_SIGNING_CERT_SHA256=<digest> $0 <installed-baseline.apk> <candidate.apk>" >&2
  exit 2
fi

baseline_apk=$1
candidate_apk=$2
application_id=com.crimsonlibrary.app
script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)

echo "Upgrade check: verifying baseline signature and application ID."
"$script_dir/verify-signed-apk.sh" "$baseline_apk"
echo "Upgrade check: verifying candidate signature and application ID."
"$script_dir/verify-signed-apk.sh" "$candidate_apk"

find_aapt() {
  if [ -n "${AAPT_BIN:-}" ] && [ -x "$AAPT_BIN" ]; then
    printf '%s\n' "$AAPT_BIN"
  elif command -v aapt >/dev/null 2>&1; then
    command -v aapt
  elif [ -n "${ANDROID_HOME:-}" ]; then
    find "$ANDROID_HOME/build-tools" -mindepth 2 -maxdepth 2 -type f -name aapt -perm -u+x -print | sort -V | tail -1
  fi
}

aapt=$(find_aapt)
if [ -z "$aapt" ] || [ ! -x "$aapt" ]; then
  echo "Unable to locate aapt." >&2
  exit 2
fi
if ! command -v adb >/dev/null 2>&1; then
  echo "Unable to locate adb." >&2
  exit 2
fi

apk_version_code() {
  local report
  report=$("$aapt" dump badging "$1")
  printf '%s\n' "$report" | sed -n "s/^package: .* versionCode='\([0-9][0-9]*\)'.*/\1/p" | head -1
}

baseline_version=$(apk_version_code "$baseline_apk")
candidate_version=$(apk_version_code "$candidate_apk")
if ! [[ "$baseline_version" =~ ^[0-9]+$ && "$candidate_version" =~ ^[0-9]+$ ]]; then
  echo "Both APKs must have parseable version codes." >&2
  exit 1
fi
if [ "$candidate_version" -le "$baseline_version" ]; then
  echo "The candidate version code must be greater than the installed baseline." >&2
  exit 1
fi

echo "Upgrade check: version ordering validated; waiting for emulator."
adb wait-for-device
if adb shell pm path "$application_id" 2>/dev/null | grep -q '^package:'; then
  echo "Upgrade verification requires a clean emulator with no Crimson package installed." >&2
  exit 1
fi

echo "Upgrade check: installing baseline."
install_result=$(adb install "$baseline_apk")
if ! grep -qx 'Success' <<<"$install_result"; then
  echo "Android rejected the signed baseline APK." >&2
  exit 1
fi
unset install_result
adb shell am start -W -n "$application_id/.MainActivity" >/dev/null

package_report=$(adb shell dumpsys package "$application_id")
before_uid=$(printf '%s\n' "$package_report" | sed -n 's/^[[:space:]]*userId=\([0-9][0-9]*\).*/\1/p' | head -1)
before_first_install=$(printf '%s\n' "$package_report" | sed -n 's/^[[:space:]]*firstInstallTime=//p' | head -1 | tr -d '\r')
unset package_report
if [ -z "$before_uid" ] || [ -z "$before_first_install" ]; then
  echo "Could not capture the baseline package identity." >&2
  exit 1
fi

# Android removes this package-scoped directory on uninstall. Its survival, together with
# a stable UID and firstInstallTime, distinguishes an actual update from reinstalling.
external_dir="/sdcard/Android/data/$application_id/files"
marker_path="$external_dir/crimson-ci-upgrade-marker"
marker="crimson-upgrade-$baseline_version-to-$candidate_version"
adb shell mkdir -p "$external_dir"
printf '%s' "$marker" | adb shell "cat > '$marker_path'"
sleep 2

echo "Upgrade check: installing candidate over baseline."
upgrade_result=$(adb install -r "$candidate_apk")
if ! grep -qx 'Success' <<<"$upgrade_result"; then
  echo "Android rejected the in-place Crimson update." >&2
  exit 1
fi
unset upgrade_result

echo "Upgrade check: validating identity, version and package-scoped marker."
package_report=$(adb shell dumpsys package "$application_id")
after_uid=$(printf '%s\n' "$package_report" | sed -n 's/^[[:space:]]*userId=\([0-9][0-9]*\).*/\1/p' | head -1)
after_first_install=$(printf '%s\n' "$package_report" | sed -n 's/^[[:space:]]*firstInstallTime=//p' | head -1 | tr -d '\r')
installed_version=$(printf '%s\n' "$package_report" | sed -n 's/^[[:space:]]*versionCode=\([0-9][0-9]*\).*/\1/p' | head -1)
unset package_report
marker_after=$(adb shell cat "$marker_path" 2>/dev/null | tr -d '\r')

if [ "$after_uid" != "$before_uid" ] || [ "$after_first_install" != "$before_first_install" ]; then
  echo "Package identity changed; Android did not perform the expected in-place update." >&2
  exit 1
fi
if [ "$installed_version" != "$candidate_version" ]; then
  echo "The installed version does not match the candidate APK." >&2
  exit 1
fi
if [ "$marker_after" != "$marker" ]; then
  echo "Package-scoped data did not survive the update." >&2
  exit 1
fi
adb shell am start -W -n "$application_id/.MainActivity" >/dev/null

echo "Verified Crimson in-place upgrade: Android retained package identity and package-scoped data."
