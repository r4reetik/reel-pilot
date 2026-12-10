// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    // NOTE: Kotlin is provided by AGP 9's built-in Kotlin support (android.builtInKotlin,
    // on by default) — the standalone org.jetbrains.kotlin.android plugin is intentionally
    // NOT applied. We still apply the Compose compiler plugin below.
    alias(libs.plugins.kotlin.compose) apply false
}