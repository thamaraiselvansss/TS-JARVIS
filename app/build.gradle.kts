plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tsjarvis.app"
    compileSdk = 35

    defaultConfig {
        // Separate package so the hands-free test build can be installed
        // alongside the existing TS JARVIS app without replacing it.
        applicationId = "com.tsjarvis.app.handsfree"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "0.1-handsfree"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
