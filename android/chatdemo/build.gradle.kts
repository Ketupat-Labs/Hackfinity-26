// "Kawan Chat" — a standalone fake messaging app used only to demo ScamGuard's
// cross-app "Scan message" feature on an emulator (no real accounts, no network).
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.ketupatlabs.chatdemo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ketupatlabs.chatdemo"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
