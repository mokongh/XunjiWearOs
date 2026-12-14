import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun localProp(key: String): String =
    localProps.getProperty(key, "").replace("\"", "\\\"")

android {
    namespace = "com.xunji.wear"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.xunji.wear"
        minSdk = 36 // Wear OS 6+
        targetSdk = 37 // Latest Wear OS (API 37)
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Optional local.properties keys for debug convenience only (never committed to git)
        buildConfigField("String", "DEBUG_TRAIN_API_KEY", "\"${localProp("xunji.train.apiKey")}\"")
        buildConfigField("String", "DEBUG_TEMPLATE_API_KEY", "\"${localProp("xunji.template.apiKey")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            buildConfigField("String", "DEBUG_TRAIN_API_KEY", "\"\"")
            buildConfigField("String", "DEBUG_TEMPLATE_API_KEY", "\"\"")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
        // 用于生成 app 自有 baseline profile：不可调试、与 release 同构，但用 debug 签名以便直接安装。
        // 这里不开启 R8：androidTest APK 也会被 R8 处理，会把 kotlin-stdlib / androidx.test 的运行时类裁掉，
        // 导致 AndroidJUnitRunner 起不来。profile 在生成时会由 AGP 按 release 的 mapping 重写类名。
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }


    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)

    // Compose Core
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Wear Compose Material 3 Expressive
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.navigation)
    implementation(libs.androidx.wear.compose.ui.tooling)

    // Wear Platform
    implementation(libs.androidx.wear.core)
    implementation(libs.androidx.wear.ongoing)
    implementation(libs.androidx.wear.input)

    // Wear OS Widgets (Glance Wear + Remote Compose)
    implementation(libs.androidx.glance.wear)
    implementation(libs.androidx.glance.wear.core)
    implementation(libs.androidx.glance.wear.tooling.preview)
    implementation(libs.androidx.compose.remote.creation.compose)
    implementation(libs.androidx.compose.remote.creation)
    implementation(libs.androidx.compose.remote.core)
    implementation(libs.androidx.compose.remote.tooling.preview)
    implementation(libs.androidx.wear.compose.remote.material3)

    // Lifecycle
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)

    // Coroutines & Serialization
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.kotlinx.serialization.json)

    // Network
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)

    // Local Storage & Background Sync
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    // Health Services
    implementation(libs.androidx.health.services.client)
    implementation(libs.guava)
    implementation(libs.androidx.concurrent.futures)

    // Unit Tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // Baseline profile 安装 & 采样
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.tracing)
    androidTestImplementation(libs.androidx.benchmark.macro.junit4)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    // benchmark 变体的 test APK 会走 R8，AndroidJUnitRunner 依赖 tracing，需要显式带上
    androidTestImplementation(libs.androidx.tracing)
}


