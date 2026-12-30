import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing reads keystore.properties at the repo root (gitignored). Without it the release
// build is left unsigned, so a clone can still build.
val keystoreProps = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }
}

android {
    namespace = "com.brumeh.pocketbolts"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.brumeh.pocketbolts"
        // Android 11: the Pocket Air Mini, the oldest handheld of the family.
        minSdk = 30
        targetSdk = 35
        versionCode = 13
        versionName = "0.9.12"
        // Every supported handheld is 64-bit ARM.
        ndk { abiFilters += "arm64-v8a" }
    }

    // RetroAchievements hashes (rcheevos + libchdr), see src/main/cpp.
    ndkVersion = "27.0.12077973"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        if (keystoreProps != null) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // The screen tests read the app's own texts, fonts and assets.
    testOptions.unitTests.isIncludeAndroidResources = true
    // Screen tests: one window in the normal run; -Pscreens=all runs all 36 (about 40 min), -Pscreens="PAM es 1.3" one.
    // -Pscreens=small: only them, in the four small shapes in Portuguese, a process each; run it before merging a screen change.
    testOptions.unitTests.all {
        val screens = providers.gradleProperty("screens").getOrElse("MICRO en 1.0")
        if (screens == "small") { it.include("**/ScreensSmall*"); it.maxParallelForks = 4 }
        else { it.exclude("**/ScreensSmall*"); it.systemProperty("screens", screens) }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    // The screen tests: the real app on the PC, in Android 13 without a device.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
}

base.archivesName = "PocketBolts-${android.defaultConfig.versionName}"
