import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun localProperty(name: String): String? =
    (localProperties.getProperty(name) ?: System.getenv(name))?.takeIf { it.isNotBlank() }

android {
    namespace = "io.github.hypercopy"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.hypercopy"
        minSdk = 33
        targetSdk = 36
        versionCode = 101
        versionName = "v1.100"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 只打手机上的两个 ABI。OCR 的 libmlkit_google_ocr_pipeline.so 一个 ABI 就 11MB，
        // 带 x86/x86_64 等于白塞 23MB 进去——模块只在真机上跑，模拟器不需要。
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        create("release") {
            val releaseStoreFile = localProperty("RELEASE_STORE_FILE")
            val releaseStorePassword = localProperty("RELEASE_STORE_PASSWORD")
            val releaseKeyAlias = localProperty("RELEASE_KEY_ALIAS")
            val releaseKeyPassword = localProperty("RELEASE_KEY_PASSWORD") ?: releaseStorePassword

            if (releaseStoreFile != null && releaseStorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null) {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("releaseFast") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    // 鍗曞厓娴嬭瘯鍙窇绾?JVM 閫昏緫锛堟鍒?妯℃澘瑙ｆ瀽锛夛紝纰板埌 Android 妗╂柟娉曡繑鍥為粯璁ゅ€艰€屼笉鏄姏寮傚父
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    packaging {
        resources {
            merges += "META-INF/xposed/*"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")

    implementation("io.github.libxposed:service:102.0.0")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigationevent:navigationevent-android:1.1.2")
    implementation("androidx.navigationevent:navigationevent-compose-android:1.1.2")
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.3")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.3")
    implementation("top.yukonga.miuix.kmp:miuix-icons-android:0.9.3")
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.3")
    // 图片验证码 OCR：bundled 版模型随包分发，不依赖 Google Play 服务（国内 ROM 也能用）。
    // 中文识别器本身覆盖拉丁字母，`123456` 与 `AB12CD` 都能认。
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
