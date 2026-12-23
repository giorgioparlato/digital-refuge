import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Renders Compose screens to PNGs on the JVM (no emulator): ./gradlew recordPaparazziDebug
    alias(libs.plugins.paparazzi)
}

/** Release signing details, kept out of git in local.properties. */
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val releaseStore: String? = localProps.getProperty("RELEASE_STORE_FILE")

android {
    namespace = "app.bedtime"
    compileSdk = 35

    lint {
        // Compose's check misfires here: it flags every produceState in the app, including ones whose
        // first line is `value = …`. Every other check still runs before a release.
        disable += "ProduceStateDoesNotAssignValue"
    }

    defaultConfig {
        applicationId = "app.bedtime"
        minSdk = 26
        targetSdk = 35
        versionCode = 126
        versionName = "0.9.80"
        // Whisper, for transcribing voice notes: built for 64-bit phones only (cpp/CMakeLists.txt), the
        // rest of the app as before.
        externalNativeBuild {
            cmake {
                // Always optimised: a debug build of whisper is too slow to try anything with.
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            }
        }
    }

    ndkVersion = "27.2.12479018"
    externalNativeBuild {
        cmake {
            path = file("cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("release") {
            if (releaseStore != null) {
                storeFile = file(releaseStore)
                storePassword = localProps.getProperty("RELEASE_STORE_PASSWORD")
                keyAlias = localProps.getProperty("RELEASE_KEY_ALIAS")
                keyPassword = localProps.getProperty("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Signed with the real key when local.properties has one. Without it the build still runs,
            // but comes out unsigned rather than stamped with the debug key: a debug-signed release
            // installs as a different developer and can't upgrade a real one, and the only sign of it
            // would be the warning Play shows the person who tried.
            signingConfig = if (releaseStore != null) signingConfigs.getByName("release") else null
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
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
}
