#!/usr/bin/env bash
set -euo pipefail

log_file="${RUNNER_TEMP:-/tmp}/crimson-storage-inventory.log"
logcat_file="${RUNNER_TEMP:-/tmp}/crimson-storage-inventory-logcat.txt"

fail() { echo "::error::storage-inventory: $1"; exit 1; }

# First-failure evidence. Two runs failed this job silently (exit 1, no instrumentation
# output); these notices localize the failing command for the next occurrence.
echo '::notice::storage-inventory: journey script started'
adb devices | sed 's/^/::notice::storage-inventory adb devices: /' || fail "adb devices failed"
adb shell getprop sys.boot_completed | sed 's/^/::notice::storage-inventory sys.boot_completed: /' || fail "emulator not booted"

adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk || fail "debug APK install failed"
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || fail "androidTest APK install failed"
echo '::notice::storage-inventory: APKs installed; starting instrumentation'

set +e
adb shell am instrument -w -r \
  -e class com.crimsonlibrary.app.StorageInventoryJourneyTest \
  com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner \
  >"$log_file" 2>&1
instrumentation_status=$?
set -e

if [[ $instrumentation_status -ne 0 ]] || ! grep -q 'OK (1 test)' "$log_file"; then
  tail -100 "$log_file" | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Storage journey: /'
  adb logcat -d -t 1800 | grep -E 'AndroidRuntime|FATAL EXCEPTION|MainActivity|Room|SQLite|Crimson|Exception|Error' | tail -160 > "$logcat_file" || true
  if [[ -s "$logcat_file" ]]; then
    sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Storage logcat: /' "$logcat_file"
  fi
  exit 1
fi

echo '::notice::Offline library storage inventory journey passed'
