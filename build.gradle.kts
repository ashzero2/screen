buildscript {
    // The Android plugin bundles an older Kotlin. Compose needs both Kotlin plugins on the same
    // version.
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("com.diffplug.spotless") version "8.12.0"
}

// One style for every Kotlin file: `./gradlew spotlessApply` formats, `spotlessCheck` only checks.
spotless {
    kotlin {
        target("app/src/**/*.kt")
        ktfmt("0.64").kotlinlangStyle()
    }
    kotlinGradle {
        target("*.gradle.kts", "app/*.gradle.kts")
        ktfmt("0.64").kotlinlangStyle()
    }
}
