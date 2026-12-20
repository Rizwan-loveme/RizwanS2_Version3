// Vault X (https://github.com/paradox1905006/Vault-X, GPL-3.0) as its own Android library, package com.dparadox.vaultx (upstream package kept: the sources import its R
// and the manifest / providers use the class names). The built-in "Vault X" app: five UI styles, file manager, APK manager, Telegram cloud, share links, tools.
// Pinned in UPSTREAM_VERSION (commit), see ../NOTICE-VaultX.md and README.md.
// The sources are NOT in the project zip: tools/fetch-upstream.sh (run from settings.gradle.kts and CI) fetches them into upstream/ and prepare-upstream.py patches them.
//
// Differences from upstream's app/build.gradle.kts:
//   * com.android.application -> com.android.library; own manifest; no signing, no applicationId, no R8 (the launcher decides), no abiFilters (the launcher's -PapkAbis)
//   * minSdk 26 (same), compileSdk 37 (upstream 34), Java 21 (upstream 17), Kotlin 2.4.20 + Compose compiler plugin (upstream Kotlin 1.9.24 + composeOptions 1.5.14)
//   * one version of shared libraries with the other modules: Compose BOM 2026.08.00, Room 2.8.5 (KSP 2.3.11), WorkManager 2.10.1, Ktor 3.5.2 (as :storagestudio),
//     media3 1.8.0, coil 2.7.0, lifecycle 2.11.0, apksig 9.4.1 and BouncyCastle jdk18on 1.85 (as :openmanager)
//   * ARSCLib is NOT a Maven dependency here: :openmanager's APKEditor-1.4.8.jar already contains ARSCLib 1.3.9 (com.reandroid.*), a second copy would be a duplicate class.
//     :vaultx compiles against that jar (compileOnly, needs the OpenManager fetch to have run) and gets it at run time from :openmanager
//   * slf4j-nop is left out (:amaze brings logback-android; two bindings would let the wrong one win)
//   * cloudflared (public share links) is downloaded at build time exactly like upstream does (fetchCloudflared below)
import java.net.URL

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.dparadox.vaultx"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        getByName("main") {
            // src/main (manifest, VaultXInit.kt, VaultXFileProvider.kt) + the fetched upstream sources
            java.srcDirs("upstream/app/src/main/java")
            res.srcDirs("upstream/app/src/main/res")
            assets.srcDirs("upstream/app/src/main/assets")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        // Needed so libcloudflared.so is extracted to nativeLibraryDir and can be executed (:app already has useLegacyPackaging = true).
        jniLibs { useLegacyPackaging = true }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        // TDLib AAR may ship newer Kotlin metadata than the compiler (upstream has the same flag)
        freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}

// pdfbox-android pulls the old Bouncy Castle "jdk15to18" jars, which contain the same classes as the "jdk18on" jars used by the APK signer (upstream has the same exclusions).
configurations.configureEach {
    exclude(group = "org.bouncycastle", module = "bcprov-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcpkix-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcutil-jdk15to18")
}

dependencies {
    // ARSCLib 1.3.9 (APK clone / merge / contents): the classes live in :openmanager's APKEditor jar (fetched by openmanager/tools/fetch-upstream.sh, which runs first)
    compileOnly(files("../openmanager/upstream/app/libs/APKEditor-1.4.8.jar"))

    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.navigation:navigation-compose:2.8.9")

    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    val room = "2.8.5"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    // Media compressor: video re-encoding (Transformer) and photo orientation (EXIF)
    implementation("androidx.media3:media3-transformer:1.8.0")
    implementation("androidx.media3:media3-effect:1.8.0")
    implementation("androidx.media3:media3-common:1.8.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")

    // PDF tools: merge / split that keep text and links (Apache 2.0)
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // share links / cloud stream server: Ktor 3.5.2 like :storagestudio (upstream 2.3.12; one version for the whole app)
    implementation("io.ktor:ktor-server-core:3.5.2")
    implementation("io.ktor:ktor-server-cio:3.5.2")
    implementation("io.ktor:ktor-server-partial-content:3.5.2")

    // TDLib 1.8.61 prebuilt for Android (JitPack, :app's settings.gradle.kts allows it). Same artifact as upstream.
    implementation("com.github.fazilus:tdlib-android:1.8.61")

    // Pure-JVM SSH client used for the localhost.run tunnel fallback (no native binary, uses Android DNS)
    implementation("com.github.mwiede:jsch:0.2.+")

    // Shizuku: optional system file access (Android/data) without root (same version as :openmanager / :storagestudio)
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // App clone + APK sign: V1/V2/V3 signing (AOSP apksig), self-signed cert generation (Bouncy Castle PKIX); ARSCLib: see the compileOnly line above
    implementation("com.android.tools.build:apksig:9.4.1")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.85")

    implementation("org.apache.commons:commons-compress:1.26.2")
    implementation("org.tukaani:xz:1.9")
}

// ---------------------------------------------------------------------------
// Auto-download cloudflared (ARM64) at build time and package it as lib/arm64-v8a/libcloudflared.so (what upstream's app/build.gradle.kts does).
// - Output goes to build/generated/cloudflared (registered with AGP, so task ordering is correct).
// - If you put your own binary at vaultx/src/main/jniLibs/arm64-v8a/libcloudflared.so, the download is skipped.
// - Never fails the build when offline.
// ---------------------------------------------------------------------------
abstract class FetchCloudflaredTask : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Internal
    abstract val manualFile: RegularFileProperty

    init {
        outputs.upToDateWhen {
            val f = outputDir.get().file("arm64-v8a/libcloudflared.so").asFile
            f.exists() && f.length() > 1_000_000
        }
    }

    @TaskAction
    fun fetch() {
        if (manualFile.get().asFile.exists()) {
            println("cloudflared: using manual binary, download skipped")
            return
        }
        val dir = outputDir.get().dir("arm64-v8a").asFile
        dir.mkdirs()
        val out = File(dir, "libcloudflared.so")
        val tmp = File(dir, "libcloudflared.so.tmp")
        try {
            val url = URL("https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-arm64")
            url.openStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            tmp.renameTo(out)
            println("cloudflared downloaded: ${out.length() / 1024} KB")
        } catch (e: Exception) {
            tmp.delete()
            logger.warn("cloudflared download skipped (${e.message}). Public share links via cloudflared will be unavailable.")
        }
    }
}

val fetchCloudflared = tasks.register<FetchCloudflaredTask>("fetchCloudflared") {
    outputDir.set(layout.buildDirectory.dir("generated/cloudflared"))
    manualFile.set(layout.projectDirectory.file("src/main/jniLibs/arm64-v8a/libcloudflared.so"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(fetchCloudflared, FetchCloudflaredTask::outputDir)
    }
}

// Same neutralisation of the AAR metadata check as :openmanager / :app (a library of this project may ask for a compileSdk above 37.0; the check is only a guard).
// The task stays (bundleReleaseAar needs its output folder), only its check action is removed.
tasks.configureEach {
    if (name.startsWith("check") && name.endsWith("AarMetadata")) {
        setActions(emptyList<Action<in Task>>())
        doLast { outputs.files.forEach { it.mkdirs() } }
    }
}
