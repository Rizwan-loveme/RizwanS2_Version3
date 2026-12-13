// Black's BlackBox screens (upstream :app of Black00Z/Blacks-BlackBox) as a library module.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

val galleryAssets = layout.buildDirectory.dir("generated/blackboxGalleryAssets")

android {
    namespace = "com.onebitmonochrome.blacksbbox"
    compileSdk = 37
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures { viewBinding = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    sourceSets {
        getByName("main") {
            assets.srcDir(galleryAssets.get().asFile)
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) } }

val copyGalleryApk = tasks.register<Copy>("copyBlackBoxGuestGalleryApk") {
    dependsOn(":blackbox-gallery-stub:assembleDebug")
    from("$rootDir/blackbox-gallery-stub/build/outputs/apk/debug") {
        include("*.apk")
        rename { "blackbox-gallery-stub.apk" }
    }
    into(galleryAssets)
}
tasks.named("preBuild") { dependsOn(copyGalleryApk) }
// asset merge and lint tasks read the generated folder too: declare it, or Gradle fails on an implicit dependency
tasks.configureEach {
    if (name.contains("Lint") || (name.startsWith("merge") && name.endsWith("Assets"))) dependsOn(copyGalleryApk)
}

dependencies {
    implementation(project(":Bcore"))
    // Upstream's local libraries (CatLoadingView, FloatingView). compileOnly: AGP cannot put a local .aar inside a library's AAR; :app packages them.
    compileOnly(files("libs/catloading-release.aar", "libs/floatingview-release.aar"))
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.preference:preference-ktx:1.1.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.3.1")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:2.3.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.3.1")
    implementation("androidx.recyclerview:recyclerview:1.2.1")
    implementation("com.gitee.cbfg5210:RVAdapter:0.3.7")
    implementation("com.github.Othershe:CornerLabelView:1.0.0")
    implementation("com.github.nukc.stateview:kotlin:2.2.0")
    implementation("com.github.Ferfalk:SimpleSearchView:0.2.0")
    implementation("com.tbuonomo:dotsindicator:4.2")
    implementation("org.osmdroid:osmdroid-android:6.1.11")
    implementation("androidx.work:work-runtime:2.7.1")
}
