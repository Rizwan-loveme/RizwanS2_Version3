// Headquarter (itsmebillah/headquarter) as the built-in "Headquarter" app. Sources and native libraries are produced by tools/build-upstream.sh.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    // must stay com.headquarter.app: the JNI names of the Rust library depend on it
    namespace = "com.headquarter.app"
    compileSdk = 37

    defaultConfig { minSdk = 26 }

    buildFeatures { buildConfig = true }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "upstream/java")
            res.srcDirs("src/main/res", "upstream/res")
            assets.srcDirs("upstream/assets")
            jniLibs.srcDirs("upstream/jniLibs")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":tauri-android"))
    implementation(project(":tauri-plugin-account-session"))
    implementation(project(":tauri-plugin-notification"))
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-process:2.10.0")
}
