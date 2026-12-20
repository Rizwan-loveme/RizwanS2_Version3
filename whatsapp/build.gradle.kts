// Built-in WhatsApp Web as its own Android library (package com.srizwan.whatsapp).
// Same pattern as :camera / :gallery / :video: own module, resources prefixed "wa_" (nothing clashes with the other modules),
// no third-party source code (it is a WebView client for https://web.whatsapp.com), so nothing is fetched at build time.
// :app opens it from the Start menu, the Home screen, the terminal and the rizwans2://whatsapp deep link. See README.md.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.srizwan.whatsapp"
    compileSdk = 37

    defaultConfig {
        // Same as :app (26)
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    // Same versions as :camera, so Gradle resolves one version for the whole app.
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    // Same version as :app (document-start script for the notification polyfill).
    implementation("androidx.webkit:webkit:1.11.0")
}
