import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.borealis.tv"
    compileSdk { version = release(37) }

    defaultConfig {
        applicationId = "com.tntv.app" // namespace (code package) stays com.borealis.tv
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release key kept outside the project (~/.tntv-signing). Without it the release APK stays unsigned,
    // so that an APK with another signature (which the TV would refuse as an update) is never produced by mistake.
    val signing = File(System.getProperty("user.home"), ".tntv-signing/signing.properties")
    signingConfigs {
        if (signing.exists()) create("tntv") {
            val p = Properties().apply { signing.inputStream().use { load(it) } }
            storeFile = File(p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            // R8 shrinks code and resources: smaller APK, less RAM. Must be tested on a device (IPVIO once crashed at start under R8).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard/tntv.pro")
            signingConfig = signingConfigs.findByName("tntv")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Only gson's streaming JsonReader is used (works on JVM tests and on Android; android.util.JsonReader does not)
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1") // streams over OkHttp, like the catalogue: redirects with spaces or Arabic names are sent correctly
    implementation("androidx.media3:media3-ui:1.11.1") // PlayerView draws the video surface and the subtitles; our own Compose UI replaces its controls
    // Software audio decoder (AC3/E-AC3/DTS ...) for Bluetooth and TVs that cannot decode them. GPL-3.0, same version as IPVIO Stream. Hardware decoders stay first.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.zxing:core:3.5.3") // QR code for the phone entry screen

    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM tests (android.jar only has throwing stubs)
    testImplementation("org.json:json:20250517")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")

    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
