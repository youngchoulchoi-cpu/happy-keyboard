plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseKeystore = file("release.jks")
val keystorePassword: String? = System.getenv("KEYSTORE_PASSWORD")
val hasReleaseKey = releaseKeystore.exists() && !keystorePassword.isNullOrEmpty()

android {
    namespace = "com.happy.keyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.happy.keyboard"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.1"
        // 휴대폰용 ARM만 포함해 용량 줄이기
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        create("release") {
            if (hasReleaseKey) {
                storeFile = releaseKeystore
                storePassword = keystorePassword
                keyAlias = "happy"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 정식 키가 없을 때만 임시 디버그 키 사용
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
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
    // 기기 내 AI (Gemini Nano via AICore) - 맞춤법 교정 / 문장 바꾸기
    implementation("com.google.mlkit:genai-proofreading:1.0.0-beta1")
    implementation("com.google.mlkit:genai-rewriting:1.0.0-beta1")
    // 기기 내 번역 (오프라인)
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.guava:guava:33.3.1-android")
}
