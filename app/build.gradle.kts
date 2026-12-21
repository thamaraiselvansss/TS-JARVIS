plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tsjarvis.app"
    compileSdk = 35

    defaultConfig {
        // Temporary parallel-install identity to avoid replacing the user's
        // currently installed TS JARVIS build while validating the fix.
        applicationId = "com.tsjarvis.app.handsfree.test"
        minSdk = 23
        targetSdk = 35
        versionCode = 3
        versionName = "0.3-bilingual-test"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
