plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.multigame.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.multirun.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "4.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Left unsigned here: CI runners make a new debug key every run, and
            // an APK signed with a different key can't update an installed copy.
            // The release APK in dist/ is signed with one fixed private key.
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Separate WebView profiles (one login per cell) and per-frame scripts.
    implementation("androidx.webkit:webkit:1.12.1")
    // Shizuku: runs MultiRun's helper (virtual displays, touch, cloning) with shell rights.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Only used inside that helper, in case its process checks hidden APIs.
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
    testImplementation("junit:junit:4.13.2")
}
