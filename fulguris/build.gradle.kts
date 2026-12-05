// Fulguris (https://github.com/Slion/Fulguris, CPAL-1.0 / MPL-2.0) web browser as its own Android library, package "fulguris" (upstream namespace kept:
// the sources import its R / BuildConfig and the layouts / settings XML name its classes). The built-in "Fulguris" app.
// Pinned in UPSTREAM_VERSION (commit), see ../NOTICE-Fulguris.md and README.md.
// The sources are NOT in the project zip: tools/fetch-upstream.sh (run from settings.gradle.kts and CI) fetches them into upstream/ and prepare-upstream.py patches them.
//
// Differences from upstream's app/build.gradle:
//   * application -> library, no flavors (fixed to slions + full + fdroid: no Firebase, no Play billing), no minify, no LeakCanary
//   * minSdk 26, compileSdk 37, Java 21; Dagger / Hilt 2.60.1 (upstream 2.57.1: needs AGP 9 and Kotlin 2.4 metadata support)
//   * no Mezzanine plugin (prepare-upstream.py puts the html / js files on the classpath)
//   * one version of shared libraries with the other modules: OkHttp 5.1.0, sora-editor 0.23.6, jsoup 1.17.2, desugar_jdk_libs_nio, coroutines (root pin)
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("kotlin-parcelize")
    id("kotlin-kapt")
    id("com.google.dagger.hilt.android")
}

// Must equal :app's applicationId: upstream's code uses BuildConfig.APPLICATION_ID as the installed package name.
val hostApplicationId = "com.srizwan.win11"

android {
    namespace = "fulguris"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        // upstream's values for slionsFullFdroid (a library has no flavors / APPLICATION_ID / VERSION_NAME of its own)
        buildConfigField("String", "APPLICATION_ID", "\"$hostApplicationId\"")
        buildConfigField("String", "VERSION_NAME", "\"2.1.3\"")
        buildConfigField("int", "VERSION_CODE", "266")
        buildConfigField("String", "FLAVOR", "\"slionsFullFdroid\"")
        buildConfigField("String", "FLAVOR_BRAND", "\"slions\"")
        buildConfigField("String", "FLAVOR_VERSION", "\"full\"")
        buildConfigField("String", "FLAVOR_PUBLISHER", "\"fdroid\"")
        buildConfigField("boolean", "FULL_VERSION", "true")
        buildConfigField("fulguris.Sponsorship", "SPONSORSHIP", "fulguris.Sponsorship.BRONZE")
        resValue("string", "application_id", hostApplicationId)
    }

    sourceSets {
        getByName("main") {
            // src/main (manifest, FulgurisInit.kt) + the fetched upstream sources
            java.srcDirs("upstream/app/src/main/java")
            res.srcDirs("upstream/app/src/main/res")
            assets.srcDirs("upstream/app/src/main/assets")
            resources.srcDirs("upstream/extra-resources")
        }
    }

    buildFeatures {
        buildConfig = true
        resValues = true
        dataBinding = true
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

kapt {
    correctErrorTypes = true
}

dependencies {
    implementation(project(":fulguris-preference"))
    implementation(project(":fulguris-appintro"))
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    val dagger = "2.60.1"
    implementation("com.google.dagger:dagger:$dagger")
    implementation("com.google.dagger:hilt-android:$dagger")
    kapt("com.google.dagger:dagger-compiler:$dagger")
    kapt("com.google.dagger:hilt-compiler:$dagger")
    compileOnly("javax.annotation:jsr250-api:1.0")

    implementation("androidx.multidex:multidex:2.0.1")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.vectordrawable:vectordrawable-animated:1.2.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("com.google.android.material:material:1.13.0")

    // upstream has JUnit in "implementation": main code imports junit.framework.Assert
    implementation("junit:junit:4.13.2")
    implementation("org.jsoup:jsoup:1.17.2")
    implementation("net.dankito.readability4j:readability4j:1.0.8")
    implementation(platform("io.github.Rosemoe.sora-editor:bom:0.23.6"))
    implementation("io.github.Rosemoe.sora-editor:editor")
    implementation("io.github.Rosemoe.sora-editor:language-textmate")
    implementation("com.squareup.okhttp3:okhttp:5.1.0")
    implementation("io.reactivex.rxjava2:rxandroid:2.1.1")
    implementation("io.reactivex.rxjava2:rxjava:2.2.21")
    implementation("io.reactivex.rxjava2:rxkotlin:2.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.android.volley:volley:1.2.1")
    implementation("com.jakewharton.threetenabp:threetenabp:1.4.9")
    implementation("com.jakewharton.timber:timber:5.0.1")
}
