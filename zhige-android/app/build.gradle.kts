import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/**
 * 加载根工程 local.properties（不提交至 Git），供 Debug 变体读取本地联调地址与可选签名密钥。
 */
val localProps: Properties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

/**
 * 按优先级解析字符串构建参数：Gradle `-P` 属性 > 系统环境变量 > local.properties > 默认值。
 *
 * @param propName  Gradle `-P` 属性名
 * @param envName   环境变量名
 * @param localKey  local.properties 中的键名（可为空）
 * @param fallback  回退默认值
 * @return 去除首尾空白后的最终字符串
 */
fun resolveOption(
    propName: String,
    envName: String,
    localKey: String? = null,
    fallback: String = "",
): String {
    val fromProp = (project.findProperty(propName) as String?)?.trim()
    if (!fromProp.isNullOrEmpty()) return fromProp
    val fromEnv = System.getenv(envName)?.trim()
    if (!fromEnv.isNullOrEmpty()) return fromEnv
    if (localKey != null) {
        val fromLocal = localProps.getProperty(localKey)?.trim()
        if (!fromLocal.isNullOrEmpty()) return fromLocal
    }
    return fallback
}

/**
 * 将普通字符串安全转义为可直接写入 BuildConfig 的 Java 字符串字面量。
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

val releaseSiteUrl = resolveOption("zhigeSiteUrl", "ZHIGE_SITE_URL", null, "").trimEnd('/')
val debugSiteUrl = resolveOption(
    propName = "zhigeSiteUrl",
    envName = "ZHIGE_SITE_URL",
    localKey = "zhige.debug.siteUrl",
    fallback = releaseSiteUrl.ifEmpty { "http://10.0.2.2:8080" },
).trimEnd('/')

val antiCrawlSignSecret = resolveOption(
    propName = "zhigeSignSecret",
    envName = "ZHIGE_ANTI_CRAWL_SIGN_SECRET",
    localKey = "zhige.signSecret",
    fallback = "zhige-ac-v2-default-sign-salt-2026",
)

val appDisplayName = resolveOption("zhigeAppName", "ZHIGE_APP_NAME", null, "知阁")
val appVersionName = resolveOption("zhigeVersionName", "ZHIGE_VERSION_NAME", null, "2.0.0")
val appVersionCode = resolveOption("zhigeVersionCode", "ZHIGE_VERSION_CODE", null, "1")
    .toIntOrNull()
    ?.coerceAtLeast(1)
    ?: 1

val signingStorePath = resolveOption("zhigeKeystorePath", "ANDROID_KEYSTORE_PATH")
val signingStorePassword = resolveOption("zhigeKeystorePassword", "ANDROID_KEYSTORE_PASSWORD")
val signingKeyAlias = resolveOption("zhigeKeyAlias", "ANDROID_KEY_ALIAS")
val signingKeyPassword = resolveOption("zhigeKeyPassword", "ANDROID_KEY_PASSWORD")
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
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        resValue("string", "app_name", appDisplayName)
        buildConfigField("String", "ZHIGE_SIGN_SECRET", toBuildConfigString(antiCrawlSignSecret))
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
            // Release 变体由编译期注入正式 HTTPS 站点地址
            buildConfigField("String", "ZHIGE_SITE_URL", toBuildConfigString(releaseSiteUrl))
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Debug 变体支持 local.properties 指向本地联调后端
            buildConfigField("String", "ZHIGE_SITE_URL", toBuildConfigString(debugSiteUrl))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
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

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// 兼容 Windows 中文项目路径（如“知阁”）+ JDK 25 下 Gradle TestWorker @argfile 编码差异（Gradle #30304）：
// 仅在 Windows 且项目路径含非 ASCII 字符时，将构建目录内的测试类路径镜像至纯 ASCII 临时目录，Linux CI 零影响。
if (System.getProperty("os.name").lowercase().contains("win") &&
    projectDir.absolutePath.any { it.code > 127 }
) {
    tasks.withType<Test>().configureEach {
        doFirst {
            val asciiRoot = File(System.getProperty("java.io.tmpdir"), "zhige-android-test-cp/${name}")
            if (asciiRoot.exists()) asciiRoot.deleteRecursively()
            asciiRoot.mkdirs()

            var idx = 0
            fun mirrorToAscii(file: File): File {
                if (!file.absolutePath.any { it.code > 127 } || !file.exists()) return file
                val target = File(asciiRoot, "e${idx++}_${file.name}")
                if (file.isDirectory) {
                    file.copyRecursively(target, overwrite = true)
                } else {
                    file.copyTo(target, overwrite = true)
                }
                return target
            }

            val mirroredTestDirs = testClassesDirs.files.map(::mirrorToAscii)
            val mirroredClasspath = classpath.files.map(::mirrorToAscii)
            testClassesDirs = project.files(mirroredTestDirs)
            classpath = project.files(mirroredClasspath)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // AndroidX 基础、生命周期与导航
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.core.splashscreen)

    // Jetpack Compose 与 Material 3
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    // Room 离线数据库
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Koin 依赖注入
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    // Coil 3 图片加载
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // OkHttp / SSE / Retrofit / 序列化 / 协程
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.okhttp.logging)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // Tink 加密存储
    implementation(libs.tink.android)

    // 单元测试
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
