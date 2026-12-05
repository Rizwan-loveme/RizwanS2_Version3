// AppIntro (https://github.com/Slion/AppIntro fork, upstream submodule subs/AppIntro, Apache-2.0): Fulguris' welcome slides.
// The sources are fetched at build time with Fulguris (fulguris/tools/fetch-upstream.sh), see ../fulguris/README.md.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

val src = "../fulguris/upstream/subs/AppIntro/appintro/src/main"

android {
    namespace = "com.github.appintro"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    sourceSets {
        getByName("main") {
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

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
}
