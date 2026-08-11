plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.mcandle.uwbconsole"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        // v2(Phase 2, spec 008)부터 applicationId 를 분리해 v1 APK(com.mcandle.uwbconsole,
        // 태그 v1.0_controller_scanner 빌드)와 한 폰에 동시 설치할 수 있게 한다.
        // namespace(코드 패키지)는 그대로 — 소스 변경 0줄.
        applicationId = "com.mcandle.uwbconsole.v2"
        minSdk = 31
        targetSdk = 36
        versionCode = 2
        versionName = "2.0"

        ndk {
            // 지원하는 ABI 명시. 에뮬레이터(x86_64)와 실기기(arm64-v8a) 모두 대응
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // P6: 시뮬레이터↔실물 전환은 빌드 플레이버로 (소스 수정 금지)
    flavorDimensions += "device"
    productFlavors {
        create("sim") {
            dimension = "device"
            isDefault = true // 하네스 규칙: 시뮬레이터 우선 — Studio 기본 변형을 sim 으로
            buildConfigField("boolean", "USE_SIMULATOR", "true")
        }
        create("hw") {
            dimension = "device"
            buildConfigField("boolean", "USE_SIMULATOR", "false")
        }
    }
    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.usb.serial.android)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.junit)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotest.assertions.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testRuntimeOnly(libs.junit.platform.launcher)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
