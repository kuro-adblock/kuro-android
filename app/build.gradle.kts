plugins {
    // AGP 9 compiles Kotlin itself ("built-in Kotlin"), so no separate kotlin-android plugin.
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.kuro.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.kuro.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
}
