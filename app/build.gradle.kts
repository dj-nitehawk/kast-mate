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
        debug {
            // For createDebugUnitTestCoverageReport.
            enableUnitTestCoverage = true
        }
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        // Robolectric needs the merged resources and manifest.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric loads app classes in its own class loader; without this, coverage misses them.
            it.extensions.configure<JacocoTaskExtension> {
                isIncludeNoLocationClasses = true
                excludes = listOf("jdk.internal.*")
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.11.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("com.google.android.gms:play-services-auth:22.0.0")

    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.work:work-testing:2.12.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
}
