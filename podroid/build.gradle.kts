// Podroid (https://github.com/ExTV/Podroid, GPL-2.0-or-later) rootless Podman / Alpine Linux micro-VM (QEMU, AVF or UML) as an Android library, package com.excp.podroid
// (upstream kept). The built-in "Podroid" app. Pinned in UPSTREAM_VERSION (source commit) + RELEASE_TAG (release whose prebuilt VM files are used),
// see ../NOTICE-Podroid.md and README.md.
// The sources are NOT in the project zip: tools/fetch-upstream.sh (run from settings.gradle.kts and CI) fetches them into upstream/ and prepare-upstream.py patches them.
// Upstream builds its kernel, rootfs, QEMU and UML with Docker (build-all.sh). They are not built here: tools/fetch-native.py takes the same files out of the
// official release APK (RELEASE_TAG) into upstream/jniLibs and upstream/assets.
//
// Differences from upstream's app/build.gradle.kts:
//   * application -> library; hand-written manifest (no launcher icon; every component runs in its own process ":podroid")
//   * Hilt with kapt (as :fulguris and :app) instead of KSP; Hilt 2.60.1, Kotlin 2.4.20 (upstream: Hilt 2.59.2, Kotlin 2.2.21)
//   * minSdk 26, compileSdk 37, Java 21, arm64-v8a only (the VM files are AArch64)
//   * the terminal modules are :podroid-terminal-emulator and :podroid-terminal-view (their sources are fetched with Podroid)
//   * resources prefixed "pd_", assets under "podroid/", own FileProvider / provider authorities, no in-app update check (all in prepare-upstream.py)
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("kotlin-kapt")
    id("com.google.dagger.hilt.android")
}

// Must equal :app's applicationId (BuildConfig.APPLICATION_ID is shown in Podroid's diagnostic log).
val hostApplicationId = "com.srizwan.win11"

android {
    namespace = "com.excp.podroid"
    compileSdk = 37

    defaultConfig {
        minSdk = 26

        // upstream's values (a library has none of its own)
        buildConfigField("String", "QEMU_VERSION", "\"11.1.2\"")
        buildConfigField("String", "VERSION_NAME", "\"1.3.0\"")
        buildConfigField("int", "VERSION_CODE", "34")
        buildConfigField("String", "APPLICATION_ID", "\"$hostApplicationId\"")
    }

    sourceSets {
        getByName("main") {
            // src/main (manifest, PodroidInit.kt, PodroidFileProvider.kt) + the fetched upstream sources
            java.srcDirs("upstream/app/src/main/java")
            res.srcDirs("upstream/app/src/main/res")
            // kernel, initrd, rootfs (from the release APK) + upstream's qemu / fonts / colors, all under assets/podroid/
            assets.srcDirs("upstream/assets")
            // QEMU, slirp, UML, bridge and launcher (from the release APK); QEMU is run as a file, :app packages native libs extracted
            jniLibs.srcDirs("upstream/jniLibs")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        // as upstream: KT-73255 annotation targets, and no warnings from the vendored sources
        freeCompilerArgs.addAll("-Xannotation-default-target=param-property", "-nowarn")
    }
}

kapt {
    correctErrorTypes = true
}

// versions as in upstream's gradle/libs.versions.toml (Gradle raises them if another module needs newer)
dependencies {
    implementation(project(":podroid-terminal-emulator"))
    implementation(project(":podroid-terminal-view"))

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")

    implementation(platform("androidx.compose:compose-bom:2026.03.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.navigation:navigation-compose:2.9.7")

    val dagger = "2.60.1"
    implementation("com.google.dagger:hilt-android:$dagger")
    kapt("com.google.dagger:hilt-compiler:$dagger")
    implementation("androidx.hilt:hilt-navigation-compose:1.3.0")

    implementation("androidx.datastore:datastore-preferences:1.2.1")

    // exempts the process from Android 14+ reflection filtering (AVF @SystemApi calls)
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
}
