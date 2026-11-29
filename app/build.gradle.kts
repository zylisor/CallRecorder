plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.sakib.callrecorder"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sakib.callrecorder"
        minSdk = 29
        targetSdk = 35
        versionCode = 23
        versionName = "1.4.10"
    }

    // Release builds are signed with a real key supplied by CI (base64 secret decoded to
    // app/release.keystore). The key never lives in the repo. Without it the build still works and
    // falls back to the debug key, so a fresh clone can build.
    val relStore = System.getenv("RELEASE_STORE_FILE")

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (relStore != null && file(relStore).exists()) {
            create("release") {
                storeFile = file(relStore)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        // Kadb is published compiled with a newer Kotlin release. Its bytecode targets the same JVM
        // and only the metadata version is newer, so let this compiler read it instead of migrating
        // the whole project to a new Kotlin/Compose toolchain.
        freeCompilerArgs = freeCompilerArgs + listOf("-Xskip-metadata-version-check")
    }

    buildFeatures {
        compose = true
        aidl = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.15"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // BouncyCastle (pulled in by Kadb for the adb key) ships these in several jars.
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
        }
    }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // The app's own ADB client: pairs with this phone's Wireless debugging and opens a shell as
    // uid 2000, so method D works without the Shizuku app. Apache-2.0.
    implementation("com.flyfishxu:kadb:1.3.0")
    implementation("com.squareup.okio:okio:3.9.1")
    implementation("androidx.core:core-ktx:1.13.1")
    // Folder chooser support: recordings are copied into the folder the user picks.
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
