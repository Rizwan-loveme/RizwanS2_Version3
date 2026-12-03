// Amaze File Manager (https://github.com/TeamAmaze/AmazeFileManager, GPL-3.0-or-later) as its own Android library (package com.amaze.filemanager,
// upstream package kept: the sources import its R / BuildConfig, and the layouts / manifest names depend on it). The built-in "Amaze" file manager app.
// Pinned in UPSTREAM_VERSION (commit), see NOTICE-Amaze.md and README.md.
//
// Same idea as :ppsspp: the upstream sources are NOT in the project zip. tools/fetch-upstream.sh (called from settings.gradle.kts before any project is
// configured, and by CI) fetches that commit into amaze/upstream/ and tools/prepare-upstream.py applies the small, listed patches.
//
// One module instead of upstream's four: upstream's :app + :file_operations + :portscanner + :commons_compress_7z are compiled together here
// (their packages are different, so nothing clashes), which keeps the build files short and the project's settings untouched.
//
// Differences from upstream's app/build.gradle:
//   * com.android.application -> com.android.library (the Win11 :app is the only application); own manifest (src/main/AndroidManifest.xml)
//   * only the "fdroid" flavor sources (no Google Play billing, no CloudRail, no junrar: RAR is not supported, the fdroid stubs are used); BuildConfig keeps
//     the fields upstream's code reads (FLAVOR, IS_VERSION_FDROID, CRYPTO_IV, VERSION_NAME, APPLICATION_ID)
//   * no Rust: NativeOperations.isDirectory is plain Kotlin (prepare-upstream.py), so no cargo / rustup is needed
//   * no kapt, no jacoco, no easylauncher, no test sources; ACRA is a dependency but is not started
//   * Room 2.8.5 (the version :j2me and :seal use), OkHttp 4.12.0 (the version :youtube / :tui / :seal use) instead of upstream's 2.6.1 / 5.1.0
//   * resources that clash with another module are renamed "amz_" (prepare-upstream.py)
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("kotlin-parcelize")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.amaze.filemanager"
    compileSdk = 37

    defaultConfig {
        // Same as :app (upstream: 23)
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        // Fields read by upstream's code. Libraries have no VERSION_NAME / APPLICATION_ID / FLAVOR of their own.
        buildConfigField("String", "FLAVOR", "\"fdroid\"")
        buildConfigField("boolean", "IS_VERSION_FDROID", "true")
        buildConfigField("String", "CRYPTO_IV", "\"LxbHiJhhUXcj\"")
        buildConfigField("String", "VERSION_NAME", "\"3.11.3\"")
        buildConfigField("String", "APPLICATION_ID", "\"com.amaze.filemanager\"")
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            // :app + the fdroid flavor + the three upstream library modules (all in amaze/upstream/, fetched at build time)
            java.srcDirs(
                "upstream/app/src/main/java",
                "upstream/app/src/fdroid/java",
                "upstream/file_operations/src/main/java",
                "upstream/portscanner/src/main/java",
                "upstream/commons_compress_7z/src/main/java"
            )
            res.srcDir("upstream/app/src/main/res")
            assets.srcDir("upstream/app/src/main/assets")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        // upstream: coreLibraryDesugaringEnabled (java.util.function etc.). :app turns it on too (desugar_jdk_libs_nio 2.1.5).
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

// Room (upstream: room.schemaLocation = src/test/resources/schemas, kept out of the fetched folder here)
ksp {
    arg("room.schemaLocation", layout.buildDirectory.dir("room-schemas").get().asFile.path)
    arg("room.incremental", "true")
    arg("room.expandProjection", "true")
    // Upstream's DAOs / entities are Java (kapt + Room 2.6.1, which generated Java). Room 2.7+ with KSP generates Kotlin by default, and that Kotlin
    // does not match the Java platform types (Single<List<X>> vs Single<MutableList<X?>?>?, OpenMode? vs OpenMode: "Return / Argument type mismatch"
    // in every *Dao_Impl.kt). Generating Java keeps the DAO code identical to what upstream compiles.
    arg("room.generateKotlin", "false")
}

dependencies {
    modules {
        // same replacements as upstream (one BouncyCastle for sshj / jcifs / zip libraries)
        module("org.bouncycastle:bcprov-jdk15on") { replacedBy("org.bouncycastle:bcprov-jdk18on") }
        module("org.bouncycastle:bcpkix-jdk15on") { replacedBy("org.bouncycastle:bcpkix-jdk18on") }
        module("org.bouncycastle:bcprov-jdk15to18") { replacedBy("org.bouncycastle:bcprov-jdk18on") }
        module("org.bouncycastle:bcpkix-jdk15to18") { replacedBy("org.bouncycastle:bcpkix-jdk18on") }
    }

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    // ---- AndroidX / UI (versions of upstream's gradle/libs.versions.toml; Gradle uses the higher one when :app / another module asks for more)
    implementation("com.readystatesoftware.systembartint:systembartint:1.0.4")
    implementation("androidx.activity:activity-ktx:1.7.2")
    implementation("androidx.vectordrawable:vectordrawable-animated:1.2.0")
    implementation("androidx.legacy:legacy-support-v13:1.0.0")
    implementation("com.google.android.material:material:1.5.0")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.2")
    // Amaze's GlideApplication is a MultiDexApplication (Win11's App extends AppConfig). `api`, not `implementation`: :app's App.kt extends AppConfig, so the
    // Kotlin compiler of :app must see this supertype too ("Cannot access 'MultiDexApplication' which is a supertype of 'App'").
    api("androidx.multidex:multidex:2.0.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.annotation:annotation:1.10.0")

    // ---- database
    val roomVersion = "2.8.5"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-rxjava2:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // ---- archives, root shell, network file systems, FTP server
    implementation("org.apache.commons:commons-compress:1.22")
    implementation("com.afollestad.material-dialogs:core:0.9.6.0")
    implementation("com.afollestad.material-dialogs:commons:0.9.6.0")
    implementation("org.apache.mina:mina-core:2.2.9")
    implementation("org.apache.ftpserver:ftplet-api:1.2.1")
    implementation("org.apache.ftpserver:ftpserver-core:1.2.1")
    implementation("com.github.topjohnwu.libsu:core:3.2.1")
    implementation("com.github.topjohnwu.libsu:io:3.2.1")
    implementation("com.github.PhilJay:MPAndroidChart:v3.0.2")
    implementation("com.github.npgall:concurrent-trees:2.6.1")
    implementation("com.hierynomus:sshj:0.40.0")                 // SFTP
    implementation("eu.agno3.jcifs:jcifs-ng:2.1.10")             // SMB
    implementation("commons-net:commons-net:3.13.0")             // FTP
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.85")
    implementation("org.bouncycastle:bcprov-jdk18on:1.85.2")
    implementation("net.lingala.zip4j:zip4j:2.11.6")             // password-protected zips
    implementation("org.tukaani:xz:1.12")

    // ---- images, UI helpers
    implementation("com.github.bumptech.glide:glide:5.0.7")
    implementation("com.github.bumptech.glide:recyclerview-integration:5.0.7") { isTransitive = false }
    ksp("com.github.bumptech.glide:ksp:5.0.7")
    implementation("com.leinardi.android:speed-dial:3.3.0")
    implementation("com.mikepenz:aboutlibraries:6.1.1") { isTransitive = true }

    // ---- reactive, logging, crash report classes (ACRA is not started), json, trash bin
    implementation("io.reactivex.rxjava2:rxandroid:2.1.1")
    implementation("io.reactivex.rxjava2:rxjava:2.2.21")
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.2.10")
    implementation("ch.acra:acra-core:5.13.1")
    implementation("org.slf4j:slf4j-api:2.0.19")
    implementation("com.github.tony19:logback-android:3.0.0")
    implementation("com.google.code.gson:gson:2.14.0")
    implementation("com.github.TeamAmaze:AmazeTrashBin:1.0.10")
}

configurations.configureEach {
    resolutionStrategy {
        dependencySubstitution {
            // same substitutions as upstream
            substitute(module("commons-logging:commons-logging-api:1.1")).using(module("commons-logging:commons-logging:1.1.1"))
            substitute(module("com.android.support:support-annotations:27.1.1")).using(module("com.android.support:support-annotations:27.0.2"))
            substitute(module("org.bouncycastle:bcprov-jdk18on:1.80.2")).using(module("org.bouncycastle:bcprov-jdk18on:1.85"))
        }
    }
}
