import java.io.File
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

plugins {
    id("com.android.application")
    // AGP 8.13.2 (needed by the BlackBox engine): Kotlin is NOT built in, so the plugin is applied.
    // (With AGP 9 this line must be removed again.)
    id("org.jetbrains.kotlin.android")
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

    // BlackBox needs the native libs extracted to disk (also android:extractNativeLibs in the manifest)
    packaging {
        jniLibs {
            useLegacyPackaging = true
            // :j2me (ndk-build, c++_shared) / ffmpeg-kit / oboe each bring a libc++_shared.so
            pickFirsts += "**/libc++_shared.so"
            // :j2me (Oboe from the Prefab package) and ffmpeg-kit / other libraries may each ship liboboe.so: one copy is kept
            pickFirsts += "**/liboboe.so"
            // :clonelib ships the native libraries of the decompiled clone app (arm64-v8a only). Several of them (libmmkv.so from :seal, libc++_shared.so ...) exist in other modules too:
            // without pickFirst the packaging step stops with "More than one file was found with OS independent path". The list is read from the folder, so nothing is typed by hand.
            // If one library of :seal misbehaves afterwards (MMKV version mismatch), remove that name from the CloneApp lib folder instead of changing this block.
            fileTree(rootProject.file("clonelib-repo/clonelib/decompiled/lib")) { include("**/*.so") }
                .files.map { it.name }.distinct().forEach { pickFirsts += "**/$it" }
        }
        // :seal (Seal's libraries ship duplicate licence files; upstream excludes the same two)
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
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
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    // BlackBox virtual-space engine (parallel apps)
    implementation(project(":Bcore"))
    // Built-in YouTube app (package com.srizwan.YouTube)
    implementation(project(":youtube"))
    // Glass video player + built-in Video app (package com.srizwan.video), used by the File Manager
    implementation(project(":video"))
    // Glass Gallery + built-in Gallery app (package com.srizwan.gallery), used by the File Manager for images
    implementation(project(":gallery"))
    // Built-in Camera app (package com.srizwan.camera): Start menu, Home icon, rizwans2://camera, Browser camera
    implementation(project(":camera"))
    // Own Open with / Share sheets and file picker (package com.srizwan.chooser)
    implementation(project(":chooser"))
    // J2ME Loader: built-in J2ME app (Java ME games, .jar / .jad), package ru.playsoftware.j2meloader
    implementation(project(":j2me"))
    // PPSSPP: built-in PSP emulator (package org.ppsspp.ppsspp), Start menu, Home icon, rizwans2://ppsspp, File Manager (.iso / .cso / .pbp)
    implementation(project(":ppsspp"))
    // MAME: built-in arcade emulator (MAME4droid, package com.seleuco.mame4droid). Start menu, Home icon and rizwans2://mame (MameLauncher.kt; 64-bit ARM phones only) were added in step 7, see mame/README.md
    implementation(project(":mame"))
    // Seal: built-in video / audio downloader (yt-dlp), package com.junkfood.seal. Part 3: the module is wired in; start-up code (part 4), manifest (part 5) and the Start menu / Home / deep-link hooks (part 6) follow, see seal/README.md
    implementation(project(":seal"))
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
    // Clone App: decompiled com.pengyou.cloneapp as a library (res, assets, .so, manifest; its classes come from the ORIGINAL dex, see cloneInjectOriginalDex at the end of this file).
    // Opened from Start menu > user menu > "Clone App", CloneAppLauncher.kt. See docs/CLONELIB.md
    // Declared LAST on purpose: when two libraries define the same resource the one listed first wins, and the clone's res (apktool merged copies of old
    // appcompat / material styles, 541 styles) must never override the host's own libraries.
    implementation(project(":clonelib"))
    // Desugaring for :youtube
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
}

// =====================================================================================================================
// Clone App classes: the ORIGINAL dex files of the clone app go into the apk unchanged (run #11).
// The dex2jar jars of CloneApp are not usable: dex2jar writes `new java/lang/Object` where the R8-optimised original dex has `new-instance Le61;` + `invoke-direct Object.<init>`
// (1491 places in 917 classes), and the app then dies with java.lang.VerifyError (SplashActivity -> BaseActivity.onCreate: 'this' argument Reference java.lang.Object not instance of
// Reference: yt1). decompiled/dex/classes*.dex is what really ran inside the original apk, so it is copied next to the host's own dex files (classesN+1.dex ...).
//   * The host's dex files stay first in the class path, so every class that both sides have (androidx, kotlin, material, okhttp, protobuf ...) is the HOST's version, as before.
//     The clone's R8-renamed classes (default package: yt1, om4, e61 ...) exist only in the clone dex.
//   * Run #12: copying inside mergeDex<Variant> made :app:l8DexDesugarLibRelease fail ("Type androidx.profileinstaller.ProfileInstallReceiver is defined multiple times: classes10.dex, classes3.dex"):
//     the L8 / desugar-library task reads the whole merged dex folder, and the clone dex repeats androidx classes. So the copy now happens LATE, in its own task
//     cloneInjectOriginalDex<Variant>, that runs after l8DexDesugarLib / art-profile tasks and right before package<Variant> (package depends on it). Only debug / release exist here.
//   * dex format 035 / 037 is fine for minSdk 26.
//   * The task fails the build when the clone dex folder is empty or when the dex output folder cannot be found, so a silent "no clone classes" apk cannot happen.
// =====================================================================================================================
val cloneOriginalDexDir = rootProject.file("clonelib-repo/clonelib/decompiled/dex")
val cloneDexNameRegex = Regex("classes(\\d*)\\.dex")
fun cloneDexIndex(name: String): Int = cloneDexNameRegex.matchEntire(name)?.groupValues?.get(1)?.let { if (it.isEmpty()) 1 else it.toInt() } ?: 0

for (variant in listOf("Debug", "Release")) {
    val inject = tasks.register("cloneInjectOriginalDex$variant") {
        group = "clone"
        description = "Adds the original clone dex files to the merged dex folder of $variant, after every task that reads that folder and before package$variant"
        inputs.files(fileTree(cloneOriginalDexDir) { include("classes*.dex") }).withPropertyName("cloneOriginalDex")
        // the folder is changed in place, so this task must always run (also after a build-cache hit of the merge task)
        outputs.upToDateWhen { false }
        // it needs the merged folder; mergeDex<Variant> (release) or mergeProjectDex<Variant> (debug) writes it
        dependsOn(tasks.matching { it.name == "mergeDex$variant" || it.name == "mergeProjectDex$variant" })
        // never before the tasks that read the merged dex folder (L8 desugar library, ART profile tasks)
        mustRunAfter(tasks.matching { it.name == "l8DexDesugarLib$variant" || (it.name.contains("ArtProfile") && it.name.endsWith(variant)) })
        doLast {
            val src = (cloneOriginalDexDir.listFiles() ?: emptyArray())
                .filter { it.isFile && cloneDexNameRegex.matches(it.name) }
                .sortedBy { cloneDexIndex(it.name) }
            if (src.isEmpty()) throw GradleException(
                "No classes*.dex in ${cloneOriginalDexDir.path}. The CI must check out Rizwan-loveme/CloneApp into clonelib-repo/ first (docs/CLONELIB.md)."
            )
            val mergeTask = project.tasks.findByName("mergeDex$variant") ?: project.tasks.findByName("mergeProjectDex$variant")
                ?: throw GradleException("cloneInjectOriginalDex$variant: no mergeDex$variant / mergeProjectDex$variant task")
            val outDir = mergeTask.outputs.files.files.firstOrNull { it.isDirectory && (it.listFiles() ?: emptyArray()).any { f -> cloneDexNameRegex.matches(f.name) } }
                ?: throw GradleException("cloneInjectOriginalDex$variant: ${mergeTask.name} has no output folder with classes*.dex (outputs: ${mergeTask.outputs.files.files})")
            // guard: never add the clone dex twice to one folder
            val have = (outDir.listFiles() ?: emptyArray()).filter { cloneDexNameRegex.matches(it.name) }
            val first = src.first()
            if (have.any { it.length() == first.length() && it.readBytes().contentEquals(first.readBytes()) }) {
                logger.lifecycle("cloneInjectOriginalDex$variant: ${outDir.path} already has the clone dex, nothing to do")
                return@doLast
            }
            var next = (have.maxOfOrNull { cloneDexIndex(it.name) } ?: 0) + 1
            for (f in src) {
                val target = File(outDir, if (next == 1) "classes.dex" else "classes$next.dex")
                Files.copy(f.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                next++
            }
            logger.lifecycle("cloneInjectOriginalDex$variant: ${src.size} clone dex file(s) added to ${outDir.path} (after the host's ${have.size})")
        }
    }
    tasks.matching { it.name == "package$variant" }.configureEach { dependsOn(inject) }
}

// Clone App classes, safety net (run #13: the installed apk crashed at start with
//   ClassNotFoundException: com.bly.chaos.plugin.hook.android.content.provider.StubBadgeProvider  (declared in :clonelib's manifest, the class is in CloneApp's classes.dex)).
// cloneInjectOriginalDex<Variant> above should put the clone dex into the apk, but nothing proved that it really did. This hook runs right AFTER package<Variant> and looks INSIDE the finished apk:
//   * some classes*.dex of the apk contains the probe class  -> fine, only a log line.
//   * no dex has it and the apk is unsigned (release as built by CI, signing happens later in the workflow) -> the clone dex files are added to the apk as classesN+1.dex ... right here,
//     then the apk is checked again.
//   * no dex has it and the apk is already signed (debug) -> the build FAILS with a clear message (changing a signed apk would break its signature).
//   * still missing after the repair -> the build FAILS. A "build ok, crash at start" apk can no longer come out of this project.
// (Build error of run #13b: inside a Gradle Kotlin script "java.net.URI" / "java.nio..." is read as the `java` extension -> "Unresolved reference: net / nio", so these classes are imported at the top of the file.)
val cloneProbeClass = "Lcom/bly/chaos/plugin/hook/android/content/provider/StubBadgeProvider;".toByteArray(Charsets.ISO_8859_1)

fun cloneBytesContain(hay: ByteArray, needle: ByteArray): Boolean {
    if (needle.isEmpty() || hay.size < needle.size) return false
    val first = needle[0]
    var i = 0
    val last = hay.size - needle.size
    while (i <= last) {
        if (hay[i] == first) {
            var j = 1
            while (j < needle.size && hay[i + j] == needle[j]) j++
            if (j == needle.size) return true
        }
        i++
    }
    return false
}

for (variant in listOf("Debug", "Release")) {
    tasks.matching { it.name == "package$variant" }.configureEach {
        doLast {
            val apks = outputs.files.files.flatMap { f ->
                if (f.isDirectory) f.walkTopDown().filter { it.isFile && it.name.endsWith(".apk") }.toList() else listOf(f)
            }.filter { it.isFile && it.name.endsWith(".apk") }
            if (apks.isEmpty()) throw GradleException("cloneVerify$variant: package$variant produced no .apk (outputs: ${outputs.files.files})")
            for (apk in apks) {
                val uri = URI.create("jar:" + apk.toURI())
                FileSystems.newFileSystem(uri, mapOf("create" to "false")).use { fs ->
                    fun apkDex(): List<Path> = Files.list(fs.getPath("/")).use { s ->
                        s.filter { cloneDexNameRegex.matches(it.fileName.toString()) }.toList()
                    }.sortedBy { cloneDexIndex(it.fileName.toString()) }
                    fun hasProbe(): Boolean = apkDex().any { cloneBytesContain(Files.readAllBytes(it), cloneProbeClass) }

                    if (hasProbe()) {
                        logger.lifecycle("cloneVerify$variant: ${apk.name} has the clone classes (${apkDex().size} dex files) - ok")
                        return@use
                    }
                    val signed = Files.exists(fs.getPath("/META-INF")) && Files.list(fs.getPath("/META-INF")).use { s ->
                        s.anyMatch { val n = it.fileName.toString().uppercase(); n.endsWith(".RSA") || n.endsWith(".DSA") || n.endsWith(".EC") || n.endsWith(".SF") }
                    }
                    if (signed) {
                        throw GradleException("cloneVerify$variant: ${apk.name} is signed and none of its ${apkDex().size} dex files has StubBadgeProvider, so the clone dex was not injected. " +
                            "Build release (assembleRelease, unsigned) or check cloneInjectOriginalDex$variant in the log.")
                    }
                    val src = (cloneOriginalDexDir.listFiles() ?: emptyArray())
                        .filter { it.isFile && cloneDexNameRegex.matches(it.name) }
                        .sortedBy { cloneDexIndex(it.name) }
                    if (src.isEmpty()) throw GradleException("cloneVerify$variant: no classes*.dex in ${cloneOriginalDexDir.path}, cannot repair ${apk.name}")
                    var next = (apkDex().maxOfOrNull { cloneDexIndex(it.fileName.toString()) } ?: 0) + 1
                    logger.lifecycle("cloneVerify$variant: WARNING ${apk.name} had no clone classes after package$variant; adding ${src.size} clone dex file(s) from classes${next}.dex")
                    for (f in src) {
                        val name = if (next == 1) "classes.dex" else "classes$next.dex"
                        Files.copy(f.toPath(), fs.getPath("/$name"), StandardCopyOption.REPLACE_EXISTING)
                        next++
                    }
                    if (!hasProbe()) throw GradleException("cloneVerify$variant: ${apk.name} still has no StubBadgeProvider after the repair; the CloneApp dex does not contain it")
                    logger.lifecycle("cloneVerify$variant: repaired ${apk.name}, now ${apkDex().size} dex files")
                }
            }
        }
    }
}
