#!/usr/bin/env bash
set -euo pipefail
adb root
adb wait-for-device
adb shell settings put global airplane_mode_on 1
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true
adb shell svc wifi disable
adb shell svc data disable
adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
for attempt in 1 2 3 4 5 6 7 8; do
  adb shell am force-stop com.crimsonlibrary.app
  adb shell am instrument -w -r -e class com.crimsonlibrary.app.RealEpubJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-location.log 2>&1 || true
  grep -q 'OK (1 test)' /tmp/epub-location.log || { tail -100 /tmp/epub-location.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB location: /'; exit 1; }
  echo "::notice::Real EPUB location navigation iteration $attempt passed"
done
