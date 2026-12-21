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
        versionCode = 10
        versionName = "3.2"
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
    testImplementation("junit:junit:4.13.2")
}
