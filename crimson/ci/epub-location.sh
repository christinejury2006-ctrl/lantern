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
grep -q 'OK (3 tests)' /tmp/epub-identity-rotation.log || { tail -100 /tmp/epub-identity-rotation.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB identity\/rotation: /'; exit 1; }
echo '::notice::EPUB identity and orientation tests passed'
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.EpubRestoreQualityTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-restore-quality.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/epub-restore-quality.log || { tail -100 /tmp/epub-restore-quality.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Restore quality: /'; exit 1; }
echo '::notice::Restore quality regression passed'
# Keep the Room transaction locked while a newer position write is pending, then
# force-stop the app and verify the last committed position in a new process.
adb shell am force-stop com.crimsonlibrary.app
if ! adb shell run-as com.crimsonlibrary.app rm -f files/pending-write-blocked.marker files/pending-write-completed.marker; then
  echo '::error::Pending-write setup failed before instrumentation; check adb connection and run-as.'
  adb devices -l || true
  exit 1
fi
echo '::notice::Pending-write seed starting'
adb shell am instrument -w -r -e pendingWritePhase seed -e class 'com.crimsonlibrary.app.EpubPendingWriteDeathTest#seedBlockedWrite' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-pending-seed.log 2>&1 &
seed_pid=$!
ready=0
for attempt in $(seq 1 60); do
  if adb shell run-as com.crimsonlibrary.app test -f files/pending-write-blocked.marker >/dev/null 2>&1; then ready=1; break; fi
  if ! kill -0 "$seed_pid" 2>/dev/null; then break; fi
  sleep 1
done
if [ "$ready" -ne 1 ]; then
  echo '::error::Pending-write seed did not signal readiness; diagnostic output follows.'
  stage=$(adb shell run-as com.crimsonlibrary.app cat files/pending-write-stage.txt 2>&1 || true)
  printf '::error::Pending-write last stage: %s\n' "$stage"
  tail -100 /tmp/epub-pending-seed.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Pending-write seed: /'
  adb devices -l || true
  kill "$seed_pid" 2>/dev/null || true
  exit 1
fi
echo '::notice::Pending-write seed signalled readiness'
if ! adb shell am force-stop com.crimsonlibrary.app; then
  echo '::error::ADB force-stop failed after pending-write readiness.'
  adb devices -l || true
  exit 1
fi
wait "$seed_pid" || true
if ! timeout 30 adb wait-for-device; then
  echo '::error::Emulator did not reconnect after pending-write force-stop.'
  adb devices -l || true
  exit 1
fi
echo '::notice::Pending-write verification starting after force-stop'
adb shell am instrument -w -r -e pendingWritePhase verify -e class 'com.crimsonlibrary.app.EpubPendingWriteDeathTest#verifyAcknowledgedPositionAfterDeath' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-pending-verify.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/epub-pending-verify.log || { tail -100 /tmp/epub-pending-verify.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Pending position death: /'; exit 1; }
echo '::notice::Blocked pending position was unacknowledged after force-stop; committed position retained'
for attempt in 1 2 3 4 5 6 7 8; do
  adb shell am force-stop com.crimsonlibrary.app
  adb shell am instrument -w -r -e class com.crimsonlibrary.app.RealEpubJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/epub-location.log 2>&1 || true
  grep -q 'OK (1 test)' /tmp/epub-location.log || { tail -100 /tmp/epub-location.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB location: /'; exit 1; }
  echo "::notice::Real EPUB location navigation iteration $attempt passed"
done
