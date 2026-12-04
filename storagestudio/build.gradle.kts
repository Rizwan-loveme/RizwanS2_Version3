// Storage Studio (android-storage) as its own Android library, package com.snatik.storage.app (upstream package kept: the sources import its R / BuildConfig).
// Upstream: https://github.com/sromku/android-storage, pinned in UPSTREAM_VERSION (commit), Apache-2.0, see NOTICE-StorageStudio.md.
// The sources are NOT in the project: tools/fetch-upstream.sh (run from settings.gradle.kts) fetches them into upstream/ and tools/prepare-upstream.py patches them.
//
// Upstream is nine Gradle modules (:storage, :core:fs, :core:shell, :core:apps, :core:data, :core:intents, :core:capture, :core:net and the :app); here ONE library
// module compiles all of them (the packages com.snatik.storage, com.snatik.storage.core.* and com.snatik.storage.app do not overlap), the same way :amaze does.
// Differences from upstream's build files (version catalog, application module):
//   * com.android.application -> com.android.library (the Win11 :app is the only application); no signing, no keystore.properties, no maven-publish
//   * minSdk 28 like upstream; :app (minSdk 26) overrides the manifest merger check and the app is only started on API 28+ (StorageStudioInit, step 3)
//   * Java 21 like the other modules (upstream: 17), Kotlin 2.4.20 / AGP 9.4.0 / KSP 2.3.11 like upstream (root build file)
//   * versions inline (this project has no version catalog); the list is upstream's libs.versions.toml, changes are marked "differs"
//   * the native RAW pipeline (upstream/app/src/main/cpp: rawdev.cpp JNI + LibRaw, CMake 3.22.1) is built here (step 4) with the project's NDK (ext.ndkVer in the root build file; upstream: 28.2),
//     arm64-v8a only by default like :ppsspp / :mame (upstream: arm64-v8a + x86_64); -PstoragestudioAbis=arm64-v8a,armeabi-v7a,x86_64 builds more (at least one ABI is required).
//     RawDeveloper loads "rawdev" inside runCatching, so on an ABI without the library only RAW developing is missing, the rest of the app works
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// ABIs of the native RAW library (librawdev.so). Default arm64-v8a; the packaged ABIs of the whole APK are still filtered by :app (-PapkAbis).
val storagestudioAbis = ((findProperty("storagestudioAbis") as String?) ?: "arm64-v8a")
    .split(",").map { it.trim() }.filter { it.isNotEmpty() }
    .also { require(it.isNotEmpty()) { "storagestudioAbis must list at least one ABI (default arm64-v8a)" } }

android {
    // The Kotlin sources import com.snatik.storage.app.R and com.snatik.storage.app.BuildConfig, so the namespace stays upstream's app namespace.
    namespace = "com.snatik.storage.app"
    compileSdk = 37
    // Same NDK as :Bcore / :j2me / :ppsspp / :mame (one NDK for the whole project)
    ndkVersion = rootProject.extra["ndkVer"] as String

    defaultConfig {
        // upstream's value. :app has minSdk 26, so :app's manifest carries <uses-sdk tools:overrideLibrary="com.snatik.storage.app"/>; StorageStudioInit.isSupported (API 28+) gates the start-up
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
        // TransferHub.kt reads BuildConfig.VERSION_NAME (upstream: the application's versionName); a library has no such field, so it is defined here.
        buildConfigField("String", "VERSION_NAME", "\"0.1.0\"")

        ndk {
            abiFilters += storagestudioAbis
        }
        externalNativeBuild {
            cmake {
                abiFilters += storagestudioAbis
                cppFlags += "-std=c++17"
                // upstream's defaults (platform = minSdk, static libc++: librawdev.so is self-contained, no libc++_shared.so clash with :ppsspp / :j2me / ffmpeg-kit)
                arguments += listOf("-DANDROID_PLATFORM=android-28", "-DANDROID_STL=c++_static")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("upstream/app/src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // The upstream sources of all nine modules, compiled together. The module's own src/main holds the manifest, ss_ resources and small Win11 classes.
    sourceSets {
        getByName("main") {
            java.srcDirs(
                "upstream/storage/src/main/kotlin",
                "upstream/core/fs/src/main/kotlin",
                "upstream/core/shell/src/main/kotlin",
                "upstream/core/apps/src/main/kotlin",
                "upstream/core/data/src/main/kotlin",
                "upstream/core/intents/src/main/kotlin",
                "upstream/core/capture/src/main/kotlin",
                "upstream/core/net/src/main/kotlin",
                "upstream/app/src/main/kotlin"
            )
            res.srcDirs("upstream/app/src/main/res")
            assets.srcDirs("upstream/app/src/main/assets")
        }
    }

    // Media3 Transformer / CompositionPlayer are entirely annotated @UnstableApi; the video studio opts into them deliberately (same as upstream).
    lint {
        checkReleaseBuilds = false
        abortOnError = false
        disable += "UnsafeOptInUsageError"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

// Room (:core:apps, :core:intents, :core:capture): Kotlin code generation, as upstream's three core modules set it.
ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    // Compose (upstream: BOM 2026.08.00). :seal uses an older alpha BOM; Gradle takes the higher version for the whole app.
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-navigation3:2.11.0")
    implementation("androidx.navigation3:navigation3-runtime:1.1.7")
    implementation("androidx.navigation3:navigation3-ui:1.1.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.exifinterface:exifinterface:1.4.1")

    implementation("io.insert-koin:koin-android:4.2.2")
    implementation("io.insert-koin:koin-androidx-compose:4.2.2")

    implementation("io.coil-kt.coil3:coil-compose:3.6.2")
    implementation("io.coil-kt.coil3:coil-video:3.6.2")
    implementation("io.coil-kt.coil3:coil-gif:3.6.2")

    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    implementation("androidx.media3:media3-transformer:1.8.0")
    implementation("androidx.media3:media3-effect:1.8.0")
    implementation("androidx.media3:media3-common:1.8.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // :core:net (embedded transfer / Agent API server and client)
    implementation("io.ktor:ktor-server-core:3.5.2")
    implementation("io.ktor:ktor-server-cio:3.5.2")
    implementation("io.ktor:ktor-server-content-negotiation:3.5.2")
    implementation("io.ktor:ktor-server-partial-content:3.5.2")
    implementation("io.ktor:ktor-server-auto-head-response:3.5.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.5.2")
    implementation("io.ktor:ktor-client-core:3.5.2")
    implementation("io.ktor:ktor-client-cio:3.5.2")
    implementation("io.ktor:ktor-client-content-negotiation:3.5.2")

    // :core:apps / :core:intents / :core:capture (Room + WorkManager). differs: Room 2.8.5 (upstream 2.8.4), the version :seal and :j2me already use here
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    // :core:shell (Shizuku privileged shell)
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // APK viewer / decompiler and QR code
    implementation("io.github.skylot:jadx-core:1.5.1")
    implementation("io.github.skylot:jadx-dex-input:1.5.1")
    implementation("com.google.zxing:core:3.5.4")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
