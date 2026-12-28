import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The release key lives outside the repo. Without it the release build is simply left unsigned.
val signing =
    Properties().apply {
        val file =
            File(
                System.getenv("DOORKEEP_SIGNING")
                    ?: "${System.getProperty("user.home")}/.doorkeep/signing.properties"
            )
        if (file.exists()) file.inputStream().use(::load)
    }

android {
    namespace = "io.github.ashzero2.doorkeep"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "io.github.ashzero2.doorkeep"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
    }
    buildFeatures { compose = true }
    // The licences shown in Settings come straight from art/.
    sourceSets["main"].assets.directories.add("../art")
    androidResources { ignoreAssetsPattern = "*.svg" }
    signingConfigs {
        if (!signing.isEmpty)
            create("release") {
                storeFile = file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("password")
                keyAlias = "doorkeep"
                keyPassword = signing.getProperty("password")
            }
    }
    // Google's encrypted list of dependencies: F-Droid refuses apps that carry it.
    dependenciesInfo { includeInApk = false }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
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
