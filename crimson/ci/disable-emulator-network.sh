#!/usr/bin/env bash
set -euo pipefail
trap 'status=$?; echo "::error::Offline emulator network setup stopped at line ${LINENO}: ${BASH_COMMAND} (exit=${status})"; exit "$status"' ERR

adb wait-for-device
# adb root restarts adbd. Immediately after an emulator reboot the device can be
# reported as online before adbd has finished restarting, so retry the root/shell
# handshake instead of treating a transient offline response as a test failure.
rooted=false
uid=unavailable
for attempt in {1..20}; do
  if adb root >/dev/null 2>&1; then
    adb wait-for-device
    uid=$(adb shell id -u 2>/dev/null | tr -d '\r' || true)
    if [[ "$uid" == "0" ]]; then
      rooted=true
      break
    fi
  fi
  sleep 2
done
[[ "$rooted" == true ]] || { echo "::error::Could not obtain root on the test emulator after retrying adb reconnect (uid=$uid)"; exit 1; }

# Google APIs emulator images expose a validated host-backed Ethernet default route.
# Disabling Wi-Fi and mobile data alone does not make those emulators genuinely offline.
adb shell svc wifi disable
adb shell svc data disable
adb shell settings put global airplane_mode_on 1
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true >/dev/null
if adb shell ip link show eth0 >/dev/null 2>&1; then
  adb shell ip link set eth0 down
fi
# Disable any remaining interface that still owns a default route.
interfaces=$(adb shell ip route show default | tr -d '\r' | awk '{ for (i = 1; i <= NF; i++) if ($i == "dev") print $(i + 1) }' | sort -u)
while IFS= read -r iface; do
  [[ -n "$iface" ]] || continue
  adb shell ip link set "$iface" down
done <<< "$interfaces"
sleep 5
remaining=$(adb shell ip route show default | tr -d '\r')
[[ -z "$remaining" ]] || { echo "::error::Emulator still has a default route after offline setup: $remaining"; exit 1; }
echo "::notice::Emulator radios and Ethernet default route are disabled"
