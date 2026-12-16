plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
}
android {
    namespace = "dev.luma.router"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.luma.router"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        val client = providers.gradleProperty("LUMA_GOOGLE_CLIENT").orNull.orEmpty()
        require(client.matches(Regex("[A-Za-z0-9.\\-]*")))
        buildConfigField("String", "GOOGLE_ID", "\"$client\"")
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    packaging { resources.excludes += setOf("META-INF/AL2.0","META-INF/LGPL2.1") }
}
kotlin { jvmToolchain(17) }
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(platform(libs.bom))
    listOf(libs.activity, libs.material, libs.icons, libs.foundation, libs.lifecycle, libs.viewmodel,
        libs.room, libs.store, libs.paging, libs.pagingroom, libs.work, libs.credentials,
        libs.playauth, libs.googleid, libs.okhttp, libs.retrofit, libs.litert).forEach { implementation(it) }
    ksp(libs.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.bom))
    androidTestImplementation(libs.runner)
    androidTestImplementation(libs.uitest)
    debugImplementation(libs.testmanifest)
}
