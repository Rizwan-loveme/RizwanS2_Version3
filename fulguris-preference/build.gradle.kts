// Fulguris' Preference library (https://github.com/Slion/Preference, upstream submodule subs/Preference, LGPL-3.0), namespace "x".
// The sources are fetched at build time with Fulguris (fulguris/tools/fetch-upstream.sh), see ../fulguris/README.md.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")
}

val src = "../fulguris/upstream/subs/Preference/lib/src/main"

android {
    namespace = "x"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    sourceSets {
        getByName("main") {
            manifest.srcFile("$src/AndroidManifest.xml")
            java.srcDirs("$src/kotlin")
            res.srcDirs("$src/res")
        }
    }
    buildFeatures {
        viewBinding = true
        dataBinding = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    lint { abortOnError = false }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) }
}

dependencies {
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("com.jakewharton.timber:timber:5.0.1")
}
