plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.supermenpark.dayflowdiary"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.supermenpark.dayflowdiary"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // 설치 오류 방지: 항상 같은 키로 서명
    signingConfigs {
        getByName("debug") {
            storeFile = file("dayflow-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }

        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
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
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")

    // 지문 및 생체 인증
    implementation("androidx.biometric:biometric:1.1.0")

    // 사진 EXIF 및 회전 정보 처리
    implementation("androidx.exifinterface:exifinterface:1.3.7")
}