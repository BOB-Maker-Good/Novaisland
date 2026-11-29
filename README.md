# Nova Island 1.2.0

A Dynamic Island-inspired Android overlay refined for the Samsung Galaxy A04s on Android 14.

## Camera pill behaviour
- A narrow, pure-black capsule is aligned with the top selfie-camera cutout.
- In the idle state it is deliberately empty: no face-scan graphic, permanent green dot, or stale album thumbnail.
- Album artwork and a compact track title / waveform appear only while an Android media session reports active playback.
- Stopped Spotify playback notifications are ignored so a closed/stopped Spotify player does not leave stale cover art or a Spotify alert in the island.
- Tap the capsule or pull it down to expand; swipe up or tap again to collapse.
- Expanded player shows artwork, artist, album, previous / play-pause / next controls and progress.

## Live activities
- Active media session metadata and controls.
- Call-state display and elapsed time when Phone permission is granted.
- Phone battery is displayed only while charging; a charge-time estimate appears only when Android provides one.
- Notification previews and quick reply only when the original app exposes a compatible RemoteInput action.
- AirPods / Beats connection pop-up when Android reports a supported Bluetooth connection and Nearby devices access is allowed.
- Separate left / right / case levels appear only when the accessory or its companion app shares those values. Android does not expose every AirPods case level through a universal public API.

## Biometrics
No fake face ID or fingerprint overlay is shown. Android and Samsung keep real biometric authentication inside their protected system UI.

## Permissions
- Display over other apps: required for the floating pill.
- Notification access: media session access, notification previews and supported quick replies.
- Nearby devices / Bluetooth Connect: optional accessory detection.
- Phone: optional call-state detection.
- Foreground service: keeps a user-started overlay active.

No SMS, contacts, microphone or location permission is requested.

## Build
GitHub Actions builds an Android 14-compatible debug APK using JDK 17 and Android SDK 35, verifies the signature and uploads the APK before attempting an Android 14 emulator install / launch check.

Package: `com.connor.novaisland`
Minimum Android: 8.0 / API 26
Target Android: 14 / API 34
