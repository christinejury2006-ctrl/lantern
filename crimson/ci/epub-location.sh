#!/usr/bin/env bash
set -euo pipefail
mkdir -p crimson/epub-evidence
adb wait-for-device
# The emulator runner image can expose a validated cellular route even after
# Wi-Fi/data toggles. Use the same root-level route shutdown as the other
# genuinely-offline acceptance journeys before launching any offline test.
bash crimson/ci/disable-emulator-network.sh
adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# Exercise the generated, passage-level fixture and persist an acknowledged position.
adb shell am force-stop com.crimsonlibrary.app
# Record the synthetic journey with animations enabled; this also exercises the
# normal Previous/Next transition. Other journeys retain reduced-motion coverage.
adb shell settings put global animator_duration_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global window_animation_scale 1
# /proc/uptime and elapsedRealtime use the same device clock. The start is
# sampled just before launching screenrecord, so frame offsets are approximate.
adb shell cat /proc/uptime | awk '{printf "%.0f\n", $1 * 1000}' > crimson/epub-evidence/recording-start-ms.txt
adb shell screenrecord --time-limit 120 /sdcard/crimson-reader-transition.mp4 > /dev/null 2>&1 &
record_pid=$!
adb shell am instrument -w -r -e animationEvidence true -e retainReaderForRestart true -e class com.crimsonlibrary.app.EpubReaderJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > crimson/epub-evidence/generated.log 2>&1 || true
adb shell 'pidof screenrecord | xargs -r kill -2' || true
wait "$record_pid" || true
adb pull /sdcard/crimson-reader-transition.mp4 crimson/epub-evidence/transition.mp4 || echo '::warning::Animation recording unavailable'
adb pull /sdcard/Android/data/com.crimsonlibrary.app/files/crimson-transition-marker.txt crimson/epub-evidence/transition-marker-ms.txt || echo '::warning::Transition time marker unavailable'
if test -s crimson/epub-evidence/transition.mp4; then
  echo "::notice::Animation-enabled synthetic reader video captured ($(wc -c < crimson/epub-evidence/transition.mp4) bytes)"
else
  echo '::warning::Animation-enabled synthetic reader video is empty or unavailable'
fi
adb shell settings put global animator_duration_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global window_animation_scale 0
# Preserve synthetic fixture screenshots even when a later journey assertion fails.
adb pull /sdcard/crimson-reader-page.png crimson/epub-evidence/page.png || true
adb pull /sdcard/crimson-reader-navigate.png crimson/epub-evidence/navigate.png || true
adb pull /sdcard/crimson-reader-chapters.png crimson/epub-evidence/chapters.png || true
adb pull /sdcard/crimson-reader-settings.png crimson/epub-evidence/settings.png || true
adb pull /sdcard/crimson-reader-scroll-failure.png crimson/epub-evidence/scroll-failure.png || true
grep -q 'OK (1 test)' crimson/epub-evidence/generated.log || { tail -100 crimson/epub-evidence/generated.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Generated EPUB journey: /'; exit 1; }
test -s crimson/epub-evidence/chapters.png
test -s crimson/epub-evidence/settings.png
# Stress a large chapter, large decoded illustration and 120-item spine offline.
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.HeavyEpubJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > crimson/epub-evidence/heavy-book.log 2>&1 || true
grep -q 'OK (1 test)' crimson/epub-evidence/heavy-book.log || { tail -120 crimson/epub-evidence/heavy-book.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Heavy EPUB journey: /'; exit 1; }
echo '::notice::Large EPUB chapter, illustration and 120-item spine journey passed'
for attempt in 1 2 3; do
  adb shell am force-stop com.crimsonlibrary.app
  adb shell am instrument -w -r -e verifyReaderAfterStop true -e retainReaderForRestart true -e class com.crimsonlibrary.app.EpubRestartTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > crimson/epub-evidence/restart-$attempt.log 2>&1 || true
  grep -q 'OK (1 test)' crimson/epub-evidence/restart-$attempt.log || { tail -100 crimson/epub-evidence/restart-$attempt.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Visible-passage restart '"$attempt"': /'; exit 1; }
  echo "::notice::Generated EPUB visible-passage restart iteration $attempt passed"
done
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.EpubReliabilityTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > crimson/epub-evidence/reliability.log 2>&1 || true
echo '::notice::Reliability instrumentation finished; checking the result'
grep -q 'OK (4 tests)' crimson/epub-evidence/reliability.log || { tail -100 crimson/epub-evidence/reliability.log | tail -c 12000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB reliability: /'; exit 1; }
echo '::notice::EPUB reliability tests passed'
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.EpubIdentityRotationTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > crimson/epub-evidence/identity-rotation.log 2>&1 || true
grep -q 'OK (3 tests)' crimson/epub-evidence/identity-rotation.log || { tail -100 crimson/epub-evidence/identity-rotation.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB identity\/rotation: /'; exit 1; }
echo '::notice::EPUB identity and orientation tests passed'
adb shell am force-stop com.crimsonlibrary.app
adb shell am instrument -w -r -e class com.crimsonlibrary.app.EpubRestoreQualityTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > crimson/epub-evidence/restore-quality.log 2>&1 || true
grep -q 'OK (1 test)' crimson/epub-evidence/restore-quality.log || { tail -100 crimson/epub-evidence/restore-quality.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Restore quality: /'; exit 1; }
echo '::notice::Restore quality regression passed'
# The same host-driven two-process experiment also runs in foundation.
bash crimson/ci/epub-pending-write.sh
for attempt in 1 2 3 4 5 6 7 8; do
  adb shell am force-stop com.crimsonlibrary.app
  adb shell am instrument -w -r -e class com.crimsonlibrary.app.RealEpubJourneyTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > crimson/epub-evidence/location-$attempt.log 2>&1 || true
  grep -q 'OK (1 test)' crimson/epub-evidence/location-$attempt.log || { tail -100 crimson/epub-evidence/location-$attempt.log | tail -c 3500 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::EPUB location: /'; exit 1; }
  echo "::notice::Real EPUB location navigation iteration $attempt passed"
done
# Adaptive layouts and accessibility semantics: the reader must stay operable in a
# small window at 1.5x fonts and expose the semantics TalkBack needs. The test restores
# the device geometry and font scale itself; real TalkBack behaviour needs a device.
adb shell am force-stop com.crimsonlibrary.app
adb shell wm size reset || true
adb shell wm density reset || true
adb shell settings put system font_scale 1.0
adb shell am instrument -w -r -e class com.crimsonlibrary.app.AdaptiveLayoutAndSemanticsTest com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > crimson/epub-evidence/adaptive.log 2>&1 || true
grep -q 'OK (3 tests)' crimson/epub-evidence/adaptive.log || { tail -120 crimson/epub-evidence/adaptive.log | tail -c 10000 | sed ':a;N;$!ba;s/%/%25/g;s/\r/%0D/g;s/\n/%0A/g;s/^/::error::Adaptive layout and semantics: /'; exit 1; }
echo '::notice::Small-screen/large-font reader and accessibility semantics passed'
adb shell am force-stop com.crimsonlibrary.app
adb shell wm size reset || true
adb shell wm density reset || true
adb pull /sdcard/adaptive-smallfont.png crimson/epub-evidence/adaptive-smallfont.png || true
if test -s crimson/epub-evidence/adaptive-smallfont.png; then
  python3 crimson/ci/emit-evidence.py --max-width 360 --quality 50 crimson/epub-evidence/adaptive-smallfont.png || true
fi
