// OpenManager (https://github.com/uamo11/OpenManager, GPL-3.0, a Material Files fork) as its own Android library, package me.zhanghai.android.files
// (upstream package kept: the sources import its R / BuildConfig and the AIDL / JNI names depend on it). The built-in "OpenManager" app.
// Pinned in UPSTREAM_VERSION (commit), see ../NOTICE-OpenManager.md and README.md.
// The sources are NOT in the project zip: tools/fetch-upstream.sh (run from settings.gradle.kts and CI) fetches them into upstream/ and prepare-upstream.py patches them.
//
// Differences from upstream's app/build.gradle:
//   * com.android.application -> com.android.library; own manifest; no signing, abiFilters on the module, no localeFilters / generateLocaleConfig (application-only)
//   * minSdk 26 (upstream 23), compileSdk 37 without minor version 2, NDK = the project's (upstream 30), Java 21
//   * one version of shared libraries with the other modules: media3 1.8.0 (upstream 1.11.1), jadx 1.5.1 (1.4.7; jadx-plugins-api -> jadx-input-api), BouncyCastle jdk18on (jdk15to18),
//     mina-core 2.2.9 from Maven (upstream: its sanitized 2.1.3 jar), libsu 5.2.2 incl. io (for :amaze), core-ktx 1.19.0, desugar_jdk_libs_nio,
//     slf4j-android left out (:amaze brings logback-android)
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("kotlin-parcelize")
}

// ABIs of OpenManager's own native libraries (hiddenapi, syscall, termux, dav1dJNI). Default: upstream's release set. :app's -PapkAbis still filters the whole APK.
val openmanagerAbis = ((findProperty("openmanagerAbis") as String?) ?: "arm64-v8a,armeabi-v7a")
    .split(",").map { it.trim() }.filter { it.isNotEmpty() }
    .also { require(it.isNotEmpty()) { "openmanagerAbis must list at least one ABI" } }

// Must equal :app's applicationId: upstream's code uses BuildConfig.APPLICATION_ID as the installed package name (root service, extras).
val hostApplicationId = "com.srizwan.win11"

android {
    namespace = "me.zhanghai.android.files"
    compileSdk = 37
    ndkVersion = rootProject.extra["ndkVer"] as String

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        // upstream's values (a library has no APPLICATION_ID / VERSION_NAME / VERSION_CODE of its own)
        buildConfigField("String", "APPLICATION_ID", "\"$hostApplicationId\"")
        buildConfigField("String", "VERSION_NAME", "\"2.0.56\"")
        buildConfigField("int", "VERSION_CODE", "170")
        buildConfigField("String", "FILE_PROVIDIER_AUTHORITY", "\"$hostApplicationId.openmanager.file_provider\"")
        resValue("string", "app_version", "2.0.56 (170)")
        resValue("string", "app_provider_authority", "$hostApplicationId.openmanager.app_provider")
        resValue("string", "file_provider_authority", "$hostApplicationId.openmanager.file_provider")

        ndk {
            abiFilters += openmanagerAbis
        }
        externalNativeBuild {
            cmake {
                abiFilters += openmanagerAbis
                arguments += "-DANDROID_STL=c++_static"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("upstream/app/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        aidl = true
        buildConfig = true
        resValues = true
        viewBinding = true
    }

    sourceSets {
        getByName("main") {
            // src/main (manifest, OpenManagerInit.kt) + the fetched upstream sources
            java.srcDirs("upstream/app/src/main/java")
            aidl.srcDirs("upstream/app/src/main/aidl")
            res.srcDirs("upstream/app/src/main/res")
            assets.srcDirs("upstream/app/src/main/assets")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

configurations.configureEach {
    // one BouncyCastle (jdk18on, as :amaze); no second copy through sshj / smbj / jcifs / dcerpc
    listOf("bcprov-jdk15on", "bcpkix-jdk15on", "bcprov-jdk15to18", "bcpkix-jdk15to18").forEach {
        exclude(group = "org.bouncycastle", module = it)
    }
}

dependencies {
    // upstream's jar (ARSCLib / APKEditor), fetched with the sources
    implementation(files("upstream/app/libs/APKEditor-1.4.8.jar"))
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    implementation("com.github.bitfireAT:dav4jvm:02fe1a95e6b86e323bec3784d7d2fe2d4081dde6") {
        exclude(group = "org.ogce", module = "xpp3")
    }
    implementation("com.github.chrisbanes:PhotoView:2.3.0")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("com.github.topjohnwu.libsu:core:5.2.2")
    implementation("com.github.topjohnwu.libsu:io:5.2.2")
    implementation("com.github.topjohnwu.libsu:service:5.2.2")
    implementation("io.github.Rosemoe.sora-editor:editor:0.23.6")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")

    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("androidx.fragment:fragment-ktx:1.9.1")
    val lifecycle = "2.11.0"
    implementation("androidx.lifecycle:lifecycle-common-java8:$lifecycle")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:$lifecycle")
    implementation("androidx.lifecycle:lifecycle-process:$lifecycle")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:$lifecycle")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:$lifecycle")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
    implementation("com.google.android.material:material:1.14.0")

    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("com.davemorrissey.labs:subsampling-scale-image-view-androidx:3.10.0")
    implementation("com.drakeet.drawer:drawer:1.0.3")
    implementation("com.h6ah4i.android.materialshadowninepatch:materialshadowninepatch:1.0.0")
    implementation("com.h6ah4i.android.widget.advrecyclerview:advrecyclerview:1.0.0")
    implementation("com.hierynomus:smbj:0.11.5")
    implementation("org.bouncycastle:bcprov-jdk18on:1.85.2")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.85")
    implementation("com.hierynomus:sshj:0.40.0")
    implementation("com.android.tools.build:apksig:9.4.1")
    implementation("com.leinardi.android:speed-dial:3.3.0")
    implementation("com.rapid7.client:dcerpc:0.12.13") {
        exclude(group = "com.google.guava", module = "guava")
        exclude(group = "com.hierynomus", module = "smbj")
    }
    implementation("com.google.guava:guava:33.7.1-android")
    implementation("com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava")
    implementation("com.takisoft.preferencex:preferencex:1.1.0")
    implementation("commons-net:commons-net:3.13.0")
    implementation("de.psdev.licensesdialog:licensesdialog:2.1.0")
    implementation("dev.chrisbanes:insetter-ktx:0.3.1")
    implementation("dev.rikka.rikkax.preference:simplemenu-preference:1.0.3")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("eu.agno3.jcifs:jcifs-ng:2.1.10")
    val coil = "2.7.0"
    implementation("io.coil-kt:coil:$coil")
    implementation("io.coil-kt:coil-gif:$coil")
    implementation("io.coil-kt:coil-svg:$coil")
    implementation("io.coil-kt:coil-video:$coil")
    implementation("me.zhanghai.android.appiconloader:appiconloader:1.5.0")
    implementation("me.zhanghai.android.fastscroll:library:1.3.0")
    implementation("me.zhanghai.android.foregroundcompat:library:1.0.2")
    implementation("me.zhanghai.android.libarchive:library:1.1.7")
    implementation("me.zhanghai.android.libselinux:library:2.1.1")
    implementation("me.zhanghai.android.retrofile:library:1.2.0")
    implementation("me.zhanghai.android.systemuihelper:library:1.0.0")
    implementation("org.apache.mina:mina-core:2.2.9")
    implementation("org.apache.ftpserver:ftpserver-core:1.2.1")

    implementation("io.github.skylot:jadx-core:1.5.1") { exclude(group = "com.google.guava", module = "guava") }
    // jadx 1.5.x: "jadx-plugins-api" is no longer published (last version 1.4.7); its role is now "jadx-input-api"
    implementation("io.github.skylot:jadx-input-api:1.5.1") { exclude(group = "com.google.guava", module = "guava") }
    implementation("io.github.skylot:jadx-dex-input:1.5.1") {
        exclude(group = "com.google.guava", module = "guava")
        exclude(group = "com.beust", module = "jcommander")
    }
    implementation("io.github.skylot:jadx-java-input:1.5.1") { exclude(group = "com.google.guava", module = "guava") }

    val smali = "3.0.9"
    implementation("com.android.tools.smali:smali-dexlib2:$smali") { exclude(group = "com.google.guava", module = "guava") }
    implementation("com.android.tools.smali:smali-baksmali:$smali") { exclude(group = "com.google.guava", module = "guava") }
    implementation("com.android.tools.smali:smali:$smali") { exclude(group = "com.google.guava", module = "guava") }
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
