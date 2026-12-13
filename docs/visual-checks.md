# Visual checks (Android + iOS)

How to preview and verify the client UI without a human looking at the screen.
For the browser-based projects the T3 preview tools are used; for the native
client the equivalents are the Android emulator and the iOS Simulator.

## Android

### On this host (Linux, no KVM)

This machine has no `/dev/kvm`, so the emulator runs in software emulation
(TCG). It works but is slow: ~3-5 minutes to boot and several seconds per UI
interaction. Everything below is still usable for checks.

Prerequisites (already installed here, in `~/.local/android-sdk`):

```bash
sdkmanager "emulator" "platform-tools" "system-images;android-36;default;x86_64"
echo no | avdmanager create avd -n sdui -k "system-images;android-36;default;x86_64" --device "pixel_5"
```

Run the preview:

```bash
scripts/android-ui-preview.sh
# writes /tmp/opencode/ui-preview/ui.xml (accessibility tree) and screen.png
```

It boots the AVD `sdui` if needed, builds and installs the debug APK, opens
`MainActivity`, then dumps the UI hierarchy and a screenshot.

### Driving a flow by hand

The UI hierarchy dump gives text and bounds for every element, so flows can be
driven without seeing the screen:

```bash
adb shell am start -n nyx.sdui/.MainActivity
adb shell input text "https://sdui-zeta.vercel.app"   # server URL field
adb shell input tap <x> <y>                            # bounds from ui.xml
adb shell uiautomator dump /sdcard/ui.xml && adb shell cat /sdcard/ui.xml
adb exec-out screencap -p > /tmp/opencode/screen.png
```

### On a machine with KVM

Same commands; the emulator boots in well under a minute and interactions are
instant.

## iOS

The iOS Simulator only runs on macOS with Xcode installed, so it cannot run on
this Linux host. On a Mac:

1. Open the generated framework project: build the shared framework with
   `./gradlew :shared:linkDebugFrameworkIosSimulatorArm64` in `client/`.
2. In Xcode, create (or open) a small SwiftUI app that embeds
   `MainViewController()` from the `shared` framework
   (`import shared`; wrap it with `UIViewControllerRepresentable`).
3. Boot a simulator and run:
   ```bash
   xcrun simctl boot "iPhone 16"
   xcrun simctl io booted screenshot /tmp/screen.png
   ```
4. `xcrun simctl io booted recordVideo` records a clip if you need motion.

## What is verified automatically

- `client/:app:testDebugUnitTest` - JVM + Robolectric Compose UI tests
  (renderer, signature pad, server selection, settings, image caching)
- `client/:shared:desktopTest` - common multiplatform tests
- This document's emulator flow - end-to-end rendering on a real Android
  runtime (API 36 image)
