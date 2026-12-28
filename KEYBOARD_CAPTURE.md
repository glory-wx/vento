# External keyboard shortcut capture

Developed and device-tested on tag v10 (f93f996), then ported to the upstream master branch for this pull request.

## Usage

On Android 36.1 and newer, use the single **Disable phone system keyboard
shortcuts** switch in Vento settings. No accessibility service is required.
Native capture applies to the focused session window and ends when leaving it.
Android reserves some keys and shortcuts; long-press Escape to escape capture.
The public API is detected at runtime to retain the v10 Android build toolchain.

For older systems, the optional accessibility fallback is available:

1. Install app-debug.apk from the App job in the ci Actions workflow. It can coexist with the official release.
2. Open Vento settings > Capture system keyboard shortcuts.
3. Enable the Vento service in Android Accessibility settings and return to the remote session.
4. Disable the service in Accessibility settings to stop capture.

Only a focused remote desktop or its external-display input controller receives external keyboard events. Other apps, dialogs, the soft keyboard, lock screen and picture-in-picture are excluded. Phone Back, Home, Recents, volume and power controls remain available. Screen contents are not requested or read. Keys are not logged. No root or global setting changes are required.

Android may require Allow restricted settings in the app information menu before enabling a sideloaded accessibility service. Another key-filtering accessibility service may conflict. Manufacturer shortcuts intercepted before accessibility filtering cannot be guaranteed to work, including some MIUI/HyperOS shortcuts.

## Device validation

- Compare Alt+Tab, Win+E, Win+D, Ctrl+Esc and ordinary typing before and after enabling capture.
- Test held keys, repeat and modifier release; confirm events reach Windows once.
- Hold Ctrl/Alt/Win while changing apps, opening a dialog, locking or disconnecting. Confirm no stuck remote modifiers and normal local typing.
- Test external-display sessions and the phone input controller.
- Confirm navigation, volume and the soft keyboard work. Disable the service and verify system shortcuts return.
- Record phone model, OS version and combinations still consumed by the ROM.

## Build

The existing ci workflow builds the app with the Android toolchain on a GitHub Linux runner. It builds a debug APK with the repository fixed debug key. No local SDK/NDK installation is needed. The APK cannot replace an official release signed by the original author.
