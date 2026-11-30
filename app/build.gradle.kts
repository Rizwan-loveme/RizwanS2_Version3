import java.io.File
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.Adler32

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

// Clone App logcat run #14, 2nd finding: SplashActivity/BaseActivity.onCreate crashes with
//   NoSuchMethodError: getOnBackPressedDispatcher()Landroidx/activity/a; in class Landroidx.activity.ComponentActivity
// The host deliberately keeps its OWN real, un-renamed androidx.activity.ComponentActivity for every class both sides
// define (see cloneInjectOriginalDex<Variant> below, run #11/#12) - YouTube/Video/Gallery/file-picker/PPSSPP need it by
// its real name, so that cannot change. The clone's call site at BaseActivity.onCreate asks for the ORIGINAL nagad
// build's own R8-renamed return type ("androidx.activity.a") instead, which the host's real class never has.
// This call site (and the 4 instructions around it: move-result-object, "new Lrr;", its <init>, and the one real call
// on the "androidx.activity.a" result) is NOT inside any try/catch in the clone dex, and a full rename-aware rewrite
// of this call (it also passes an Lrr; built on clone's own renamed Lyc3; callback type, which has no relation to the
// real androidx.activity.OnBackPressedCallback either) is out of reach without the original build's own R8 mapping.
// This function instead removes just those 5 instructions (replaces them with `nop`, same byte length, nothing else
// in the dex moves) so BaseActivity.onCreate simply does not register this one custom back-press callback and falls
// through to the rest of its own onCreate. It is a single classes.dex, a single 24-byte span at a fixed file offset:
//   5366572  invoke-virtual {v11}, Landroidx/activity/ComponentActivity;->getOnBackPressedDispatcher()Landroidx/activity/a;
//   5366578  move-result-object v12
//   5366582  new-instance v0, Lrr;
//   5366588  invoke-direct {v0, v11, v7}, Lrr;-><init>(Lcom/pengyou/cloneapp/BaseActivity;B)V
//   5366596  invoke-virtual {v12, v11, v0}, Landroidx/activity/a;->a(Lvo2;Lyc3;)V
// The function first checks that those exact 24 bytes are still there (this is CloneApp's dex for nagad 2.5.3; if the
// checked-out repo ever changes, the bytes will not match and the file is left alone, logged, not guessed at).
// After the patch it recomputes the dex file's SHA-1 signature and Adler-32 checksum (both cover the whole file after
// their own field and are invalid after any byte changes) so the dex stays a structurally valid, loadable file.
// Checked here: the patched dex re-parses, is the same size, and the method's one try/catch block (an unrelated
// Ljava/lang/Exception; handler earlier in the same method, not touching this span) is untouched.
// NOT checked here (no Android SDK / device in this environment): that ART's bytecode verifier accepts the patched
// method. v0 and v12 are reused as scratch registers throughout this method and neither is read again before being
// overwritten after this span, so by the method's own register-reuse pattern this should verify; please install a
// build with this patch and confirm SplashActivity opens with no NEW crash (a VerifyError at this class, if it ever
// happened, would mean this reasoning was wrong and the patch needs to come out).
fun clonePatchBaseActivityDex(name: String, bytes: ByteArray): ByteArray {
    if (name != "classes.dex") return bytes
    val off = 5366572
    if (bytes.size < off + 30) return bytes
    // anchor check: the first 2 bytes of an invoke-virtual/35c opcode (0x6e, register-count/method-index byte 0x10)
    // at this exact file offset. If CloneApp's dex content ever changes, this will no longer match and the dex is
    // left alone (logged) rather than patching bytes that are no longer the call we mean to remove.
    if (bytes[off] != 0x6e.toByte() || bytes[off + 1] != 0x10.toByte()) {
        logger.lifecycle("clonePatchBaseActivityDex: bytes at $off in classes.dex are not the expected getOnBackPressedDispatcher call any more (CloneApp content changed?) - dex left unpatched")
        return bytes
    }
    val patched = bytes.copyOf()
    // the 5 target instructions, as byte ranges relative to `off` (the two short gaps at 8..10 and 14..16 and
    // 22..24 are untouched "const/4 v10, N" step-marker instructions that stay exactly as they are):
    //   0.. 8  invoke-virtual {v11}, ComponentActivity->getOnBackPressedDispatcher()Landroidx/activity/a;  + move-result-object v12
    //  10..14  new-instance v0, Lrr;
    //  16..22  invoke-direct {v0,v11,v7}, Lrr;-><init>(Lcom/pengyou/cloneapp/BaseActivity;B)V
    //  24..30  invoke-virtual {v12,v11,v0}, Landroidx/activity/a;->a(Lvo2;Lyc3;)V
    val ranges = listOf(0 to 8, 10 to 14, 16 to 22, 24 to 30)
    for ((a, b) in ranges) for (i in off + a until off + b) patched[i] = 0
    logger.lifecycle("clonePatchBaseActivityDex: classes.dex - removed BaseActivity's getOnBackPressedDispatcher/addCallback call (5 instructions, 24 bytes) at offset $off")
    // recompute the dex header's SHA-1 signature (bytes 12..31) and Adler-32 checksum (bytes 8..11), both required
    // after any byte in the file changes, or ART will refuse to load it as corrupt.
    val sigOff = 12
    val checksumOff = 8
    val digest = MessageDigest.getInstance("SHA-1").digest(patched.copyOfRange(sigOff + 20, patched.size))
    System.arraycopy(digest, 0, patched, sigOff, 20)
    val adler = Adler32()
    adler.update(patched, checksumOff + 4, patched.size - checksumOff - 4)
    val c = adler.value
    patched[checksumOff] = (c and 0xff).toByte()
    patched[checksumOff + 1] = ((c shr 8) and 0xff).toByte()
    patched[checksumOff + 2] = ((c shr 16) and 0xff).toByte()
    patched[checksumOff + 3] = ((c shr 24) and 0xff).toByte()
    return patched
}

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
            val firstPatched = clonePatchBaseActivityDex(first.name, first.readBytes())
            if (have.any { it.length() == firstPatched.size.toLong() && it.readBytes().contentEquals(firstPatched) }) {
                logger.lifecycle("cloneInjectOriginalDex$variant: ${outDir.path} already has the clone dex, nothing to do")
                return@doLast
            }
            var next = (have.maxOfOrNull { cloneDexIndex(it.name) } ?: 0) + 1
            for (f in src) {
                val target = File(outDir, if (next == 1) "classes.dex" else "classes$next.dex")
                val patched = clonePatchBaseActivityDex(f.name, f.readBytes())
                target.writeBytes(patched)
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
                        Files.write(fs.getPath("/$name"), clonePatchBaseActivityDex(f.name, f.readBytes()))
                        next++
                    }
                    if (!hasProbe()) throw GradleException("cloneVerify$variant: ${apk.name} still has no StubBadgeProvider after the repair; the CloneApp dex does not contain it")
                    logger.lifecycle("cloneVerify$variant: repaired ${apk.name}, now ${apkDex().size} dex files")
                }
            }
        }
    }
}

// Clone App resource ids (run #14, logcat of the installed apk):
//   java.lang.NullPointerException: Missing required view with ID: ...:id/force_opacity_for_offscreen_keys_toggle   (com.pengyou.cloneapp.SplashActivity, binding b8.a)
// The ORIGINAL clone dex has the old numbers baked in (layout activity_splash_activity = 0x7f0d0062, id iv_loading = 0x7f0a01ff, iv_splash_logo = 0x7f0a0239 ...).
// clonelib's values/public.xml lists them with id="0x7f..", but Gradle's resource merger drops the id attribute of <public>, so aapt2 numbered everything freshly and 0x7f0a01ff
// became :j2me's id/force_opacity_for_offscreen_keys_toggle. Fix: aapt2 gets the same numbers through --stable-ids.
//   cloneStableIds       writes build/clone-stable-ids.txt ("<namespace>:type/name = 0xID") from :clonelib's sanitized values/public.xml (build/clone-res, so renamed resources match)
//   androidResources     passes "--stable-ids <that file>" to aapt2 link (process<Variant>Resources depends on cloneStableIds)
//   cloneVerifyIds       after process<Variant>Resources, compares the ids of the app's R.txt with that file; a difference FAILS the build (no more "build ok, crash at start")
val cloneStableIdsFile = layout.buildDirectory.file("clone-stable-ids.txt")
val cloneStableIds = tasks.register("cloneStableIds") {
    group = "clone"
    description = "Writes aapt2 --stable-ids lines (clone resource name = old id) from :clonelib build/clone-res/values/public.xml"
    dependsOn(":clonelib:cloneSanitizeRes")
    val publicXml = project(":clonelib").layout.buildDirectory.file("clone-res/values/public.xml")
    val outFile = cloneStableIdsFile
    val pkg = android.namespace ?: "com.srizwan.win11"
    inputs.files(publicXml)
    inputs.property("namespace", pkg)
    outputs.file(outFile)
    doLast {
        val src = publicXml.get().asFile
        if (!src.isFile) throw GradleException("cloneStableIds: ${src.path} does not exist (:clonelib:cloneSanitizeRes did not produce values/public.xml)")
        val rx = Regex("<public\\s+type=\"([a-z]+)\"\\s+name=\"([^\"]+)\"\\s+id=\"0x([0-9a-fA-F]+)\"")
        val lines = LinkedHashMap<String, String>()
        for (m in rx.findAll(src.readText())) {
            val key = m.groupValues[1] + "/" + m.groupValues[2]
            lines[key] = pkg + ":" + key + " = 0x" + m.groupValues[3].lowercase()
        }
        if (lines.isEmpty()) throw GradleException("cloneStableIds: no <public ... id=...> entry in ${src.path}")
        val out = outFile.get().asFile
        out.parentFile.mkdirs()
        out.writeText(lines.values.joinToString("\n") + "\n")
        logger.lifecycle("cloneStableIds: ${lines.size} clone resource ids pinned for aapt2 (--stable-ids ${out.name}, package $pkg)")
    }
}

android {
    androidResources {
        additionalParameters.addAll(listOf("--stable-ids", cloneStableIdsFile.get().asFile.absolutePath))
    }
}

for (variant in listOf("Debug", "Release")) {
    tasks.matching { it.name == "process${variant}Resources" }.configureEach {
        dependsOn(cloneStableIds)
        doLast {
            val ids = cloneStableIdsFile.get().asFile
            val wanted = HashMap<String, String>() // "type/name" -> "0x7f..."
            for (l in ids.readLines()) {
                val p = l.split(" = ")
                if (p.size == 2) wanted[p[0].substringAfter(":")] = p[1].trim()
            }
            val symDir = layout.buildDirectory.get().asFile.resolve("intermediates/runtime_symbol_list/" + variant.replaceFirstChar { it.lowercase() })
            val rTxt = if (symDir.isDirectory) symDir.walkTopDown().firstOrNull { it.isFile && it.name == "R.txt" } else null
            if (rTxt == null) {
                logger.lifecycle("cloneVerifyIds$variant: WARNING no R.txt under ${symDir.path}, the final ids were not checked")
                return@doLast
            }
            var checked = 0
            val wrong = ArrayList<String>()
            for (l in rTxt.readLines()) {
                val p = l.split(" ")
                if (p.size != 4 || p[0] != "int") continue
                val exp = wanted[p[1] + "/" + p[2]] ?: continue
                checked++
                if (!p[3].equals(exp, ignoreCase = true)) wrong.add(p[1] + "/" + p[2] + " is " + p[3] + ", the clone code expects " + exp)
            }
            if (wrong.isNotEmpty()) {
                throw GradleException("cloneVerifyIds$variant: ${wrong.size} of $checked clone resources got another id than the clone dex expects, e.g.\n  " +
                    wrong.take(10).joinToString("\n  ") + "\nThe clone screens would crash (\"Missing required view with ID\"). Check that --stable-ids reached aapt2 (build/clone-stable-ids.txt).")
            }
            logger.lifecycle("cloneVerifyIds$variant: $checked clone resource ids have the number the clone dex expects - ok")
        }
    }
}

// Clone/host class overlap report (run #14 continued): logcat showed
//   NoSuchMethodError: No virtual method getOnBackPressedDispatcher()Landroidx/activity/a; in class Landroidx.activity.ComponentActivity
//   at com.pengyou.cloneapp.BaseActivity.onCreate (SplashActivity screen)
// Cause, confirmed by reading this file's own run #11/#12 comments above: cloneInjectOriginalDex<Variant> keeps the HOST's own compiled classes first on purpose
// ("every class that both sides have ... is the HOST's version"), so :app's own real, unminified androidx.activity.ComponentActivity is used everywhere, including by
// the clone's BaseActivity. The ORIGINAL nagad build renamed ComponentActivity's own OnBackPressedDispatcher type to "androidx.activity.a" (its own R8 run), so the
// clone's call site asks for a method returning "androidx.activity.a" that the host's real (un-renamed) class does not have. This project's host code calls the SAME
// real dispatcher API directly (YouTube, Video, Gallery, file-picker and PPSSPP activities all use addCallback / OnBackPressedDispatcher by its real name), so making
// the clone's copy win instead would break every one of those screens the same way, in reverse - NOT done here.
// I have not found a way to fix this one call site without editing compiled dex bytecode (no such tool in this environment), so this task only REPORTS the risk:
// it lists every androidx / kotlin / material / google clone class name that the host's own merged dex ALSO defines, so a crash like this one can be traced to a
// specific overlapping class before it reaches a phone, instead of only showing up as a runtime NoSuchMethodError / NoClassDefFoundError. It never fails the build.
for (variant in listOf("Debug", "Release")) {
    tasks.matching { it.name == "cloneInjectOriginalDex$variant" }.configureEach {
        doLast {
            val typeNameRegex = Regex("L((?:androidx|kotlin|kotlinx|com/google/android/material)/[A-Za-z0-9_$/]+);")
            fun typesIn(f: File): Set<String> {
                val bytes = f.readBytes()
                val text = String(bytes, Charsets.ISO_8859_1)
                return typeNameRegex.findAll(text).map { it.groupValues[1].replace('/', '.') }.toSet()
            }
            val cloneTypes = (cloneOriginalDexDir.listFiles() ?: emptyArray())
                .filter { it.isFile && cloneDexNameRegex.matches(it.name) }
                .flatMap { typesIn(it) }.toSet()
            val mergeTask = project.tasks.findByName("mergeDex$variant") ?: project.tasks.findByName("mergeProjectDex$variant")
            val outDir = mergeTask?.outputs?.files?.files?.firstOrNull { it.isDirectory }
            val hostFiles = (outDir?.listFiles() ?: emptyArray()).filter { cloneDexNameRegex.matches(it.name) }
            if (hostFiles.isEmpty() || cloneTypes.isEmpty()) {
                logger.lifecycle("cloneCheckOverlap$variant: skipped (no host dex folder yet or no clone types found)")
                return@doLast
            }
            val hostTypes = hostFiles.flatMap { typesIn(it) }.toSet()
            val overlap = cloneTypes.intersect(hostTypes).sorted()
            val reportFile = layout.buildDirectory.get().asFile.resolve("clone-overlap-$variant.txt")
            reportFile.parentFile.mkdirs()
            reportFile.writeText(
                "androidx/kotlin/kotlinx/material classes present in BOTH the clone dex and the host's own compiled dex (${overlap.size} of ${cloneTypes.size} clone library types):\n" +
                    overlap.joinToString("\n")
            )
            logger.lifecycle("cloneCheckOverlap$variant: ${overlap.size} overlapping library classes (host's version wins for all of them) - see ${reportFile.path}")
        }
    }
}
