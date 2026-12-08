#!/usr/bin/env bash
set -euo pipefail

adb wait-for-device
# Google APIs emulator images expose a validated host-backed Ethernet default route.
# Disabling Wi-Fi and mobile data alone does not make those emulators genuinely offline.
adb root >/dev/null
adb wait-for-device
uid=$(adb shell id -u | tr -d '\r')
[[ "$uid" == "0" ]] || { echo "::error::Could not obtain root on the test emulator to disable its Ethernet route (uid=$uid)"; exit 1; }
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
