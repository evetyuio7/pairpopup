# HandleHunt 1.0

An Android Kotlin/Jetpack Compose public username checker for checking your own handles or accounts you have permission to check. No backend, API keys, account login, analytics, ads, background scans, or saved search history. One handle per search. It sends ordinary HTTPS GETs directly to the selected public websites, with no account cookies or challenge bypass. Results include only site name, candidate URL, status and short reason. The sites and browser may log requests independently; other people with the same username are not necessarily the same person. A Found response is not identity verification or proof of ownership. Respect platform rules; don't use this to track or harass others.

## Build
JDK 17, Android SDK 35 (target 34, min 26), Gradle 8.9 wrapper.
Run `./gradlew assembleDebug testDebugUnitTest` (Windows: `gradlew.bat assembleDebug testDebugUnitTest`). APK: app/build/outputs/apk/debug/app-debug.apk. GitHub Actions builds and uploads HandleHunt-APK on every push. Debug signing is for testing, not a permanent release identity.

## Adding a site
Edit app/src/main/assets/sites.json. Add an object with unique name, a fixed HTTPS profile URL with exactly one {username} in its path or query, check ("status_code" or "message"), and errorMsg (null for status_code, a known missing-page phrase for message). For example:

```json
{"name":"Example","url":"https://example.com/u/{username}","check":"message","errorMsg":"No such user"}
```

Use a real profile page, not search or registration endpoints. The catalog has 100 candidate patterns; individual patterns and missing-page markers may change and have not been exhaustively live-tested. Verify results in your browser. For message rules, an otherwise successful page lacking the error marker is a tentative match unless ambiguous. 404/410 are Not found; other errors (including 403, 429, 5xx), bot challenges, generic redirect targets, uncertain JS-only social pages and timeouts are Couldn't verify. Telegram's generic contact invitation is inconclusive. No CAPTCHA solving, proxy rotation, credential use, retries against blocks or hidden account access. Wikipedia user pages don't represent all registered users. Mastodon checks are instance-specific. Bluesky pattern is limited to bsky.social handles. Some valid usernames may not be valid on all sites. HTTPS only, ten concurrent checks maximum, ten seconds per active request, 1 MiB response inspection. Cancel cancels active HTTP calls and retains partial results in memory. Found rows are in completion order, followed by other rows when Show all is enabled. Long press to copy, Open to use your browser, Share to explicitly export found links.

## Tests
Local JVM tests exercise encoding, blocked responses, errors, message matching, redirect and ambiguous-shell handling; CI validates the catalog. No actual profile searches in tests.
