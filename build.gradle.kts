plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    // Kotlin 2.x requires the Compose Compiler Gradle plugin
    alias(libs.plugins.kotlin.compose) apply false
}
