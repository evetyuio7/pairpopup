# Milo Call 2.0
Independent Kotlin Android app. No Gmail, OAuth, account or server. No INTERNET permission. Install APK, open Milo Call, grant Android notification access, select Muse (or the actual app posting Milo replies), enable notifications. Android may require confirmation of restricted settings on sideloaded apps; follow the system permission flow. If permission cannot be granted, the app cannot monitor notifications.
## Protocol
Milo sends two separate notifications in order:
1. [[MILO_CALL_V1]] (optional short title after marker)
2. [[MILO_CONTENT_V1]] followed by reminder text within 60 seconds.
Markers must begin a notification's title or main/expanded text (leading whitespace allowed). Only the explicitly selected package is inspected. Group summaries and secret notifications ignored. One pending pair at a time; duplicate notification callbacks suppressed, exact event identifiers hashed and persisted. A missing content notification produces a generic reminder after 60 seconds, subject to Android scheduling. Content may be truncated by the source. No old notification replay. Notifications posted by other apps and ordinary replies are ignored. No notification cancellation or modification.
## Quiet hours
Asia/Tokyo weekdays 08:00–16:00, 18:00–19:30, Friday 17:00–18:00, every day 22:00–07:00. Both trigger and delivery times must allow ringing, including a 30-second margin before quiet hours. Decline silences until device-local midnight; cancel early in dashboard. Existing Android Do Not Disturb and channel settings respected. No full-screen activity in quiet hours. Source app's own notifications remain controlled by its settings.
## Setup
Grant notification access and choose source. Enable posting notifications. Optional full-screen reminders only when Android permits, otherwise normal high-priority notification. Authentication is required for private reminder content. Local test and non-ringing preview included.
V1 Gmail polling removed; old work canceled on first dashboard opening. No old Gmail account is used. Existing local data remains in private database. Debug signing may differ between builds; back up any needed information manually before uninstall/reinstall if Android refuses upgrade. Build uses Java 17 and Gradle 8.9; CI generates wrapper, runs unit tests and emulator startup smoke test.
