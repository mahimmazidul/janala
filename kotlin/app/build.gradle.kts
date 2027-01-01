import java.util.Base64

// Native Kotlin Janala — Android 15+ (phone + Android TV).
// Signing uses the same repository secrets as the existing Janala APK so this installs as an update.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// CI decodes the dedicated Kotlin signing secret; falls back to the legacy secret,
// then to a debug-signed build on forks. Dedicated secrets keep the live app's
// existing signing key untouched.
val keystoreFile = file(System.getenv("ANDROID_KEYSTORE") ?: "janala-kotlin.jks")
val keystoreB64 = System.getenv("ANDROID_KEYSTORE_B64")
    ?: System.getenv("KOTLIN_ANDROID_KEYSTORE_B64")
if (!keystoreB64.isNullOrBlank() && !keystoreFile.exists()) {
    keystoreFile.writeBytes(Base64.getDecoder().decode(keystoreB64.trim()))
}
val storePass = System.getenv("ANDROID_KEYSTORE_PASSWORD")
    ?: System.getenv("KOTLIN_ANDROID_KEYSTORE_PASSWORD") ?: ""
val keyAliasName = System.getenv("ANDROID_KEY_ALIAS")
    ?: System.getenv("KOTLIN_ANDROID_KEY_ALIAS") ?: "janala"

android {
    namespace = "net.janala.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "net.janala.app"
        minSdk = 26
        targetSdk = 35
        // Higher than the legacy Capacitor app (versionCode 50) so Android accepts it as an update.
        versionCode = 100
        versionName = "1.0.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("janala") {
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = storePass
                keyAlias = keyAliasName
                keyPassword = storePass
            }
        }
    }

    buildTypes {
        debug {
            if (keystoreFile.exists()) signingConfig = signingConfigs.getByName("janala")
        }
        release {
            signingConfig = if (keystoreFile.exists())
                signingConfigs.getByName("janala")
            else
                signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES")
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.foundation:foundation")

    // Media3 is pure Kotlin/Java: no native .so to break on Android 15 16 KB-page devices.
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("androidx.documentfile:documentfile:1.0.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
