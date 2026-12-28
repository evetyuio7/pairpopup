plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("dev.flutter.flutter-gradle-plugin")
}
val signingPath = System.getenv("TRACEFILE_SIGNING_FILE")
val separateInstall = System.getenv("TRACEFILE_SEPARATE_INSTALL") == "true"
android {
    namespace = "dev.tracefile.app"
    compileSdk = 36
    ndkVersion = "28.2.13676358"
    defaultConfig {
        // Per-run signing keys cannot update existing installations. Leave the
        // original app and its encrypted files in place during testing.
        applicationId = if (separateInstall) "dev.tracefile.app.v${flutter.versionCode}" else "dev.tracefile.app"
        manifestPlaceholders["tracefileLabel"] = if (separateInstall) "Tracefile ${flutter.versionName}" else "Tracefile"
        minSdk = 26
        targetSdk = 36
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    if (signingPath != null) {
        signingConfigs.create("distribution") {
            storeFile = file(signingPath)
            storePassword = System.getenv("TRACEFILE_STORE_PASSWORD")
            keyAlias = System.getenv("TRACEFILE_ALIAS")
            keyPassword = System.getenv("TRACEFILE_KEY_PASSWORD")
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName(if (signingPath == null) "debug" else "distribution")
        }
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
flutter { source = "../.." }
dependencies { implementation("androidx.core:core:1.15.0") }
