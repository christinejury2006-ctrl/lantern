#!/usr/bin/env bash
# Dedicated synthetic-fixture run. Never publish raw logcat, UI trees or instrumentation output.
set -euo pipefail
report=/tmp/crimson-mobi-report.txt
raw=$(mktemp)
trap 'rm -f "$raw"' EXIT
stage() { echo "MOBI stage: $*" | tee -a "$report"; }
: > "$report"
stage 'wait for emulator'
adb wait-for-device
stage 'disable network'
bash crimson/ci/disable-emulator-network.sh
stage 'install application'
adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk
stage 'install instrumentation'
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
stage 'seed pinned fixture'
adb shell "run-as com.crimsonlibrary.app sh -c 'cat > cache/real-sample.mobi'" < /tmp/libmobi-fixture/tests/samples/sample-cp1252.mobi
stage 'run MobiJourneyTest'
adb shell am instrument -w -r -e class com.crimsonlibrary.app.MobiJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > "$raw" 2>&1 || true
# Only retain known test names, exception class names and this test's source line numbers.
# Assertions, messages and device output may include content, paths or other private data.
python3 crimson/ci/summarize-mobi-failure.py "$raw" >> "$report"
if ! grep -q 'OK (2 tests)' "$raw"; then
  echo '::error::MOBI journey failed; see the sanitized failure report artifact.'
  cat "$report"
  exit 1
fi
stage 'both tests passed'
