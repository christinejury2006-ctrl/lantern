#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
bash crimson/ci/disable-emulator-network.sh
adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb install -r crimson/focus-fixture/build/outputs/apk/debug/focus-fixture-debug.apk
adb shell am instrument -w -r -e class 'com.crimsonlibrary.app.LibraryDatabaseTest#versionThirteenMigrationPreservesListeningAndAddsTrackIndex' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio-migration.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/audio-migration.log || { tail -100 /tmp/audio-migration.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Migration: /'; exit 1; }
adb shell am instrument -w -r -e retainBundle true -e class com.crimsonlibrary.app.AudioBundleJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio-bundle.log 2>&1 || true
grep -q 'OK (2 tests)' /tmp/audio-bundle.log || { tail -100 /tmp/audio-bundle.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Bundle: /'; exit 1; }
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.AudioBundleRestartTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio-bundle-restart.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/audio-bundle-restart.log || { tail -100 /tmp/audio-bundle-restart.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Bundle restart: /'; exit 1; }
echo '::notice::Grouped WAV, track sleep, migration and force-stop restoration passed'
adb shell am instrument -w -r -e class 'com.crimsonlibrary.app.AudioQueueTest#queuesSecondBookWithoutReplacingFirstAndSavesItsOwnPosition' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio-queue.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/audio-queue.log || { tail -100 /tmp/audio-queue.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Queue: /'; exit 1; }
echo '::notice::Two-book queue and independent progress passed'
adb shell am instrument -w -r -e externalFocusFixture true -e class 'com.crimsonlibrary.app.AudioQueueTest#competingAudioFocusPausesAndResumesOnlyAfterTransientLoss' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio-focus.log 2>&1 || true
grep -q 'OK (1 test)' /tmp/audio-focus.log || { tail -100 /tmp/audio-focus.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Audio focus: /'; exit 1; }
echo '::notice::Repeated transient and permanent competing audio focus passed'
queue_test() {
  adb shell am instrument -w -r -e queueRecovery true -e missingKind "${2:-track}" -e class "com.crimsonlibrary.app.AudioQueueRecoveryTest#$1" com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio-queue-recovery.log 2>&1 || true
  grep -q 'OK (1 test)' /tmp/audio-queue-recovery.log || { tail -100 /tmp/audio-queue-recovery.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Queue recovery: /'; exit 1; }
}
queue_test seed
adb shell am force-stop com.crimsonlibrary.app
queue_test verify
echo '::notice::Multi-book multi-track queue force-stop recovery passed'
# Kill the background app process through ActivityManager without force-stopping the
# package. run-as is confined by the app SELinux domain and cannot reliably signal
# its own process on current emulator images, even when the UID matches.
adb shell am start -W -n com.crimsonlibrary.app/.MainActivity >/dev/null
adb shell input keyevent KEYCODE_HOME
sleep 2
pid=$(adb shell pidof com.crimsonlibrary.app | tr -d '\r' | awk '{print $1}')
[[ "$pid" =~ ^[0-9]+$ ]] || { echo '::error::No background app process available for kill test'; exit 1; }
echo "::notice::Requesting ActivityManager to kill background app process $pid without force-stop"
adb shell am kill com.crimsonlibrary.app
killed=false
for attempt in {1..20}; do
  if [[ -z "$(adb shell pidof com.crimsonlibrary.app | tr -d '\r')" ]]; then killed=true; break; fi
  sleep 1
done
[[ "$killed" == true ]] || { echo '::error::ActivityManager did not terminate the background app process'; exit 1; }
queue_test verify
echo '::notice::Multi-book queue recovery after ActivityManager process kill passed'
# Reboot the emulator itself, then relaunch the app; do not claim automatic startup.
old_boot=$(adb shell cat /proc/sys/kernel/random/boot_id | tr -d '\r')
adb reboot
adb wait-for-device
timeout 240 bash -c 'until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" = 1 ]; do sleep 2; done'
new_boot=$(adb shell cat /proc/sys/kernel/random/boot_id | tr -d '\r')
test -n "$old_boot" && test "$old_boot" != "$new_boot" || { echo '::error::Emulator boot identity did not change'; exit 1; }
adb wait-for-device
bash crimson/ci/disable-emulator-network.sh
queue_test verify
echo '::notice::Paused multi-book queue restored on app relaunch after actual emulator reboot'
queue_test removeFirstOriginal
adb shell am force-stop com.crimsonlibrary.app
queue_test verifyMissing
echo '::notice::Missing queue book preserves valid entries and position'
queue_test seed
queue_test removeCurrentTrack
adb shell am force-stop com.crimsonlibrary.app
queue_test verifyCurrentMissing track
echo '::notice::Missing current track recovers paused without corrupting progress'
queue_test seed
queue_test removeCurrentBook
adb shell am force-stop com.crimsonlibrary.app
queue_test verifyCurrentMissing book
echo '::notice::Missing current book and its tracks recover paused without corrupting progress'
adb shell am instrument -w -r -e class com.crimsonlibrary.app.AudioChapterMalformedTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio-chapter-malformed.log 2>&1 || true
grep -q 'OK (2 tests)' /tmp/audio-chapter-malformed.log || { tail -80 /tmp/audio-chapter-malformed.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Malformed chapters: /'; exit 1; }
echo '::notice::Absent and malformed chapter metadata safely falls back'
for ext in mp3 m4b flac; do
  adb shell "run-as com.crimsonlibrary.app sh -c 'cat > cache/chaptered.$ext'" < "/tmp/crimson-audio/chaptered.$ext" || { echo "::error::Could not seed chaptered $ext"; exit 1; }
  adb shell am instrument -w -r -e chapterFixture "chaptered.$ext" -e class com.crimsonlibrary.app.AudioChapterJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/audio-chapters.log 2>&1 || true
  grep -q 'OK (1 test)' /tmp/audio-chapters.log || { tail -100 /tmp/audio-chapters.log | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Chapters: /'; exit 1; }
  echo "::notice::Chaptered $ext navigation and sleep boundary passed"
done
failed=0
for ext in mp3 m4a m4b aac flac ogg; do
  adb shell "run-as com.crimsonlibrary.app sh -c 'cat > cache/format.$ext'" < "/tmp/crimson-audio/format.$ext" || { echo "::error::Could not seed $ext"; failed=1; continue; }
  adb shell am instrument -w -r -e audioFixture "format.$ext" -e class com.crimsonlibrary.app.AudioFormatsTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > "/tmp/audio-$ext.log" 2>&1 || true
  if grep -q 'OK (1 test)' "/tmp/audio-$ext.log"; then echo "::notice::Generated $ext playback passed"; else
    tail -60 "/tmp/audio-$ext.log" | tail -c 3000 | sed ":a;N;\$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Playback $ext: /"
    failed=1
  fi
done
test "$failed" = 0
