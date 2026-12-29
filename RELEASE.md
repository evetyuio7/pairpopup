# Caustic 2.3 direct distribution

The original app ID is `com.caustic.launcher`. Android 13 or later is required. No new permissions are requested. A preview build uses `com.caustic.launcher.preview` and separate app data. Keep 2.2 installed. Before switching, use its Customize → Backup / restore → Export to save your layout and wallpaper. Widget providers must be authorized again after import.

## Build and issue licenses

Use a JDK 17 terminal with Gradle 8.13, Android SDK 35 and Build Tools 35.0.0. Run the following from the checkout. The first step makes a private, password-protected license issuer and a separate APK signing key. Run each key generation command only once. If you already have the original APK signing key, use it instead of creating another. Keep both keystores and passwords backed up outside Git.

```bash
umask 077
keys="$HOME/.caustic-keys"
mkdir -p "$keys"
keytool -genkeypair -storetype PKCS12 -alias issuer -keystore "$keys/issuer.p12" -keyalg EC -groupname secp256r1 -validity 15000 -dname "CN=Caustic Pro"
keytool -genkeypair -storetype PKCS12 -alias caustic -keystore "$keys/release.p12" -keyalg RSA -keysize 3072 -validity 15000 -dname "CN=Caustic Launcher"
```

Build the desktop issuer and export only its public key. The app verifies a signature over a random ID for a perpetual Caustic Pro license. It verifies again on cold start. A backup never exports or imports the license. Keep the same public key on every update.

```bash
keys="$HOME/.caustic-keys"
mkdir -p "$keys/classes"
javac -d "$keys/classes" app/src/main/java/com/caustic/launcher/License.java tools/Issuer.java
pub=$(java -cp "$keys/classes" Issuer public "$keys/issuer.p12")
bash tools/check.sh
gradle -PcausticPublicKey="$pub" :app:assembleRelease
bt="$ANDROID_HOME/build-tools/35.0.0"
unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
"$bt/zipalign" -c -p 4 "$unsigned"
"$bt/apksigner" sign --ks "$keys/release.p12" --ks-key-alias caustic --out Caustic-2.3.apk "$unsigned"
"$bt/apksigner" verify --verbose --print-certs Caustic-2.3.apk
```

Distribute the signed APK only. Compare the signer SHA-256 with the installed APK before any in-place update. A mismatched certificate cannot update the existing install. Avoid uninstalling your working launcher to solve a signer mismatch. Build with `-PcausticPreview=true` for a side-by-side trial.

For each confirmed US$4.99 one-time sale, issue one key on the seller's computer.

```bash
keys="$HOME/.caustic-keys"
java -cp "$keys/classes" Issuer issue "$keys/issuer.p12"
```

Deliver the output privately. The buyer opens Customize → Unlock Pro, pastes it and taps Activate Pro. The APK has no checkout, network connection, accounts, remote activation limit or revocation service. Payment and delivery happen separately. Anyone with a copy of a valid key can reuse it. A debug build without a public key cannot unlock Pro.

## Performance verification

The app logs only durations under `CausticPerf` for debug or `-PcausticTimings=true` builds. Production release builds default to silent. Use `adb logcat -s CausticPerf:I`. The first frame marker follows the actual Home tree commit on hardware, or a posted draw callback during initial software attachment. Interactive also requires focus, shown Home and an idle page transition. These are lifecycle markers. They exclude OS scheduling before resume and do not prove touch latency or final scanout. Use a device trace or high-speed recording and tap an icon immediately after Home to check the full gesture.

On a test phone set the preview as default Home and finish onboarding. Use the installed camera and game package names. The helper opens these apps plus Chrome, WhatsApp and Instagram sequentially and invokes Home. It never clears logcat or app data.

```bash
python3 tools/returns.py --camera CAMERA_PACKAGE --game GAME_PACKAGE --runs 10
```

- Record first launch, warm returns and repeated Home presses. Look for zero full scans or shader setup on unchanged warm returns, no flicker, and every warm interactive time below 300 ms. Check both tiers.
- Change each preset, choose a high-resolution photo and rotate or change display size. Check alignment through swipes, search, folders, clock and dock. A single new source is expected for a changed size, photo or graphics tier.
- Install, update and remove a test app with the launcher foregrounded and stopped. Confirm library, category, search, icons and dock. Test library-only and automatic placement separately.
- Grant optional notification access, toggle badges and post and clear a test notification. Check counts, Pro island, the count list, and revocation. The center groups by app and opens apps. It never reads message bodies. It and the island are launcher surfaces only.
- Move icons, populate dock and folders, place a widget, force-stop only the test build and relaunch. Compare the layout, wallpaper and Pro state. Exercise a low-memory return separately. Back up, restore, check widget authorization, and verify invalid keys fail.
- `smoke-test.sh` intentionally overwrites test preferences. Run only in the isolated CI emulator. It checks the upgrade fixture, search, warm Settings returns, repeated Home and process restart.
