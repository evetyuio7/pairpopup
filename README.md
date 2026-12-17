# Mini Milo

A small animated desk companion for Android 8.0 and later. Use Gmail Milo on one phone or install the same APK on two phones for Toy and Bridge. Package `com.minimilo.app` is independent of the other apps in this repository.

## Gmail Milo on one phone

1. Install the debug APK on the REDMAGIC. Choose **Gmail Milo** on first launch. To change modes later, swipe right, left, up, down and tap three times within five seconds. Switching clears pairing and pending local messages. The Gmail account stays saved until you remove it in Gmail Milo settings or uninstall.
2. This build uses Gmail SMTP over TLS on port 465. Use a separate [Google app password](https://support.google.com/accounts/answer/185833) if your account supports it. Google requires 2-Step Verification and some accounts do not offer app passwords. Enter your address and the 16-character app password only in the app. Never enter your regular password. **Save and enable auto-send** stores both encrypted with an Android Keystore AES-GCM key. The account is checked when you send. **Remove saved account** deletes the encrypted record and key. Revoke the app password in your Google account when you stop using it.
3. Open **Notification access** and allow Mini Milo if you want spoken replies. Select Muse if automatic detection misses it. Make sure Muse or Gmail notifications include message previews. No accessibility service, pairing, sharing or Muse launch is used for Gmail Milo.
4. **Send test email** sends one real message to milo4545@muse.ai. Return to the face, tap the mic or double-tap Milo and grant microphone permission. Each final dictation is emailed immediately, including greetings. Hold the mic to type, or hold the face to reopen settings.
5. The subject starts with `[Mini Milo] ` followed by the first 40 Unicode characters of your message. The plain-text body uses the same prefix and all the text. “sent to Milo” means Gmail accepted the message. If delivery is uncertain, check Sent before retrying. There is no automatic resend.
6. A selected Muse notification containing `[[MILOTOYV1]]` takes priority. Gmail previews are a fallback when the sender field shows the Milo address. A display name alone, hidden text or grouped summaries can prevent capture. The app reads no inbox. Replies are spoken at pitch 1.3 when sound is on. After three minutes without a reply, Milo looks sad and displays “Milo is thinking, check chat”. A late reply still plays.

## Install Toy and Bridge

1. Open [Build Mini Milo](https://github.com/evetyuio7/pairpopup/actions?query=branch%3Amini-milo), choose a successful run, and download **MiniMilo-APK** from Artifacts while signed in. Extract the ZIP and install **MiniMilo.apk** on both phones. The separate **Device-checks** artifact is only for automated tests.
2. Put both phones on the same Wi-Fi. On the REDMAGIC, choose **Bridge mode**, allow notifications, and grant **Notification access** to Mini Milo for tagged Muse replies. Check that the detected Muse package in Settings is the one you use. Only grant this access on the phone receiving the Muse notifications.
3. On the Arrows, choose **Toy mode**. Enter the 16 characters displayed on Bridge. Spacing and case are optional. Leave the IP blank for automatic discovery. If discovery fails, hold the face, choose **Pair or edit Bridge IP**, and enter the IPv4 address shown on Bridge. Leave the code blank to keep the saved pairing.
4. Once both phones show **Connected**, tap **Test bridge** on the REDMAGIC. The desk phone should speak and animate. Try a manual reply and then have Muse send a notification containing `[[MILOTOYV1]] Hey, your desk is calling!`. The tag is silent.
5. Tap the mic on Toy and grant microphone permission. Try “tell me a joke.” Double-tap the face and dictate something for Muse. Enable auto-send below, or review and send the draft manually.

Your mode is remembered. To change the role, swipe right, left, up, down, then tap three times, all within five seconds. Do this on the face or Bridge status area. Changing roles or resetting the Bridge code clears the local pairing, mailbox and queue. Keep the code private. It disappears after the first authenticated exchange.

## Enable auto-send on the REDMAGIC Bridge only

If Toy is already working, keep its installed version. The Bridge auto-send changes only need to be installed on Bridge. A new GitHub debug build may use a different signing certificate. If Android rejects the update, save any messages you need before removing the old Bridge app. Reinstalling clears Bridge history, permissions and pairing. After a fresh install, select Bridge, grant notification access again and enter its new code on Toy under **Pair or edit Bridge IP**.

1. In Bridge settings, verify **Choose Muse app** and leave **Open Muse when Bridge is visible** on. On the Bridge status screen, swipe right, left, up, down, then tap three times within five seconds. Tap **Settings** in the role panel. The extra controls appear only here.
2. **Auto-send** and **Home after sending** default to on. Tap **Open accessibility settings**. Choose **Installed apps → Mini Milo · Muse auto-send** and review the disclosure. Android accessibility can read screen contents and act on your behalf. Enable it only if you trust this build and want incoming Toy messages to be sent without a tap. Never grant this on Toy.
3. If Android 13 or later blocks the toggle as a restricted setting for a sideloaded app, first try the toggle once. For a device you manage, open **Settings → Apps → Mini Milo → ⋮ → Allow restricted settings**, authenticate if asked, and return to Accessibility to enable it. Menu names vary. Respect device supervision and administrator restrictions. If access is unavailable, manual sending still works. See [Android Help](https://support.google.com/android/answer/12623953).
4. Return to the Bridge status screen. Check for **Auto-send: on · accessibility: granted**. Start with the phone unlocked and Bridge visible. For dictation, leave Toy’s **Double-tap opens Muse on Bridge** switch off.

### How it behaves

Only a fresh Toy share to the resolved, selected Muse package can start a send. An eligible automatic share carries exactly one `[Mini Milo] ` prefix. Empty launch requests, old inbox items, notification taps and manual shares stay manual. With auto-send off or the service disconnected the original sharing behavior is preserved.

Bridge scans the active Muse composer every 500 ms for up to 10 seconds after opening a fresh share. A visible editable field must contain the literal, case-sensitive marker `[Mini Milo]` anywhere. **An edited or older draft that still contains the marker can be sent.** Clear any old tagged drafts first. The full-text comparison is diagnostic only.

The service prefers a Send label or content description, including a label inside a clickable parent. For an icon-only button it looks at the lower-right of the composer, including directly below the field. Layout alone cannot prove what an unlabelled icon does. Test with a harmless message. Missing, disabled or ambiguous controls get another scan. Dialogs, a locked screen and switching away from Muse stop the attempt. There is at most one click per share, even if Android reports a failed click.

### Reading the Bridge log

On the REDMAGIC, look under **Auto-send log** on the main Bridge status screen. **Show all events** expands the recent entries. **Copy auto-send log** copies diagnostics without the draft or the node dump. A toast explains each stopped attempt. A repeated waiting condition is logged once and the last reason appears at the 10-second timeout.

- **Armed=no** explains why the share stayed manual. Check for **Service connected** separately from accessibility permission. Start a fresh dictation with Bridge visible.
- **Composer found=yes · text=yes · exact=no · marker=yes** is allowed. A missing marker or empty field keeps scanning.
- **Send found** and **clickable** describe the control. **bottom-right** identifies the icon fallback.
- **Click result=true** means Android accepted the action. Confirm delivery in Muse. For **Click result=false**, check the draft and send manually if needed.

About 800 ms after an accepted click, **Home after sending** requests Android Home once if the same Muse composer is still foreground and cleared. A new draft or a different window cancels Home. For two minutes after that action, a fresh Toy message can reopen Muse from the unlocked Home screen if Android permits it. Otherwise the normal Bridge notification or inbox is available. Open Bridge again to start a new hands-free session. Disable **Home after sending** to stay in Muse. A visible chat may suppress reply notifications.

**Diagnostics** keeps 20 events in memory. For a failed match, open the secret panel, tap **Dump Muse node tree**, switch to the existing Muse composer within ten seconds, then return to the panel. The dump is read-only, records visible node classes, safe control labels, bounds and flags, and redacts drafts and other private text. It counts as one event. Logs clear on process exit or leaving Bridge.

### Two-phone acceptance checks

1. Paste a reply in Bridge and tap **Send reply**. Toy should speak it once.
2. Double-tap Toy and say “can you hear me”. Check that Muse opens with `[Mini Milo] can you hear me`, sends once within about two seconds of the composer loading and returns to Home. Have Muse post a `[[MILOTOYV1]]` reply. Toy should speak it without a tap on REDMAGIC.
3. Run the automated composer check. Removing the marker must prevent the click. Wrapping the marked draft in extra text must allow exactly one click. Check that missing controls time out without a click.
4. Turn **Auto-send** off. Dictate again and confirm the original manual share behavior. Re-enable it before the next check.
5. From Bridge, send a fresh message and let Mini Milo return to Home. Leave the phone on its unlocked launcher. Immediately after Toy speaks the first reply, dictate a second message. Confirm one send per message and no repeated first message. Check the inbox if the device blocks background activity starts.
6. Turn **Home after sending** off, send another harmless message from Bridge, and check that Muse stays open. Turn it back on if desired.

## Play

- Tap for a boop. Stroke the upper half of the face for a purr. Tilt, gently shake or turn the phone upside down. After two idle minutes Milo gets sleepy. Touch to wake. Optional **Wake on sound** measures loudness while the sleepy face is visible and discards the samples.
- Hold the face for settings. Hold the mic to type. Volume, vibration and voice availability also depend on the phone. Use **Test bridge** on Toy for a local voice and animation check.
- The mic answers greetings, compliments, jokes, singing, sleep and wake commands locally. Other phrases travel to Bridge if configured. **Use Toy offline** keeps them local. Double-tapping with a pairing bypasses the keyword matcher. In Toy settings, enable **Double-tap opens Muse on Bridge** to send a launch request instead.
- On supported phones Mini Milo uses the on-device recognizer. If unavailable it offers typing or the system recognizer with offline preference. The system service may use a network connection. Install an English offline speech model and TTS voice if available.
- Bridge can open the Muse share screen while visible. Outside the short Home follow-up period, a background Bridge posts a tappable notification. The optional accessibility service requires Muse to expose a matching composer. If sharing is unsupported, copy the text under **From Toy** into Muse. Reply manually if Muse doesn't post a notification, Android redacts the content, or access is unavailable. Only the received part of a truncated message can be spoken.
- For single-phone use, Toy can receive tagged Muse notifications directly if Muse is installed and notification access is enabled there. Avoid enabling capture on both phones for the same conversation.

## Connection and privacy

The foreground service displays a pause action. Resume in Settings. Relaunch Mini Milo if the system stops the app. The local HTTP server listens only on the Wi-Fi IPv4 address, TCP 39271. The client uses Android network service discovery (`_minimilo._tcp.`) or an IPv4 literal on the same subnet. Guest Wi-Fi with client isolation can block both methods.

A random 16-character pairing secret authenticates and encrypts the payload with AES-GCM. Each HTTP exchange uses a fresh server challenge and separate directions. The code is never sent in the request. Transport batches contain one or two JSON objects with `type`, `id`, `text` and `ts`. Toy polls using `ping` or `user_text` and may acknowledge a previous reply. Bridge responds with `ack` and optionally the next `reply`. A launch request is an empty `user_text`. A durable SQLite queue retries until receipt is acknowledged. Receipt means the peer saved the message, not that Muse sent it or the user heard it.

Android notification access is broad. In Toy and Bridge the listener filters by selected Muse package and the exact case-sensitive tag. It ignores group summaries and untagged text. It suppresses repeat text for 30 seconds, splits speech near 180 characters and processes replies in order. Treat tagged messages as audible to people nearby. Pairing data, pending messages and the Bridge inbox live in app-private storage with Android backup disabled. No analytics or cloud backend is bundled.

## Build and verify

The single app module uses Kotlin, Compose for Gmail settings, Android platform APIs, minSdk 26, targetSdk 34, compileSdk 35, Java 17 and Gradle 8.9. The workflow installs the SDK, generates the Gradle wrapper and builds both APKs on pushes to `mini-milo`. Debug signing keys may change on fresh runners. If Android rejects a later update due to a signing mismatch, preserve anything important before reinstalling. Uninstalling erases local data.

For a local build with Android SDK 35 and Gradle 8.9 installed, run `gradle wrapper --gradle-version 8.9` followed by `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`.

CI runs the separate instrumentation APK on API 26 and 34 emulators. Checks cover tag filtering, MessagingStyle, deduplication, saved queues, gesture timing, animation states, an encrypted socket exchange, launch, role persistence, manual replies, auto-send matching, expiry, redaction, one-shot clicks, Bridge-only controls and the Home toggle. Gmail checks cover a simulated SMTP conversation, rejected login, Unicode subject and body, encrypted storage with dummy credentials, sender filters, reply selection, timeout and settings. The checks use synthetic layouts and an isolated Android editor with a Send button that increments a counter. They do not grant the Mini Milo accessibility service or message a real account. Run the checks only on a fresh test install. Hardware sensors, local Wi-Fi discovery, real Muse delivery and audio quality still need a two-phone check.
