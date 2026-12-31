# Visual checks (Android + iOS)

How to preview and verify the client UI without a human looking at the screen.
For the browser-based projects the T3 preview tools are used; for the native
client the equivalents are the Android emulator and the iOS Simulator.

## Server pages without an emulator (offscreen previews)

`scripts/preview-ui.py` starts a fresh server distribution, logs in, fetches
the real page JSON for every demo page (plus key state variants) and renders
deterministic screenshots for phone (`390x1600`) and desktop (`1280x1000`)
through `PagePreviewScreenshotTest`:

```bash
cd server && ./gradlew installDist
cd .. && python3 scripts/preview-ui.py --label after --sizes 390x1600,1280x1000
# page JSON: /tmp/opencode/ui-preview/after/pages
# screenshots: /tmp/opencode/ui-preview/after/screens
```

Use different `--label`s (`before`, `after`) to compare visual changes; pass
`--base http://127.0.0.1:PORT` to reuse a running server, or `--only name1,name2`
to render a subset. The test itself is skipped unless `SDUI_PREVIEW_INPUT` is set.

## Android

### On this host (Linux, no KVM)

This machine has no `/dev/kvm`, so the emulator runs in software emulation
(TCG). Measured here: boot takes ~2-3 minutes (187 s in the emulator log),
the debug APK installs and `MainActivity` launches, but the TCG emulator is
unstable on this host - it was killed (exit 137) during longer sessions and
the launcher itself occasionally stalls ("Quickstep isn't responding"). Treat
emulator captures from this host as best-effort smoke checks; the script below
grants the runtime permissions up front so no dialog covers the UI. For
reliable interactive emulator work use a machine with KVM.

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

### Instrumented UI tests (app/src/androidTest)

The Compose UI smoke tests in `client/app/src/androidTest` launch `MainActivity`
on a real Android runtime:

```bash
cd client
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
./gradlew :app:connectedDebugAndroidTest          # device or emulator
```

Without a device - and without KVM - [apksim](https://github.com/aglose/apksim)
runs the same test APKs headless as one process:

```bash
apksim --instrument app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk \
  app/build/outputs/apk/debug/sdui-*-debug.apk
```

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
- The emulator flow above: boot, install, launch and capture on a real
  Android runtime (API 36 image). On this host it is a smoke check only (see
  the TCG note); on a KVM machine it is the full end-to-end UI check.
