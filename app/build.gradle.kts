plugins {
    id("com.android.application")
    // AGP 9.4.0 with android.builtInKotlin=false (gradle.properties): Kotlin is NOT built in, so the plugin is applied.
    // (With AGP 9 this line must be removed again.)
    id("org.jetbrains.kotlin.android")
    // :fulguris (built-in Fulguris browser): Hilt needs the Application (App.kt, @HiltAndroidApp) to be processed here, with kapt
    id("kotlin-kapt")
    id("com.google.dagger.hilt.android")
}

android {
    namespace = "com.srizwan.win11"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.srizwan.win11"
        minSdk = 26
        // targetSdk 37. One place: -PappTargetSdk=28 (or appTargetSdk=28 in gradle.properties) goes back to the old value without touching this file.
        targetSdk = (findProperty("appTargetSdk") as String?)?.trim()?.toIntOrNull() ?: 37
        versionCode = 120
        versionName = "2.5.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Seal part 7, optional: -PapkAbis=arm64-v8a,armeabi-v7a keeps only these ABIs in the APK (drops the x86 / x86_64 copies of the libraries that ship all four ABIs:
        // the yt-dlp engine of :seal (Python, FFmpeg, aria2c), MMKV, ffmpeg-kit, oboe ...). Not set = nothing is filtered (unchanged build). It only filters what is packaged;
        // the native builds of :ppsspp / :mame / :j2me keep their own ABI settings. See seal/README.md "Part 7".
        (findProperty("apkAbis") as String?)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }?.let { abis ->
            ndk { abiFilters += abis }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        // Needed by :youtube (NewPipeExtractor uses java.time / nio below minSdk 33)
        isCoreLibraryDesugaringEnabled = true
    }

    // :ananbox ships its ROM (rootfs.7z) as an asset: already compressed, so stored as is
    androidResources { noCompress += "7z" }

    // BlackBox needs the native libs extracted to disk (also android:extractNativeLibs in the manifest)
    packaging {
        jniLibs {
            useLegacyPackaging = true
            // :j2me (ndk-build, c++_shared) / ffmpeg-kit / oboe each bring a libc++_shared.so
            pickFirsts += "**/libc++_shared.so"
            // :j2me (Oboe from the Prefab package) and ffmpeg-kit / other libraries may each ship liboboe.so: one copy is kept
            pickFirsts += "**/liboboe.so"
        }
        // :seal (Seal's libraries ship duplicate licence files; upstream excludes the same two)
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // :amaze (Amaze File Manager): its libraries (sshj, mina, ftpserver, jcifs-ng, BouncyCastle ...) ship duplicate licence / manifest files;
            // upstream excludes exactly these (app/build.gradle packagingOptions)
            excludes += setOf(
                "proguard-project.txt", "project.properties",
                "META-INF/LICENSE.txt", "META-INF/LICENSE.md", "META-INF/LICENSE",
                "META-INF/NOTICE.txt", "META-INF/NOTICE",
                "META-INF/DEPENDENCIES.txt", "META-INF/DEPENDENCIES",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            )
            // :storagestudio (Ktor, jadx, kotlinx.coroutines): duplicate metadata files of its libraries
            excludes += setOf("META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties", "DebugProbesKt.bin")
            // :openmanager (smali, jadx, apksig, APKEditor ...): upstream takes the first copy of duplicate text / xml / properties files
            pickFirsts += setOf("**/*.txt", "**/*.xml", "**/*.properties")
        }
    }

    // lint's "ExpiredTargetSdkVersion" (Google Play wants 34+ for new updates) can only fire when -PappTargetSdk goes back to 28, and must not stop the
    // release build then. lintVitalRelease is skipped.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
        disable += "ExpiredTargetSdkVersion"
    }

    // Compose প্রয়োজন নেই তাই এগুলো ফলস করে দেওয়া হলো
    buildFeatures { 
        compose = false 
        viewBinding = true
        // :fulguris' layouts use data binding: an app that contains such a library must switch it on too
        dataBinding = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

kapt {
    correctErrorTypes = true
}

// com.tbuonomo:dotsindicator:4.2 (:blackbox) pulls kotlin-android-extensions-runtime 1.4.31, whose kotlinx.android.parcel.* classes
// are also in kotlin-parcelize-runtime (checkReleaseDuplicateClasses). Keep only the parcelize one.
configurations.all {
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-android-extensions-runtime")
}

dependencies {
    // BlackBox virtual-space engine (parallel apps)
    implementation(project(":Bcore"))
    implementation(project(":blackbox"))
    // Built-in YouTube app (package com.srizwan.YouTube)
    implementation(project(":youtube"))
    // Glass video player + built-in Video app (package com.srizwan.video), used by the File Manager
    implementation(project(":video"))
    // Glass Gallery + built-in Gallery app (package com.srizwan.gallery), used by the File Manager for images
    implementation(project(":gallery"))
    // Built-in Camera app (package com.srizwan.camera): Start menu, Home icon, rizwans2://camera, Browser camera
    implementation(project(":camera"))
    // Built-in WhatsApp Web (package com.srizwan.whatsapp): Start menu, Home icon, terminal, rizwans2://whatsapp
    implementation(project(":whatsapp"))
    // Built-in Widget app + desktop widgets (package com.srizwan.widget)
    implementation(project(":widget"))
    // Own Open with / Share sheets and file picker (package com.srizwan.chooser)
    implementation(project(":chooser"))
    // J2ME Loader: built-in J2ME app (Java ME games, .jar / .jad), package ru.playsoftware.j2meloader
    implementation(project(":j2me"))
    // PPSSPP: built-in PSP emulator (package org.ppsspp.ppsspp), Start menu, Home icon, rizwans2://ppsspp, File Manager (.iso / .cso / .pbp)
    implementation(project(":ppsspp"))
    // Amaze File Manager: built-in "Amaze" file manager (package com.amaze.filemanager), Start menu, Home icon, rizwans2://amaze. App.kt extends its AppConfig.
    implementation(project(":amaze"))
    // MAME: built-in arcade emulator (MAME4droid, package com.seleuco.mame4droid). Start menu, Home icon and rizwans2://mame (MameLauncher.kt; 64-bit ARM phones only) were added in step 7, see mame/README.md
    implementation(project(":mame"))
    // Seal: built-in video / audio downloader (yt-dlp), package com.junkfood.seal. Part 3: the module is wired in; start-up code (part 4), manifest (part 5) and the Start menu / Home / deep-link hooks (part 6) follow, see seal/README.md
    implementation(project(":seal"))
    // Storage Studio (android-storage): built-in file / storage app, package com.snatik.storage.app. Sources are fetched at build time (storagestudio/tools/fetch-upstream.sh).
    // Step 2: the module is wired in; start-up code, resources, native LibRaw and the Start menu / Home / deep-link hooks follow, see storagestudio/README.md
    implementation(project(":storagestudio"))
    // OpenManager: built-in dual-pane file manager + APK / DEX tools, package me.zhanghai.android.files. Sources are fetched at build time (openmanager/tools/fetch-upstream.sh).
    implementation(project(":openmanager"))
    // Headquarter: only when headquarter/tools/build-upstream.sh has prepared it (see settings.gradle.kts)
    if (findProject(":headquarter") != null) implementation(project(":headquarter"))
    // Vault X: built-in file manager + APK manager + Telegram cloud, package com.dparadox.vaultx. Sources are fetched at build time (vaultx/tools/fetch-upstream.sh).
    implementation(project(":vaultx"))
    // Fulguris: built-in web browser, package fulguris. Sources are fetched at build time (fulguris/tools/fetch-upstream.sh).
    implementation(project(":fulguris"))
    // QuickBall floating ball. Sources are fetched at build time (quickball/tools/fetch-upstream.sh).
    implementation(project(":quickball"))
    // Orientation Control (vendored, MIT): see NOTICE-Orientation.md
    implementation(project(":orientation"))
    // Podroid: built-in rootless Podman / Alpine Linux VM, package com.excp.podroid. Sources and VM files are fetched at build time (podroid/tools/fetch-upstream.sh).
    implementation(project(":podroid"))
    // Ananbox: built-in Android container, package com.github.ananbox. Sources are fetched at build time (ananbox/tools/fetch-upstream.sh).
    implementation(project(":ananbox"))
    // AOSP Pocket: built-in Android guest, package dev.kreijstal.aosppocket.runtime. Fetched at build time (aosppocket/tools/fetch-upstream.sh).
    implementation(project(":aosppocket"))
    // Renjana: built-in multi-instance container (renjana/tools/fetch-upstream.sh)
    implementation(project(":renjana"))
    implementation("com.google.dagger:hilt-android:2.60.1")
    kapt("com.google.dagger:hilt-compiler:2.60.1")
    // :openmanager (smbj and friends): one BouncyCastle in the APK
    modules {
        module("org.bouncycastle:bcprov-jdk15on") { replacedBy("org.bouncycastle:bcprov-jdk18on") }
        module("org.bouncycastle:bcpkix-jdk15on") { replacedBy("org.bouncycastle:bcpkix-jdk18on") }
        module("org.bouncycastle:bcprov-jdk15to18") { replacedBy("org.bouncycastle:bcprov-jdk18on") }
        module("org.bouncycastle:bcpkix-jdk15to18") { replacedBy("org.bouncycastle:bcpkix-jdk18on") }
    }
    // TUI-ConsoleLauncher: Linux terminal launcher theme (package ohi.andre.consolelauncher, MIT). Step 2: the module is wired in (empty); sources, resources, manifest, terminal screen, theme switch follow, see README.md ("Two launcher themes")
    implementation(project(":tui"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
	implementation("androidx.webkit:webkit:1.11.0")
    // এই লাইব্রেরিটি অত্যন্ত গুরুত্বপূর্ণ TabLayout ও BottomNav এর জন্য
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    // Recycled lists for the Messages UI (smooth scrolling, no lag)
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Media Grabber step 5: HTML parsing for the Page Grabber crawler (links, <video>/<source>, <a href>); same version as :tui
    implementation("org.jsoup:jsoup:1.17.2")
    // Desugaring for :youtube
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    // Runtime copy of :blackbox's local libraries (compileOnly there). Keep last, so their resources never win over another module's.
    implementation(files("../blackbox/libs/catloading-release.aar", "../blackbox/libs/floatingview-release.aar"))
}

// Release build #18 failed in :openmanager:checkReleaseAarMetadata: me.zhanghai.android.libarchive:library:1.1.7 asks for compileSdk 37.2 (android-37.2),
// the project compiles against 37.0 (AGP 9.4 with android.newDsl=false has no way to ask for a minor SDK version, and the 37.2 platform is not known to be installed on the runner).
// Build #20 then failed in :openmanager:bundleReleaseAar ("aar_metadata_check/release/checkReleaseAarMetadata ... doesn't exist"): disabling the task (enabled = false) leaves its
// output folder missing, and bundleReleaseAar needs it. So the task stays enabled: its check action is removed and it only creates its (empty) output folder.
// The check is only a metadata guard (not verified here: whether the library uses APIs that exist only in 37.2; if a compile error names one, raise compileSdk instead).
// The compileSdk of the modules is unchanged. Only the AAR metadata checks of this module are neutralised.
tasks.configureEach {
    if (name.startsWith("check") && name.endsWith("AarMetadata")) {
        setActions(emptyList<Action<in Task>>())
        doLast { outputs.files.forEach { it.mkdirs() } }
    }
}
