plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.remotescreen"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.remotescreen"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.4"
        // 대부분의 폰(64/32비트 ARM)만 넣어 APK 크기를 줄인다
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // 네이티브 라이브러리를 압축해 APK 크기를 줄인다 (설치할 때 풀림)
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
