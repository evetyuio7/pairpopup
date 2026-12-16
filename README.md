# Mini Milo

A small animated desk companion for Android 8.0 and later. Install one APK on two phones. The desk phone runs Toy and the main phone runs Bridge. Package `com.minimilo.app` is independent of the other apps in this repository.

## Install

1. Open [Build Mini Milo](https://github.com/evetyuio7/pairpopup/actions?query=branch%3Amini-milo), choose a successful run, and download **MiniMilo-APK** from Artifacts while signed in. Extract the ZIP and install **MiniMilo.apk** on both phones. The separate **Device-checks** artifact is only for automated tests.
2. Put both phones on the same Wi-Fi. On the REDMAGIC, choose **Bridge mode**, allow notifications, and grant **Notification access** to Mini Milo for tagged Muse replies. Check that the detected Muse package in Settings is the one you use. Only grant this access on the phone receiving the Muse notifications.
3. On the Arrows, choose **Toy mode**. Enter the 16 characters displayed on Bridge. Spacing and case are optional. Leave the IP blank for automatic discovery. If discovery fails, hold the face, choose **Pair or edit Bridge IP**, and enter the IPv4 address shown on Bridge. Leave the code blank to keep the saved pairing.
4. Once both phones show **Connected**, tap **Test bridge** on the REDMAGIC. The desk phone should speak and animate. Try a manual reply and then have Muse send a notification containing `[[MILOTOYV1]] Hey, your desk is calling!`. The tag is silent.
5. Tap the mic on Toy and grant microphone permission. Try “tell me a joke.” Double-tap the face and dictate something for Muse. If Muse opens a draft, review and send it there.

Both roles are remembered. To change the role, swipe right, left, up, down, then tap three times, all within five seconds. Do this on the face or Bridge status area. Changing roles or resetting the Bridge code clears the local pairing, mailbox and queue. Keep the code private. It disappears after the first authenticated exchange.

## Play

- Tap for a boop. Stroke the upper half of the face for a purr. Tilt, gently shake or turn the phone upside down. After two idle minutes Milo gets sleepy. Touch to wake. Optional **Wake on sound** measures loudness while the sleepy face is visible and discards the samples.
- Hold the face for settings. Hold the mic to type. Volume, vibration and voice availability also depend on the phone. Use **Test bridge** on Toy for a local voice and animation check.
- The mic answers greetings, compliments, jokes, singing, sleep and wake commands locally. Other phrases travel to Bridge if configured. **Use Toy offline** keeps them local. Double-tapping with a pairing bypasses the keyword matcher. In Toy settings, enable **Double-tap opens Muse on Bridge** to send a launch request instead.
- On supported phones Mini Milo uses the on-device recognizer. If unavailable it offers typing or the system recognizer with offline preference. The system service may use a network connection. Install an English offline speech model and TTS voice if available.
- Bridge can open the Muse share screen while visible. While in the background, it posts a tappable notification. It cannot force a chat app to submit a draft. If sharing is unsupported, copy the text under **From Toy** into Muse. Reply manually if Muse doesn't post a notification, Android redacts the content, or access is unavailable. Only the received part of a truncated message can be spoken.
- For single-phone use, Toy can receive tagged Muse notifications directly if Muse is installed and notification access is enabled there. Avoid enabling capture on both phones for the same conversation.

## Connection and privacy

The foreground service displays a pause action. Resume in Settings. Relaunch Mini Milo if the system stops the app. The local HTTP server listens only on the Wi-Fi IPv4 address, TCP 39271. The client uses Android network service discovery (`_minimilo._tcp.`) or an IPv4 literal on the same subnet. Guest Wi-Fi with client isolation can block both methods.

A random 16-character pairing secret authenticates and encrypts the payload with AES-GCM. Each HTTP exchange uses a fresh server challenge and separate directions. The code is never sent in the request. Transport batches contain one or two JSON objects with `type`, `id`, `text` and `ts`. Toy polls using `ping` or `user_text` and may acknowledge a previous reply. Bridge responds with `ack` and optionally the next `reply`. A launch request is an empty `user_text`. A durable SQLite queue retries until receipt is acknowledged. Receipt means the peer saved the message, not that Muse sent it or the user heard it.

Android notification access is broad. The listener filters by selected Muse package and the exact case-sensitive tag. It ignores group summaries and untagged text. It suppresses repeat text for 30 seconds, splits speech near 180 characters and processes replies in order. Treat tagged messages as audible to people nearby. Pairing data, pending messages and the Bridge inbox live in app-private storage with Android backup disabled. No analytics or cloud backend is bundled.

## Build and verify

The single app module uses Kotlin, Android platform APIs, minSdk 26, targetSdk 34, compileSdk 35, Java 17 and Gradle 8.9. The workflow installs the SDK, generates the Gradle wrapper and builds both APKs on pushes to `mini-milo`. Debug signing keys may change on fresh runners. If Android rejects a later update due to a signing mismatch, preserve anything important before reinstalling. Uninstalling erases local data.

For a local build with Android SDK 35 and Gradle 8.9 installed, run `gradle wrapper --gradle-version 8.9` followed by `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`.

CI runs the separate instrumentation APK on API 26 and 34 emulators. Checks cover tag filtering, MessagingStyle, deduplication, saved queues, gesture timing, animation states, an encrypted socket exchange, launch, role persistence and manual replies. Run the checks only on a fresh test install. Hardware sensors, local Wi-Fi discovery, real Muse delivery and audio quality still need a two-phone check.
