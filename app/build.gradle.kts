plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.droxm.reader"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.droxm.reader"
        minSdk = 26
        targetSdk = 35
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.1.$versionCode"
    }

    // Firma provisoria, versionada a propósito. Cambiarla antes de distribuir en serio.
    signingConfigs {
        create("provisoria") {
            storeFile = file("../keystore/droxm-reader-provisoria.jks")
            storePassword = "droxmreader"
            keyAlias = "droxm"
            keyPassword = "droxmreader"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("provisoria") }
        release {
            signingConfig = signingConfigs.getByName("provisoria")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
}
