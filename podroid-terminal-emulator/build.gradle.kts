// Podroid's vendored Termux terminal emulator (MatanZ/termux-app:sixel4, GPL-3.0 with the Termux exceptions as in Podroid's CREDITS.md), namespace com.podroid.termux.emulator (package renamed by prepare-upstream.py: :openmanager has com.termux.* classes too).
// The sources are fetched at build time with Podroid (podroid/tools/fetch-upstream.sh), see ../podroid/README.md. Its native library is built here with ndk-build as libpodroidtermux.so (renamed from libtermux.so by prepare-upstream.py: :openmanager ships a libtermux.so, a duplicate stops :app:mergeReleaseNativeLibs).
plugins {
    id("com.android.library")
}

val src = "../podroid/upstream/terminal-emulator/src/main"

android {
    namespace = "com.podroid.termux.emulator"
    compileSdk = 37
    ndkVersion = rootProject.extra["ndkVer"] as String

    defaultConfig {
        minSdk = 26
        externalNativeBuild {
            ndkBuild {
                // upstream's flags without -Werror (a newer NDK compiler must not stop the build over a warning)
                cFlags += listOf("-std=c11", "-Wall", "-Wextra", "-Os", "-fno-stack-protector")
            }
        }
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    externalNativeBuild {
        ndkBuild {
            path = file("$src/jni/Android.mk")
        }
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("$src/AndroidManifest.xml")
            java.srcDirs("$src/java")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint { abortOnError = false }
}

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
}
