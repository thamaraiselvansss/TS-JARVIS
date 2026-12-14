plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tsjarvis.app"
    compileSdk = 35

    defaultConfig {
        // Temporary parallel-install identity so this test build cannot replace
        // or conflict with the user's currently installed TS JARVIS app.
        applicationId = "com.tsjarvis.app.handsfree.test"
        minSdk = 23
        targetSdk = 35
        versionCode = 2
        versionName = "0.2-handsfree-test"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
