#!/usr/bin/env bash
# Disposable fixtures for a single isolated emulator run, never used for distribution.
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
export CAUSTIC_ISSUER_PASSWORD=$(openssl rand -hex 24)
keytool -genkeypair -alias issuer -keystore "$tmp/test.p12" -storepass:env CAUSTIC_ISSUER_PASSWORD \
  -keyalg EC -groupname secp256r1 -validity 2 -dname 'CN=Disposable emulator issuer'
javac -d "$tmp" app/src/main/java/com/caustic/launcher/License.java tools/Issuer.java
java -cp "$tmp" Issuer public "$tmp/test.p12" > "$tmp/public"
java -cp "$tmp" Issuer issue "$tmp/test.p12" > test-license.txt
cat > "$tmp/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.caustic.emulatorfixture">
 <uses-sdk android:minSdkVersion="33" android:targetSdkVersion="35"/>
 <application android:hasCode="false" android:label="Caustic Fixture">
  <activity android:name="android.app.Activity" android:exported="true">
   <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
  </activity>
 </application>
</manifest>
XML
bt="$ANDROID_HOME/build-tools/35.0.0"
"$bt/aapt2" link -I "$ANDROID_HOME/platforms/android-35/android.jar" --manifest "$tmp/AndroidManifest.xml" -o "$tmp/test.apk"
"$bt/apksigner" sign --ks "$tmp/test.p12" --ks-pass env:CAUSTIC_ISSUER_PASSWORD --out fixture.apk "$tmp/test.apk"
gradle -PcausticPublicKey="$(cat "$tmp/public")" :app:assembleDebug --stacktrace
