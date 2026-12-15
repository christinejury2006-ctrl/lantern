#!/usr/bin/env bash
set -euo pipefail
# The trap preserves synthetic evidence even when instrumentation or an assertion fails.
mkdir -p crimson/shelf-evidence
collect_shelf_failure() {
  result=$?
  if [ "$result" -ne 0 ]; then
    echo "::error::Shelf script failed at stage: ${stage:-before-device} (exit $result)"
    adb pull /sdcard/Android/data/com.crimsonlibrary.app/files/shelf-evidence/. crimson/shelf-evidence/ || true
    adb exec-out screencap -p > crimson/shelf-evidence/failure-screen.png || rm -f crimson/shelf-evidence/failure-screen.png
  fi
}
trap collect_shelf_failure EXIT
stage=wait-for-device
echo "::notice::Shelf stage: $stage"
adb wait-for-device
stage=configure-device
echo "::notice::Shelf stage: $stage"
# 20:9 phone geometry: the aspect that produced the pink letterbox bars.
adb shell wm size 1080x2400
adb shell settings put global animator_duration_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global window_animation_scale 1
stage=offline-and-install
echo "::notice::Shelf stage: $stage"
bash crimson/ci/disable-emulator-network.sh
adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
stage=instrumentation
echo "::notice::Shelf stage: $stage"
adb shell am instrument -w -r -e class 'com.crimsonlibrary.app.ShelfPhoneLayoutTest' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/shelf-layout.log
grep -q 'OK (3 tests)' /tmp/shelf-layout.log || { tail -100 /tmp/shelf-layout.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Shelf layout: /'; exit 1; }
stage=full-screen-evidence
echo "::notice::Shelf stage: $stage"
# Real library activity with seeded books: full-screen shelf capture for reference comparison.
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class 'com.crimsonlibrary.app.FullScreenShelfEvidenceTest' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/shelf-fullscreen.log
grep -q 'OK (1 test)' /tmp/shelf-fullscreen.log || { tail -100 /tmp/shelf-fullscreen.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Full-screen shelf evidence: /'; exit 1; }
stage=collect-evidence
echo "::notice::Shelf stage: $stage"
adb pull /sdcard/Android/data/com.crimsonlibrary.app/files/shelf-evidence/. crimson/shelf-evidence/ || true
for shot in shelf-phone-populated.png shelf-phone-empty.png fullscreen-shelf.png; do test -s "crimson/shelf-evidence/$shot" || { echo "::error::Missing $shot"; exit 1; }; done
echo '::notice::Phone-sized shelf layout, splash framing and full-screen shelf capture passed on a 1080x2400 emulator'
