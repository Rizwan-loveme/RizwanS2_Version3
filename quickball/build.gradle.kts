// QuickBall (https://github.com/chayanforyou/QuickBall, GPL-3.0) floating ball as an Android library, package io.github.chayanforyou.quickball (upstream kept).
// Pinned in UPSTREAM_VERSION, see ../NOTICE-QuickBall.md and README.md. Sources are NOT in the project zip: tools/fetch-upstream.sh fetches and patches them.
// Differences from upstream: application -> library, foss flavor only (no Play billing), minSdk 26, Java 21, resources prefixed "qb_".
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.chayanforyou.quickball"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        // upstream's version (a library has none of its own); shown on the home screen
        buildConfigField("String", "VERSION_NAME", "\"6.2.0\"")
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("upstream/app/src/main/java", "upstream/app/src/foss/java")
            res.srcDirs("upstream/app/src/main/res")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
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
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

// versions as in upstream's gradle/libs.versions.toml (Gradle raises them if another module needs newer)
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.navigation:navigation-compose:2.8.8")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("com.google.code.gson:gson:2.13.2")
}
