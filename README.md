# Comment Shuffle

A Kotlin and Jetpack Compose reader for Android 8.0 or newer. It uses the phone’s text-to-speech engine with an installed offline voice. The app has no login, ads, analytics, or internet permission.

## Reading comments

Type or paste one comment per line. **Shuffle & Read Aloud** makes a fresh random order. Blank lines are skipped and repeated lines keep their own places. A fresh shuffle can produce the same order by chance.

The highlighted row is the comment being spoken. A check mark indicates that the engine finished the whole comment. The pause between comments is 450 milliseconds. Long comments continue in smaller speech requests without adding an extra pause.

The speed slider covers 0.5× to 2.0× in 0.1× steps. Changes apply to the next speech request. **Stop** ends playback and keeps the text and order. **Clear** stops playback and removes the text and order. Editing the input clears the old order.

## Offline voices

The app prefers the selected offline voice, then other installed voices in the same language. If needed it uses an installed voice in another language and shows that voice’s locale. It skips voices marked as requiring a network or missing voice data. If no suitable voice is available, the screen offers **Retry** after the device has an offline voice. The app never downloads a model.

A ViewModel keeps the session through screen rotation. Comments stay in memory. The app does not save them to disk. Closing the activity releases the speech engine when the ViewModel is cleared.

## Project and build

The root is an Android Studio project. The application ID is `dev.commentshuffle.app`. The build uses JDK 17, Android SDK 35, Build Tools 35.0.0, Gradle 8.13, Android Gradle Plugin 8.10.1, and Kotlin 2.1.21. The Gradle wrapper is included.

```sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

The signed debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Dependency downloads during the first build are separate from offline use of the installed app.

## GitHub Actions

`.github/workflows/build-apk.yml` runs on pushes to `main` or `comment-shuffle` and on manual dispatch. It runs the unit tests, builds the debug APK, checks the signature and uploads the APK as `app-debug-apk`. Each runner uses a development signing key, so separate builds can have different signatures.

## Tests

The JVM tests cover parsing, shuffling with duplicates, exact speech order, long lines and Unicode, the time between comments, stopping and clearing, stale callbacks, speech rates, error handling, and offline voice selection. They use a controlled speech output and timer so no device or network is needed to exercise the playback logic.
