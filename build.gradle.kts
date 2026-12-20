// Top-level build file.
//
// AGP 9.4.0 + Gradle 9.7.1 + Kotlin 2.4.20 (Storage Studio step 2). Before: AGP 8.13.2 / Gradle 8.14.3 / Kotlin 2.2.10 (AGP 9.1.1 / Gradle 9.3.1 before the
// BlackBox engine was added: the engine modules (:Bcore uses Groovy + ndkBuild) were not compatible with AGP 9 then). Storage Studio (android-storage) needs
// Kotlin 2.4.20 and AGP 9.4.0 (its libraries are compiled with Kotlin 2.4 metadata, which a 2.2.10 compiler cannot read), so the whole project moved up.
// AGP 9 has Kotlin built in; the modules of this project still apply org.jetbrains.kotlin.android themselves, which AGP 9 allows only with the two opt-out
// flags android.builtInKotlin=false and android.newDsl=false (gradle.properties).
// NOT built here: if :Bcore (or another module) fails on AGP 9, the first log lines say which one; see storagestudio/README.md "Toolchain upgrade".
plugins {
    id("com.android.application") version "9.4.0" apply false
    id("com.android.library") version "9.4.0" apply false
    id("org.jetbrains.kotlin.android") version "2.4.20" apply false
    // :ppsspp (tombstone.proto). 0.9.6 is the AGP 8.x line; 0.10.0 is for AGP 9 (now used, AGP 9.4.0).
    id("com.google.protobuf") version "0.10.0" apply false
    // :seal / :seal-color (built-in Seal downloader): Compose compiler, kotlinx.serialization and KSP (Room compiler), all on the project's Kotlin 2.4.20.
    // KSP 2.3.11 is the version Storage Studio's upstream uses with Kotlin 2.4.20 (KSP2; the version no longer carries the Kotlin version). Upstream Seal uses Kotlin 2.0.20 / KSP 2.0.20-1.0.25.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.20" apply false
    id("com.google.devtools.ksp") version "2.3.11" apply false
    // :fulguris (built-in Fulguris browser) uses Dagger Hilt; :app needs the plugin too because its App is the Application. 2.59+ is required by AGP 9,
    // 2.60+ by Kotlin 2.4 metadata. The same version number is in fulguris/build.gradle.kts and app/build.gradle.kts.
    id("com.google.dagger.hilt.android") version "2.60.1" apply false
    // :candy-shared (upstream's Kotlin Multiplatform :shared of Candy Browser, only included with CANDY_ENABLE=1, see settings.gradle.kts): the plugin version of the project's Kotlin.
    id("org.jetbrains.kotlin.multiplatform") version "2.4.20" apply false
}

// Read by :Bcore (Groovy) as rootProject.ext.xxx
extra["compileSdkVersion"] = 37
// Same value as :app's targetSdk (37, part 8; -PappTargetSdk=28 goes back). Nothing reads it today (checked: :Bcore does not), it only keeps the old line from lying.
extra["targetSdkVersion"] = (findProperty("appTargetSdk") as String?)?.trim()?.toIntOrNull() ?: 37
extra["minSdk"] = 21
extra["ndkVer"] = "29.0.13846066"

// Release build #12 failed in :video: "Could not find org.jetbrains.kotlinx:kotlinx-coroutines-android:1.6.1"
// (required by androidx.lifecycle:lifecycle-viewmodel-savedstate:2.5.1, which appcompat 1.6.1 brings in).
// Every module now uses one coroutines version that is published for sure, so nothing asks for 1.6.1.
// Seal part 3: 1.8.1 -> 1.9.0. Seal's Compose / lifecycle 2.8.x / Koin 4 stack was built and tested on 1.9.0, and the pin forces this version on EVERY
// kotlinx-coroutines artifact, so it must not be lower than what those libraries need. 1.9.0 is published (Aug 2024) and only adds to 1.8.1 (the modules that
// declare 1.8.1 themselves are lifted to 1.9.0 by this pin, as before).
// Storage Studio (:storagestudio): 1.9.0 -> 1.11.0, the version its upstream is built and tested with (the pin lifts every module, as before).
val coroutinesVersion = "1.11.0"

// Release build failed in :app:compileReleaseKotlin: kotlin-stdlib 2.4.20 (pulled in transitively by a
// library) has metadata 2.4.0, but the compiler is 2.2.10 and reads up to 2.3.0 ("Incompatible classes
// were found in dependencies"). Every kotlin-stdlib* artifact is pinned to the compiler version on the
// compile/runtime classpaths. Annotation-processor and Kotlin tooling configurations are left alone.
// Storage Studio: 2.2.10 -> 2.4.20 together with the compiler (the pin must equal the compiler version).
val kotlinStdlibVersion = "2.4.20"
allprojects {
    configurations.configureEach {
        val cfgName = name
        if ((cfgName.contains("CompileClasspath") || cfgName.contains("RuntimeClasspath")) &&
            !cfgName.startsWith("kotlin")
        ) {
            resolutionStrategy.eachDependency {
                if (requested.group == "org.jetbrains.kotlin" && requested.name.startsWith("kotlin-stdlib")) {
                    useVersion(kotlinStdlibVersion)
                    because("a stdlib newer than the compiler is unreadable by it")
                }
            }
        }
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlinx" && requested.name.startsWith("kotlinx-coroutines-")) {
                useVersion(coroutinesVersion)
                because("1.6.1 (from androidx.lifecycle 2.5.1) could not be resolved in the CI build")
            }
        }
    }
}
