// Podroid's vendored Termux terminal view (MatanZ/termux-app:sixel4), namespace com.podroid.termux.view (package renamed by prepare-upstream.py: :openmanager has com.termux.* classes too).
// The sources are fetched at build time with Podroid (podroid/tools/fetch-upstream.sh), see ../podroid/README.md.
plugins {
    id("com.android.library")
}

val src = "../podroid/upstream/terminal-view/src/main"

android {
    namespace = "com.podroid.termux.view"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("$src/AndroidManifest.xml")
            java.srcDirs("$src/java")
            res.srcDirs("$src/res")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint { abortOnError = false }
}

dependencies {
    api(project(":podroid-terminal-emulator"))
    implementation("androidx.annotation:annotation:1.9.1")
}
