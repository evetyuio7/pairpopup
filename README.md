# Milo Call 1.0
Single-module Kotlin Android app, minSdk 26, targetSdk 35. Package com.milocall.app. Independent branch; no changes to PulseOS or PulseStack.
## First-time setup
1. Download the APK artifact, install, open Milo Call. The preview works without Gmail or notifications.
2. In Google Cloud Console create or select a project, enable Gmail API, configure the OAuth consent screen and test user access if applicable. Create an Android OAuth client with package com.milocall.app and the SHA-1 shown inside the app (also in CI artifact). The app uses Google Identity AuthorizationClient and gmail.readonly; no client secret or API key in APK. Gmail read-only is a restricted scope; Google may restrict or require verification. Use only an account you are authorized to access; no circumventing account restrictions.
3. Connect Gmail, grant notification permission, and use Check now. Email yourself subject [[MILO_CALL_V1]] Test reminder, plain text body. Gmail searches unread mail and rechecks the literal marker locally. Messages remain unread; local DB IDs prevent repeated delivery. Optional sender filter can narrow the trigger.
4. Optional full-screen reminder switch and Android special access. This is a reminder, not a real phone call or alarm clock; Android can decline full-screen entry. Ordinary notification with Answer/Decline remains available. No telecom APIs, no lock-screen authentication bypass. Private content visible after unlocking. System DND/channel settings apply.
5. Optional battery settings for reliable WorkManager scheduling. No exact-alarm permission needed.
## Behavior
- Periodic WorkManager 15 min, subject to OS scheduling; manual check.
- Tokyo quiet hours: weekdays 08:00–16:00, 18:00–19:30, Friday 17:00–18:00. Assumption: overnight 22:00–07:00 silent every day.
- Decline suppresses newly received triggers until device-local midnight; cancel early available. Silenced messages are recorded as handled without saving body. Existing notifications remain.
- At most one ringing alert at a time; additional simultaneous reminders are silent. Notification sound/vibration governed by channel and device settings. Insistent notification has a 30-second system timeout; missed notification restored by delayed WorkManager or live app timer, which can run later than 30 seconds under OS restrictions.
- Answer stops alert, displays title and plain-text body. Configurable HTTPS chat URL. No voice conversation. Local test and non-ringing preview.
- No backend, analytics, or email sending. Local private SQLite history and preferences; Android backup disabled. Google manages access tokens; disconnect stops polling locally (revoke access from Google account separately).
## Build
CI uses JDK 17, SDK 35, Gradle 8.9, generates standard wrapper and runs ./gradlew assembleDebug. Source archive contains wrapper. Debug signing certificate changes if CI runner uses a new key; the signing fingerprint must match Google Cloud OAuth client, and an update may need uninstall/reinstall if signatures differ. For future releases use your own persistent signing key, never commit private keys.
