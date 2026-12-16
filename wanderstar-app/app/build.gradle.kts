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
        versionCode = 1000058
        versionName = "1.000.058"
        manifestPlaceholders["appLabel"] = "Wanderstar"
    }

    buildFeatures {
        buildConfig = true
    }

    // Release signing is supplied by local Gradle properties or CI secrets.
    // Debug and Playtest use Android's standard debug key when no release key is configured.
    val signingStoreFile = providers.gradleProperty("WANDERSTAR_STORE_FILE").orNull
        ?: System.getenv("WANDERSTAR_STORE_FILE")
    val signingStorePassword = providers.gradleProperty("WANDERSTAR_STORE_PASSWORD").orNull
        ?: System.getenv("WANDERSTAR_STORE_PASSWORD")
    val signingKeyAlias = providers.gradleProperty("WANDERSTAR_KEY_ALIAS").orNull
        ?: System.getenv("WANDERSTAR_KEY_ALIAS")
    val signingKeyPassword = providers.gradleProperty("WANDERSTAR_KEY_PASSWORD").orNull
        ?: System.getenv("WANDERSTAR_KEY_PASSWORD")
    val hasReleaseSigning = listOf(signingStoreFile, signingStorePassword, signingKeyAlias, signingKeyPassword)
        .all { !it.isNullOrBlank() }

    signingConfigs {
        if (hasReleaseSigning) {
            create("shared") {
                storeFile = file(signingStoreFile!!)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "TESTER", "false")
        }
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("shared")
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
