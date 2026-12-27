plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.ashzero2.screen"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "io.github.ashzero2.screen"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }
    buildFeatures { compose = true }
    // The licences shown in Settings come straight from art/.
    sourceSets["main"].assets.directories.add("../art")
    androidResources { ignoreAssetsPattern = "*.svg" }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")

    testImplementation("junit:junit:4.13.2")
    // Android's own JSON classes are empty stubs in unit tests.
    testImplementation("org.json:json:20250517")
}
