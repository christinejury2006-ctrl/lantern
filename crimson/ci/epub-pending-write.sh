#!/usr/bin/env bash
# Host-driven process death experiment. A seed instrumentation is deliberately killed;
# only the independently launched verification instrumentation can pass the experiment.
set -euo pipefail
out=crimson/pending-write-evidence
mkdir -p "$out"
seed_host_pid=''
cleanup() { if [[ -n "$seed_host_pid" ]]; then kill "$seed_host_pid" 2>/dev/null || true; fi; }
trap cleanup EXIT
fail() { echo "::error::$*"; adb devices -l || true; exit 1; }
adb install -r crimson/app/build/outputs/apk/debug/app-debug.apk
adb install -r crimson/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am force-stop com.crimsonlibrary.app
adb shell run-as com.crimsonlibrary.app rm -f files/pending-write-blocked.marker files/pending-write-completed.marker files/pending-write-stage.txt files/pending-write-seed-pid.txt
adb shell am instrument -w -r -e pendingWritePhase seed -e class 'com.crimsonlibrary.app.EpubPendingWriteDeathTest#seedBlockedWrite' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > "$out/seed.log" 2>&1 &
seed_host_pid=$!
ready=0
for attempt in $(seq 1 60); do
  # cat is an executable under run-as; shell builtins such as test are not portable there.
  if adb shell run-as com.crimsonlibrary.app cat files/pending-write-blocked.marker > "$out/blocked-marker.txt" 2>/dev/null; then ready=1; break; fi
  if ! kill -0 "$seed_host_pid" 2>/dev/null; then break; fi
  sleep 1
done
if [[ "$ready" != 1 ]]; then
  adb shell run-as com.crimsonlibrary.app cat files/pending-write-stage.txt > "$out/last-stage.txt" 2>&1 || true
  cat "$out/last-stage.txt" "$out/seed.log"
  fail 'Pending-write marker did not appear before timeout or seed termination.'
fi
seed_pid=$(adb shell run-as com.crimsonlibrary.app cat files/pending-write-seed-pid.txt | tr -d '\r\n')
[[ "$seed_pid" =~ ^[0-9]+$ ]] || fail 'Invalid seed process ID.'
seed_status=$(adb shell cat "/proc/$seed_pid/status" 2>/dev/null | tr -d '\r') || fail 'Cannot inspect seed target process at readiness.'
seed_state=$(grep '^State:' <<< "$seed_status" || true)
[[ -n "$seed_state" && "$seed_state" != *"Z (zombie)"* ]] || fail 'Seed target process is not alive at readiness.'
# Use ls instead of run-as test; absent and inaccessible must not be confused.
listing=$(adb shell run-as com.crimsonlibrary.app ls files | tr -d '\r') || fail 'Cannot inspect app files.'
if grep -Fxq 'pending-write-completed.marker' <<< "$listing"; then fail 'Blocked write completed before force-stop.'; fi
printf 'seed pid %s; blocked marker present; completed marker absent\n' "$seed_pid" | tee "$out/sequence.log"
adb shell am force-stop com.crimsonlibrary.app || fail 'ADB force-stop failed.'
# ActivityManager may return before the process disappears. A zombie has terminated,
# but remains visible to kill -0 until reaped; inspect its actual kernel state.
stopped=0
for attempt in $(seq 1 20); do
  state=$(adb shell cat "/proc/$seed_pid/status" 2>/dev/null | tr -d '\r' | grep '^State:' || true)
  printf 'post-force-stop process state: %s\n' "${state:-absent}" >> "$out/sequence.log"
  if [[ -z "$state" || "$state" == *'Z (zombie)'* ]]; then stopped=1; break; fi
  sleep 1
done
if [[ "$stopped" != 1 ]]; then
  cat "$out/sequence.log" "$out/seed.log"
  fail 'Force-stop did not terminate the seed target process within 20 seconds.'
fi
# Seed termination is expected and is not a passing instrumentation test.
timeout 30 tail --pid="$seed_host_pid" -f /dev/null || fail 'Seed instrumentation did not terminate after force-stop.'
wait "$seed_host_pid" || true
seed_host_pid=''
printf 'force-stop terminated seed pid %s; seed result intentionally not treated as a pass\n' "$seed_pid" | tee -a "$out/sequence.log"
adb shell am instrument -w -r -e pendingWritePhase verify -e class 'com.crimsonlibrary.app.EpubPendingWriteDeathTest#verifyAcknowledgedPositionAfterDeath' com.crimsonlibrary.app.test/androidx.test.runner.AndroidJUnitRunner > "$out/verify.log" 2>&1 || true
cat "$out/verify.log"
grep -q 'OK (1 test)' "$out/verify.log" || fail 'Fresh-process verification did not report OK (1 test).'
echo '::notice::Pending write interrupted by force-stop; new process verified acknowledged locator and revision.'
