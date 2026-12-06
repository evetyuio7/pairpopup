# PulseStack 1.1
Standalone notification shade, Android 12+. The PulseStack Shade launcher opens a normal Activity, without overlay or notification permissions; grant notification access to see live notifications. Enable the engine for the floating gesture handle. Original Android notifications remain intact except on explicit dismissal. Back, ×, bottom close button, and upward header/edge gestures close the shade.
The live media card uses Android media sessions, shows artwork, title, artist, playback position, supported controls and seek. No placeholder settings shortcuts; optional brightness slider only appears when permission is granted.
Optional lock-screen entry via the engine's persistent notification, subject to OS/OEM restrictions and user lock-screen notification settings. The real keyguard remains in control; no private notification contents or dismissal, media controls, or app actions while locked. The handle stays off the lock screen. Screen off closes the shade. No network access or saved notification content.
Build with Gradle 8.9, SDK 35, Java 17. Independent of PulseOS.

## 1.3
Notification taps send the original content PendingIntent with visible-activity launch options. The shade waits for an activity transition rather than immediately finishing; a canceled or non-launching destination offers an explicit app-launch fallback. New installs show message previews while unlocked by default; existing privacy preferences are preserved. The control card provides a direct media volume slider, native sound UI and system-managed Wi-Fi, mobile data and Bluetooth controls. Lock-screen entry remains opt-in, with no private content or device controls while locked; the unlock button uses Android authentication. No full-screen alarm permission or privileged connectivity workarounds.

## 1.4-glass preview
Caustic-inspired directional edge highlights and gradients for cards, tiles and shade handle. This is not backdrop refraction: the shade cannot sample another app's pixels. Notification privacy, grouping and actions unchanged. Original pulsestack branch untouched.

1.5: explicit Caustic theme file import, own-wallpaper AGSL card refraction on Android 13+, translucent shade and drag preview with wallpaper transition, optional generic app-name banners. Native notifications remain intact; no cross-app capture. Full notification UI opens on gesture release; preview does not display private notification content. Some settings and clock styling remain native/approximate. No history or message data exported.
