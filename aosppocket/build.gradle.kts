// AOSP Pocket (https://github.com/Kreijstal/aosp-pocket) as a built-in app, own process ":pocket". See README.md.
// Java sources, libraries and assets are put into upstream/ by tools/fetch-upstream.sh (run from settings.gradle.kts).
plugins {
    id("com.android.library")
}

android {
    // upstream package kept: the JNI names depend on it
    namespace = "dev.kreijstal.aosppocket.runtime"
    compileSdk = 37

    defaultConfig {
        minSdk = 26 // upstream needs 28: gated at run time (AospPocketLauncher.kt)
        consumerProguardFiles("consumer-rules.pro")
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "upstream/java")
            jniLibs.srcDirs("upstream/jniLibs")
            assets.srcDirs("upstream/assets")
        }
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
