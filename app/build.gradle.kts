plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.djnitehawk.kcalc"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.djnitehawk.kcalc"
        minSdk = 31
        targetSdk = 36
        // The release workflow sets these from the run number and the tag.
        versionCode = providers.gradleProperty("kcalcVersionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("kcalcVersionName").orNull ?: "dev"
    }

    // Release signing reads kcalcKeystore, kcalcKeystorePassword and kcalcKeyAlias (~/.gradle/gradle.properties locally,
    // -P flags in the release workflow). Without them, assembleRelease produces an unsigned APK.
    val keystore = providers.gradleProperty("kcalcKeystore").orNull
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = providers.gradleProperty("kcalcKeystorePassword").get()
            keyPassword = storePassword
            keyAlias = providers.gradleProperty("kcalcKeyAlias").get()
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
}
