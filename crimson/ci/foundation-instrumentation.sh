#!/usr/bin/env bash
set -Ee
trap 'status=$?; echo "::error::Foundation instrumentation command failed at line ${LINENO}: ${BASH_COMMAND} (exit=${status})"; exit "$status"' ERR
adb wait-for-device
bash crimson/ci/disable-emulator-network.sh
crimson/ci/gradle-retry.sh :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.retainFixtureForRestart=true -Pandroid.testInstrumentationRunnerArguments.broadFoundation=true > /tmp/crimson-android.log 2>&1 || { mkdir -p crimson/screenshots; adb pull /sdcard/crimson-reader-scroll-failure.png crimson/screenshots/epub-scroll-failure.png || true; adb pull /sdcard/assignment07-edit-failure.png crimson/screenshots/assignment07-edit-failure.png || true; adb pull /sdcard/assignment07-shelf.png crimson/screenshots/assignment07-shelf.png || true; adb pull /sdcard/assignment07-detail.png crimson/screenshots/assignment07-detail.png || true; adb pull /sdcard/assignment08-reader.png crimson/screenshots/assignment08-reader.png || true; python3 -c 'import glob,xml.etree.ElementTree as E; files=glob.glob("crimson/app/build/outputs/androidTest-results/connected/**/TEST-*.xml",recursive=True); failures=[x.text or "" for f in files for x in E.parse(f).getroot().iter("failure")]; print("::error::"+("\n".join(failures))[:12000].replace("%","%25").replace("\n","%0A"))'; tail -80 /tmp/crimson-android.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::/'; exit 1; }
echo '::notice::Connected Android instrumentation tests completed successfully'
# A green connected run does not prove a given class was collected and executed
# (the broad suite also skips some classes by design), so run the licence screen
# test by name and require its exact result.
# connectedDebugAndroidTest uninstalls both APKs when it finishes, so reinstall
# before running a class by name.
adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.LicensesScreenTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/crimson-licenses.log 2>&1 || true
grep -q 'OK (2 tests)' /tmp/crimson-licenses.log || { tail -60 /tmp/crimson-licenses.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Licence screen evidence: /'; exit 1; }
echo '::notice::Licence screen evidence: 2 instrumentation tests passed by name'
# Independently seed, force-stop and verify a blocked position write.
bash crimson/ci/epub-pending-write.sh
mkdir -p crimson/screenshots
adb pull /sdcard/assignment08f-pdf.png crimson/screenshots/assignment08f-pdf.png
adb pull /sdcard/assignment08g-pdf-first.png crimson/screenshots/assignment08g-pdf-first.png
adb pull /sdcard/assignment08g-pdf-long.png crimson/screenshots/assignment08g-pdf-long.png
adb pull /sdcard/assignment08g-pdf-android.png crimson/screenshots/assignment08g-pdf-android.png
adb pull /sdcard/assignment08g-pdf-collapsed.png crimson/screenshots/assignment08g-pdf-collapsed.png || true
adb pull /sdcard/assignment07-shelf.png crimson/screenshots/assignment07-shelf.png
adb pull /sdcard/assignment07-detail.png crimson/screenshots/assignment07-detail.png
test -s crimson/screenshots/assignment07-shelf.png
test -s crimson/screenshots/assignment07-detail.png
# Verify the exact fixture rows in a new app process after a genuine force-stop.
echo '::notice::Force-stopping the app before metadata and cover verification'
adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e retainFixtureForRestart true -e class com.crimsonlibrary.app.LibraryJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/crimson-seed.log
grep -q 'OK (1 test)' /tmp/crimson-seed.log || { tail -100 /tmp/crimson-seed.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Fixture journey failed: /'; exit 1; }
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e verifyAfterForceStop true -e class com.crimsonlibrary.app.RestartVerificationTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee /tmp/crimson-restart.log || true
mkdir -p crimson/screenshots
# Export both frames even when the visual assertion fails, so CI preserves the evidence.
adb exec-out run-as com.crimsonlibrary.app cat cache/assignment07-restart-shelf.png > crimson/screenshots/assignment07-restart-shelf.png || rm -f crimson/screenshots/assignment07-restart-shelf.png
adb exec-out run-as com.crimsonlibrary.app cat cache/assignment07-restart-detail.png > crimson/screenshots/assignment07-restart-detail.png || rm -f crimson/screenshots/assignment07-restart-detail.png
grep -q 'OK (1 test)' /tmp/crimson-restart.log || { tail -100 /tmp/crimson-restart.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Post-force-stop verification failed: /'; exit 1; }
test -s crimson/screenshots/assignment07-restart-detail.png
bash crimson/ci/disable-emulator-network.sh
adb shell am instrument -w -r -e retainPdfForRestart true -e class 'com.crimsonlibrary.app.PdfJourneyTest#pdfPageJumpBookmarksAndProviderLoss' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/crimson-pdf-seed.log 2>&1
grep -q 'OK (1 test)' /tmp/crimson-pdf-seed.log || { tail -100 /tmp/crimson-pdf-seed.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::PDF seed failed: /'; exit 1; }
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e verifyPdfAfterStop true -e class com.crimsonlibrary.app.PdfRestartTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/crimson-pdf-restart.log 2>&1
grep -q 'OK (1 test)' /tmp/crimson-pdf-restart.log || { tail -100 /tmp/crimson-pdf-restart.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::PDF restart failed: /'; exit 1; }
adb pull /sdcard/assignment08g-pdf-restored.png crimson/screenshots/assignment08g-pdf-restored.png
echo '::notice::Offline PDF source loss and force-stop visible page verification passed'
echo '::notice::Post-force-stop metadata and cover verification passed'
adb shell am instrument -w -r -e retainReaderForRestart true -e class com.crimsonlibrary.app.EpubReaderJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/crimson-reader-seed.log
grep -q 'OK (1 test)' /tmp/crimson-reader-seed.log || { tail -100 /tmp/crimson-reader-seed.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB journey failed: /'; exit 1; }
adb pull /sdcard/assignment08-reader.png crimson/screenshots/assignment08-reader.png
test -s crimson/screenshots/assignment08-reader.png
for cycle in 1 2 3; do adb shell am force-stop com.crimsonlibrary.app; retain=true; if [ "$cycle" = 3 ]; then retain=false; fi; adb shell am instrument -w -r -e verifyReaderAfterStop true -e retainReaderForRestart "$retain" -e class com.crimsonlibrary.app.EpubRestartTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/crimson-reader-restart.log 2>&1; grep -q 'OK (1 test)' /tmp/crimson-reader-restart.log || { tail -100 /tmp/crimson-reader-restart.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB restart cycle failed: /'; exit 1; }; done
adb pull /sdcard/assignment08-restored.png crimson/screenshots/assignment08-restored.png
test -s crimson/screenshots/assignment08-restored.png
echo '::notice::Post-force-stop EPUB position and bookmark verification passed'
for phase in seed migrate verify; do if [ "$phase" != seed ]; then adb shell am force-stop com.crimsonlibrary.app; fi; if ! adb shell am instrument -w -r -e migrationPhase "$phase" -e class com.crimsonlibrary.app.LegacyMigrationRestartTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > "/tmp/crimson-migration-$phase.log" 2>&1; then tail -80 "/tmp/crimson-migration-$phase.log" | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Migration instrumentation failed: /'; exit 1; fi; cat "/tmp/crimson-migration-$phase.log"; grep -q 'OK (1 test)' "/tmp/crimson-migration-$phase.log" || { tail -80 "/tmp/crimson-migration-$phase.log" | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Migration assertion failed: /'; exit 1; }; done
echo '::notice::Pre-migration v4 database survived force-stop, migration, second force-stop and reopen'
# Collect package-manager evidence before and after reboot; never reinstall here.
echo '::notice::Reboot diagnostic: package state BEFORE reboot'
adb shell pm path com.crimsonlibrary.app | tee /tmp/crimson-package-before.log
adb shell dumpsys package com.crimsonlibrary.app | grep -E 'versionCode=|userId=|installed=|enabled=' | head -12 || true
adb shell svc wifi enable
adb reboot
adb wait-for-disconnect
adb wait-for-device
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
echo '::notice::Reboot diagnostic: package state AFTER reboot'
adb shell pm path com.crimsonlibrary.app | tee /tmp/crimson-package-after.log
# sys.boot_completed may precede user-unlock on API 29; do not race app launch against CE unlock.
user_unlocked=false
for attempt in $(seq 1 30); do
  if adb shell dumpsys user > /tmp/crimson-user-state.log 2>&1 && grep -q 'RUNNING_UNLOCKED' /tmp/crimson-user-state.log; then
    user_unlocked=true
    break
  fi
  sleep 1
done
adb shell cmd package resolve-activity --brief --user 0 -n com.crimsonlibrary.app/.MainActivity > /tmp/crimson-activity-resolve.log 2>&1 || true
adb shell getprop sys.boot_completed > /tmp/crimson-boot-completed.log 2>&1 || true
adb shell getprop init.svc.bootanim > /tmp/crimson-boot-animation.log 2>&1 || true
adb shell dumpsys package com.crimsonlibrary.app > /tmp/crimson-package-dump.log 2>&1 || true
if adb shell am start -W -n com.crimsonlibrary.app/.MainActivity > /tmp/crimson-reboot-start.log 2>&1; then
  echo 'am start returned success' > /tmp/crimson-reboot-start-status.log
else
  echo "am start exit code $?" > /tmp/crimson-reboot-start-status.log
fi
app_started=false
for attempt in $(seq 1 15); do
  if adb shell pidof com.crimsonlibrary.app > /tmp/crimson-app-pid.log 2>&1; then app_started=true; break; fi
  sleep 1
done
if [ "$app_started" != true ]; then
  { echo 'Package path before reboot:'; cat /tmp/crimson-package-before.log; echo 'Package path after reboot:'; cat /tmp/crimson-package-after.log; echo "User unlocked observed: $user_unlocked"; echo 'User state after reboot:'; cat /tmp/crimson-user-state.log; echo 'Resolve activity:'; cat /tmp/crimson-activity-resolve.log; echo 'Boot completed:'; cat /tmp/crimson-boot-completed.log; echo 'Boot animation:'; cat /tmp/crimson-boot-animation.log; echo 'App PID:'; cat /tmp/crimson-app-pid.log; echo 'Package state:'; grep -E 'MainActivity|versionCode=|userId=|installed=|enabled=' /tmp/crimson-package-dump.log | head -20; echo 'Activity launch:'; cat /tmp/crimson-reboot-start.log; cat /tmp/crimson-reboot-start-status.log; echo 'Runtime exceptions:'; adb logcat -d -s AndroidRuntime:E | grep -E -A 18 'FATAL EXCEPTION|Process: com.crimsonlibrary.app|Caused by:' | tail -45; echo 'Activity manager events:'; adb logcat -d -s ActivityManager:I ActivityTaskManager:I | grep -E -A 3 'com\.crimsonlibrary\.app|Unable to start|Killing .*crimson' | tail -24; } | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Empty-library reboot smoke failed: /'
  exit 1
fi
cat /tmp/crimson-app-pid.log
# Run isolated cover journeys on the same emulator after the broad suite.
# Its earlier fixtures/screenshots have already been verified and captured.
bash crimson/ci/disable-emulator-network.sh
for run in 1 2 3; do adb shell pm clear com.crimsonlibrary.app >/dev/null; adb shell am instrument -w -r -e class com.crimsonlibrary.app.LibraryJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/edited-cover-$run.log 2>&1 || true; grep -q 'OK (1 test)' /tmp/edited-cover-$run.log || { mkdir -p crimson/screenshots; adb pull /sdcard/assignment07-edit-failure.png crimson/screenshots/assignment07-edit-failure.png || true; tail -100 /tmp/edited-cover-$run.log | tail -c 11000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Edited-cover journey: /'; exit 1; }; echo "::notice::Offline edited-cover journey iteration $run passed"; done
