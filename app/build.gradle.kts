import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
}

// 署名情報は GitHub Actions から環境変数で渡す。ローカルでは未設定でよい。
val signingKeystorePath: String? = System.getenv("SIGNING_KEYSTORE_PATH")
val buildNumber: Int = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
val buildVersionName: String = System.getenv("VERSION_NAME")?.removePrefix("v") ?: "0.0.$buildNumber"

android {
    namespace = "red.quart.androidskk"
    compileSdk = 36

    defaultConfig {
        applicationId = "red.quart.multiime"
        minSdk = 29
        targetSdk = 36
        versionCode = buildNumber
        versionName = buildVersionName
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (signingKeystorePath != null) {
            create("release") {
                storeFile = file(signingKeystorePath)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            if (signingKeystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":skk-core"))
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")
}
