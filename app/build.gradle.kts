plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release builds are signed with the release key supplied by CI (base64 secret decoded to
// app/release.keystore). The key never lives in the repo. A release build without the key and its
// passwords fails; it never falls back to the debug key.
val relStore: String? = System.getenv("RELEASE_STORE_FILE")
val relPass: String? = System.getenv("RELEASE_STORE_PASSWORD")
val relAlias: String? = System.getenv("RELEASE_KEY_ALIAS")
val relKeyPass: String? = System.getenv("RELEASE_KEY_PASSWORD")
fun releaseKeyFile() = relStore?.let { layout.projectDirectory.file(it).asFile }
val haveReleaseKey: Boolean = !relStore.isNullOrBlank() && !relPass.isNullOrBlank() &&
    !relAlias.isNullOrBlank() && !relKeyPass.isNullOrBlank() && releaseKeyFile()?.exists() == true

android {
    namespace = "com.sakib.callrecorder"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sakib.callrecorder"
        minSdk = 29
        targetSdk = 35
        versionCode = 36
        versionName = "1.5.11"
    }

    signingConfigs {
        if (haveReleaseKey) {
            create("release") {
                storeFile = releaseKeyFile()
                storePassword = relPass
                keyAlias = relAlias
                keyPassword = relKeyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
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

// A release build without the release key and its passwords fails here. It never falls back to the
// debug key, and an unsigned APK is never produced for a release task.
gradle.taskGraph.whenReady {
    val wantsRelease = allTasks.any { t ->
        val n = t.name
        n == "assembleRelease" || n == "bundleRelease" ||
            n == "packageRelease" || n == "signRelease"
    }
    if (wantsRelease && !haveReleaseKey) {
        val missing = listOf(
            "RELEASE_STORE_FILE" to relStore,
            "RELEASE_STORE_PASSWORD" to relPass,
            "RELEASE_KEY_ALIAS" to relAlias,
            "RELEASE_KEY_PASSWORD" to relKeyPass
        ).filter { it.second.isNullOrBlank() }.map { it.first }
        val reason = if (missing.isNotEmpty()) {
            "Missing: " + missing.joinToString(", ")
        } else {
            "The keystore file RELEASE_STORE_FILE does not exist."
        }
        throw GradleException("Release signing is not set up, so the release build is stopped. " + reason)
    }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // The app's own ADB client: pairs with this phone's Wireless debugging and opens a shell as
    // uid 2000, so method D works without the Shizuku app. Apache-2.0.
    implementation("com.flyfishxu:kadb:1.3.0")
    implementation("com.squareup.okio:okio:3.18.2")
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
