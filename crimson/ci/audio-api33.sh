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
adb shell pm revoke com.crimsonlibrary.app android.permission.POST_NOTIFICATIONS
adb shell am instrument -w -r -e class 'com.crimsonlibrary.app.AudioQueueTest#queuesSecondBookWithoutReplacingFirstAndSavesItsOwnPosition' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio33-denied.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/audio33-denied.log || { tail -100 /tmp/audio33-denied.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::API 33 denied: /'; exit 1; }
echo '::notice::API 33 permission denied queue playback and simulated noisy route passed'
adb shell pm grant com.crimsonlibrary.app android.permission.POST_NOTIFICATIONS
adb shell am instrument -w -r -e retainAudioForRestart true -e class com.crimsonlibrary.app.AudioJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio33-granted.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/audio33-granted.log || { tail -100 /tmp/audio33-granted.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::API 33 granted: /'; exit 1; }
echo '::notice::API 33 permission granted background, screen-off and notification controls passed'
