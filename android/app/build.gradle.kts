import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
}

/**
 * 读取字符串类型的构建参数，优先读取 Gradle `-P` 属性，其次读取环境变量，最终回退至默认值。
 *
 * @param propName Gradle 属性名
 * @param envName  对应环境变量名
 * @param fallback 默认回退值
 * @return 解析并去除首尾空白后的配置值
 */
fun resolveStringOption(propName: String, envName: String, fallback: String = ""): String {
    val fromProp = (project.findProperty(propName) as String?)?.trim()
    if (!fromProp.isNullOrEmpty()) return fromProp
    val fromEnv = System.getenv(envName)?.trim()
    if (!fromEnv.isNullOrEmpty()) return fromEnv
    return fallback
}

/**
 * 将字符串转义为可直接写入 BuildConfig 的 Java 字符串字面量。
 *
 * @param raw 原始字符串
 * @return 带双引号的合法 Java 字符串字面量
 */
fun toBuildConfigString(raw: String): String {
    val escaped = raw
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
    return "\"$escaped\""
}

val rawSiteUrl = resolveStringOption("zhigeSiteUrl", "ZHIGE_SITE_URL", "").trimEnd('/')
val appDisplayName = resolveStringOption("zhigeAppName", "ZHIGE_APP_NAME", "知阁")
val appVersionName = resolveStringOption("zhigeVersionName", "ZHIGE_VERSION_NAME", "1.0.0")
val appVersionCode = resolveStringOption("zhigeVersionCode", "ZHIGE_VERSION_CODE", "1")
    .toIntOrNull()
    ?.coerceAtLeast(1)
    ?: 1

val signingStorePath = resolveStringOption("zhigeKeystorePath", "ANDROID_KEYSTORE_PATH")
val signingStorePassword = resolveStringOption("zhigeKeystorePassword", "ANDROID_KEYSTORE_PASSWORD")
val signingKeyAlias = resolveStringOption("zhigeKeyAlias", "ANDROID_KEY_ALIAS")
val signingKeyPassword = resolveStringOption("zhigeKeyPassword", "ANDROID_KEY_PASSWORD")
val hasReleaseSigning = signingStorePath.isNotEmpty() &&
    signingStorePassword.isNotEmpty() &&
    signingKeyAlias.isNotEmpty() &&
    signingKeyPassword.isNotEmpty() &&
    file(signingStorePath).exists()

android {
    namespace = "com.zhige.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zhige.app"
        minSdk = 24
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        // 注入应用名称与固定站点地址，供 AndroidManifest 与运行时代码读取
        resValue("string", "app_name", appDisplayName)
        buildConfigField("String", "ZHIGE_SITE_URL", toBuildConfigString(rawSiteUrl))
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(signingStorePath)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
}
