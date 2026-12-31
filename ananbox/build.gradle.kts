// Ananbox (https://github.com/Ananbox/ananbox): rootless Android-in-Android container as a library, package com.github.ananbox
// (kept: the JNI and AIDL names depend on it). Sources are fetched into upstream/ by tools/fetch-upstream.sh. See README.md.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

// The bundled ROM is arm64 only.

android {
    namespace = "com.github.ananbox"
    compileSdk = 37
    ndkVersion = "25.2.9519653" // upstream's NDK

    defaultConfig {
        minSdk = 26
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                targets += listOf("anbox", "proot")
                arguments += "-DANDROID_PLATFORM=android-23" // as upstream
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("upstream/app/src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("upstream/app/src/main/java")
            aidl.srcDirs("upstream/app/src/main/aidl")
            assets.srcDirs("upstream/assets") // the ROM
        }
    }

    buildFeatures {
        viewBinding = true
        aidl = true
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
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("com.github.hzy3774:AndroidP7zip:v1.7.2")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
}
