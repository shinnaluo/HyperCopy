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
        versionCode = 109
        versionName = "v1.108"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 鍙墦鎵嬫満涓婄殑涓や釜 ABI銆侽CR 鐨?libmlkit_google_ocr_pipeline.so 涓€涓?ABI 灏?11MB锛?
        // 甯?x86/x86_64 绛変簬鐧藉 23MB 杩涘幓鈥斺€旀ā鍧楀彧鍦ㄧ湡鏈轰笂璺戯紝妯℃嫙鍣ㄤ笉闇€瑕併€?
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
    // 閸楁洖鍘撳ù瀣槸閸欘亣绐囩痪?JVM 闁槒绶敍鍫燁劀閸?濡剝婢樼憴锝嗙€介敍澶涚礉绾版澘鍩?Android 濡椻晜鏌熷▔鏇＄箲閸ョ偤绮拋銈呪偓鑹扳偓灞肩瑝閺勵垱濮忓鍌氱埗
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
    // 鍥剧墖楠岃瘉鐮?OCR锛歜undled 鐗堟ā鍨嬮殢鍖呭垎鍙戯紝涓嶄緷璧?Google Play 鏈嶅姟锛堝浗鍐?ROM 涔熻兘鐢級銆?
    // 涓枃璇嗗埆鍣ㄦ湰韬鐩栨媺涓佸瓧姣嶏紝`123456` 涓?`AB12CD` 閮借兘璁ゃ€?
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
