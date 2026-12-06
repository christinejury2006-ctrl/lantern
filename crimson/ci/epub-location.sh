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
# Exercise the generated, passage-level fixture and persist an acknowledged position.
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e retainReaderForRestart true -e class com.crimsonlibrary.app.EpubReaderJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-generated.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/epub-generated.log || { tail -100 /tmp/epub-generated.log; exit 1; }
for attempt in 1 2 3; do
  adb shell am force-stop com.crimsonlibrary.app
  adb shell am instrument -w -r -e verifyReaderAfterStop true -e retainReaderForRestart true -e class com.crimsonlibrary.app.EpubRestartTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-restart.log 2>&1 || true
  grep -q 'OK (1 test)' /tmp/epub-restart.log || { tail -100 /tmp/epub-restart.log; exit 1; }
  echo "::notice::Generated EPUB visible-passage restart iteration $attempt passed"
done
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.EpubReliabilityTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-reliability.log 2>&1 || true
grep -q 'OK (4 tests)' /tmp/epub-reliability.log || { tail -100 /tmp/epub-reliability.log; exit 1; }
echo '::notice::EPUB reliability tests passed'
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.EpubIdentityRotationTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-identity-rotation.log 2>&1 || true
grep -q 'OK (2 tests)' /tmp/epub-identity-rotation.log || { tail -100 /tmp/epub-identity-rotation.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB identity\/rotation: /'; exit 1; }
echo '::notice::EPUB identity and recreation tests passed'
for attempt in 1 2 3 4 5 6 7 8; do
  adb shell am force-stop com.crimsonlibrary.app
  adb shell am instrument -w -r -e class com.crimsonlibrary.app.RealEpubJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-location.log 2>&1 || true
  grep -q 'OK (1 test)' /tmp/epub-location.log || { tail -100 /tmp/epub-location.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB location: /'; exit 1; }
  echo "::notice::Real EPUB location navigation iteration $attempt passed"
done
