# Nova Island 1.1.0

A Dynamic Island-inspired Android overlay tuned for the Samsung Galaxy A04s (Android 14).

## Interface
- Compact black pill positioned at the top camera cutout area, not beneath the status bar.
- Narrow compact layout leaves the time and right-side status symbols clear; a tiny artwork thumbnail appears when media metadata is available.
- Tap the pill to expand; pull the pill down to expand; swipe up or tap to collapse.
- Expanded dark music panel with artwork, artist / album, transport controls and track progress.
- Small green privacy-style dot and a custom face-scan illustration as visual design accents.

## Live activities
- Media metadata and controls through Android active media sessions.
- Call-state display when the user grants Phone permission.
- Battery percentage is shown only while the phone is charging.
- Charging-time estimate appears when Android's BatteryManager returns one.
- Notification preview and inline text reply only when the original app exposes a compatible RemoteInput action.
- Connected AirPods / Beats pop-up when Android reports the Bluetooth connection and the user grants Nearby devices permission.
- Generic accessory battery level is displayed when Android broadcasts it. Separate left / right / charging-case percentages are displayed only if the earbud firmware or companion app shares those values. Android does not provide a universal public API for every AirPods case / bud battery detail.
  
## Biometrics
The face-scan mark is an illustration only. Android and Samsung keep lock-screen face and fingerprint authentication within their protected system UI; Nova Island cannot read or impersonate system unlock events. The Galaxy A04s has a fingerprint sensor, but third-party apps cannot turn it into an always-on unlock overlay.

## Permissions
- Display over other apps: required for the floating pill.
- Notification access: needed for media session access, notification preview and compatible quick replies.
- Nearby devices / Bluetooth Connect: optional, for connected accessory events and battery information.
- Phone: optional, for call-state detection.
- Foreground service: keeps the user-started overlay running.

Permissions are explained on the setup screen. No SMS, contacts, microphone, or location permission is requested.

## Build
GitHub Actions builds an Android 14-compatible debug APK using JDK 17 and Android SDK 35. The workflow verifies the APK signature, uploads the APK artifact, then attempts an Android 14 emulator install and launch check.

Package: `com.connor.novaisland`
Minimum Android: 8.0 / API 26
Target Android: 14 / API 34
