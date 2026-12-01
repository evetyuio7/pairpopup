# PulseStack 1.0
Independent Android notification shade. Package com.pulsestack.app, Android 12+.
Grant display-over-apps, notification access, and notification posting. Start the engine, then drag down on the small top-side handle. Tap a stack to expand; swipe horizontally on an individual card to dismiss it. Clear group requires two taps. Swipe up on the header or tap Close to exit. The original Android shade is never intercepted or automatically cleared.
Notification text previews are opt-in; notification data remains in memory, no network permission, no notification history. Protected and ongoing notifications are excluded; excluded apps stay in the original notification shade. App actions use original content intents; inline reply and custom notification actions remain in the native shade.
The shade hides on lock, and the persistent foreground notification can stop the service. Optional boot start may be restricted by OEM.
MacroDroid/PulseOS: launch the separate PulseStack Shade launcher entry (com.pulsestack.app.OpenShade), or use an explicit activity intent to it. This opens the custom shade when unlocked and overlay permission is granted.
Brightness opens settings unless user explicitly grants modify-system-settings permission. Quick controls open Android settings rather than bypassing platform restrictions.
Build: Gradle 8.9, JDK 17, Android SDK 35. This app is a separate install from PairPulse/PulseOS.

Per-app rules: choose grouped, individual, or excluded from PulseStack for installed launcher apps and apps with current eligible notifications. Exclusions never cancel the original notifications.
