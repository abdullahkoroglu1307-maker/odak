plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.abdullah.odak"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.abdullah.odak"
        minSdk = 26
        targetSdk = 34
        versionCode = 13
        versionName = "4.0"
    }

    signingConfigs {
        create("sabit") {
            storeFile = file("odak.keystore")
            storePassword = "odak1234"
            keyAlias = "odak"
            keyPassword = "odak1234"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("sabit")
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("sabit")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
