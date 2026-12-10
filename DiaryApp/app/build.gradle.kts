
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.supermenpark.dayflowdiary"

    compileSdk = 35

    defaultConfig {
        applicationId = "com.supermenpark.dayflowdiary"
        minSdk = 23
        targetSdk = 35
        versionCode = 2
        versionName = "0.1.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // 사진 EXIF 회전 정보 처리
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // 지문 및 기기 잠금 인증
    implementation("androidx.biometric:biometric:1.1.0")
}
    signingConfigs {
        getByName("debug") {
            storeFile = file("dayflow-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }