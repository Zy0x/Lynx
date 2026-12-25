// Root-level build.gradle.kts for Lynx Companion App
// Unified Latest Toolchain: Gradle 9.9.4 + AGP 9.5.3 (Built-in Kotlin 2.5.0) + Temurin 25 LTS

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
