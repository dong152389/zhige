// 知阁原生 Android 顶层构建脚本（AGP 9.0.x 已内置 Kotlin 支持，无需额外声明 kotlin-android 插件）
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
