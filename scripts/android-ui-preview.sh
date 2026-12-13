#!/usr/bin/env bash
# Android UI preview: boots the emulator (software emulation when there is no KVM),
# installs the debug APK, launches the app and captures a screenshot + UI hierarchy.
#
# Usage: scripts/android-ui-preview.sh
# Env:   AVD (default: sdui), OUT (default: /tmp/opencode/ui-preview),
#        KEEP_EMULATOR=1 leaves a self-booted emulator running (default: kill it on exit)
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:-$HOME/.local/android-sdk}"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
AVD="${AVD:-sdui}"
OUT="${OUT:-/tmp/opencode/ui-preview}"
mkdir -p "$OUT"
REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"

device_booted() {
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]
}

# Only kill an emulator this script started; a pre-existing one belongs to the user.
EMULATOR_PID=""
cleanup() {
  if [ -n "$EMULATOR_PID" ] && [ "${KEEP_EMULATOR:-}" != "1" ]; then
    kill "$EMULATOR_PID" 2>/dev/null || true
    # Software emulation can ignore TERM for a while; escalate so no runaway
    # emulator keeps eating this (memory-constrained) host after the script ends.
    for _ in 1 2 3 4 5; do
      kill -0 "$EMULATOR_PID" 2>/dev/null || break
      sleep 2
    done
    kill -9 "$EMULATOR_PID" 2>/dev/null || true
  fi
}
trap cleanup EXIT

if ! device_booted; then
  echo "Booting emulator '$AVD' (this takes minutes without KVM)..."
  ACCEL_ARGS=()
  if [ ! -e /dev/kvm ]; then
    export ANDROID_I_WANT_MY_TCG=yes
    ACCEL_ARGS=(-accel off)
  fi
  # Modest resources: on hosts without KVM the emulator runs in TCG software
  # emulation, where 2+ GiB and many cores starve the host and get OOM-killed.
  # -no-window also avoids needing a display server over SSH.
  nohup emulator -avd "$AVD" -no-window -no-audio -no-boot-anim \
    -gpu swiftshader_indirect -memory 1536 -cores 2 -no-snapshot "${ACCEL_ARGS[@]}" \
    > "$OUT/emulator.log" 2>&1 &
  EMULATOR_PID=$!
  adb wait-for-device
  for _ in $(seq 1 120); do
    device_booted && break
    sleep 5
  done
fi
device_booted || { echo "Emulator did not boot, see $OUT/emulator.log"; exit 1; }

echo "Building and installing..."
(cd "$REPO_ROOT/client" && ./gradlew :app:assembleDebug -q)
APK=$(ls "$REPO_ROOT/client/app/build/outputs/apk/debug/"*.apk | head -1)
adb install -r "$APK" > /dev/null

# Grant the runtime permissions the app asks for at start, so no permission
# dialog covers the UI in the capture.
for permission in android.permission.CAMERA android.permission.ACCESS_FINE_LOCATION android.permission.BLUETOOTH_CONNECT android.permission.BLUETOOTH_SCAN; do
  adb shell pm grant nyx.sdui "$permission" 2>/dev/null || true
done

# Wake the device and dismiss the keyguard/launcher prompts that otherwise
# cover the app in the capture (notably the "Quickstep isn't responding" stall
# seen with software emulation).
adb shell input keyevent WAKEUP > /dev/null 2>&1 || true
adb shell wm dismiss-keyguard > /dev/null 2>&1 || true
adb shell input keyevent 82 > /dev/null 2>&1 || true

adb shell am force-stop nyx.sdui
adb shell am start -n nyx.sdui/.MainActivity > /dev/null
sleep 15

adb exec-out screencap -p > "$OUT/screen.png"
# The hierarchy dump occasionally fails on a still-settling window; retry a few times.
for attempt in 1 2 3 4 5; do
  if adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; then
    adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null && break
  fi
  sleep 5
done
test -s "$OUT/ui.xml" || { echo "UI hierarchy dump failed, see screenshot: $OUT/screen.png"; exit 1; }

echo "UI hierarchy: $OUT/ui.xml"
echo "Screenshot:   $OUT/screen.png"
echo
echo "Visible texts:"
grep -oE 'text="[^"]+"' "$OUT/ui.xml" | sed 's/text="//; s/"$//' | sed 's/^/  - /'
