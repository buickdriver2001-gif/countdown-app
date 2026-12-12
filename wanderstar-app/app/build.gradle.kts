plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.wanderstar.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.wanderstar.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1000015
        versionName = "1.000.015"
        manifestPlaceholders["appLabel"] = "Wanderstar"
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("shared") {
            storeFile = file("../../signing.keystore")
            storePassword = "synthnotes2026"
            keyAlias = "apps"
            keyPassword = "synthnotes2026"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
            buildConfigField("boolean", "TESTER", "false")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
            buildConfigField("boolean", "TESTER", "false")
        }
        // A separate test app (installs beside the real one): the pause menu has Test tools
        create("playtest") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".playtest"
            versionNameSuffix = "-test"
            manifestPlaceholders["appLabel"] = "Wanderstar Test"
            buildConfigField("boolean", "TESTER", "true")
            matchingFallbacks += listOf("debug")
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
