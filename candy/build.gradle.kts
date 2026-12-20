import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Candy Browser (https://github.com/sk2andy/candy-browser, PolyForm Noncommercial 1.0.0) as an Android library (AAR), package "dev.sk2andy.materialbrowser"
// (upstream namespace kept: the sources import its R / BuildConfig). Pinned in UPSTREAM_VERSION, see ../NOTICE-Candy.md and README.md.
// The sources are NOT in the project zip: tools/fetch-upstream.sh (run from settings.gradle.kts and the CandyAar workflow) fetches them into upstream/ and
// tools/prepare-upstream.py patches them. Only built when the Candy modules are switched on (CANDY_ENABLE=1 or -PcandyEnable=true).
//
// Differences from upstream's app/build.gradle.kts:
//   * application -> library: no applicationId / signing / flavors / build-type variants. One fixed variant, upstream's "foss" distribution:
//     GeckoView engine, no Google Play services (no Cast, QR scanner, GenAI, Play credentials), no GitHub self-update, no performance diagnostics.
//   * :shared and :pocket-runtime are built from upstream/shared and upstream/pocket-runtime as :candy-shared and :candy-pocket (see settings.gradle.kts).
//   * the asset / resource generator tasks of upstream's script are kept (launcher shortcuts, Gecko privacy scripts, rules, sync icon catalogue,
//     release notes). Not ported: verifyGeckoDefaultExtensionAssets (a check, needs upstream's scripts/ folder), the signing / release-notes validators.
//   * BuildConfig.APPLICATION_ID is the HOST app's id (upstream's code uses it for permission names), as in :fulguris.
//   * GeckoView version, versionName and versionCode are read from upstream's own files, so a new pin needs no edit here.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Must equal :app's applicationId: upstream's code uses BuildConfig.APPLICATION_ID as the package name of its own permissions.
val hostApplicationId = "com.srizwan.win11"

val upstream = layout.projectDirectory.dir("upstream")
val upstreamProps = Properties().apply {
    val f = upstream.file("gradle.properties").asFile
    require(f.isFile) { "candy/upstream is missing: run candy/tools/fetch-upstream.sh (settings.gradle.kts does it when CANDY_ENABLE=1)." }
    f.inputStream().use(::load)
}
val candyVersionName: String = upstreamProps.getProperty("candy.versionName") ?: "0.1"
val candyVersionCode: String = upstreamProps.getProperty("candy.versionCode") ?: "1"
val geckoViewDependency: String = Regex("""val geckoViewDependency = "([^"]+)"""")
    .find(upstream.file("app/build.gradle.kts").asFile.readText())?.groupValues?.get(1)
    ?: error("geckoViewDependency not found in candy/upstream/app/build.gradle.kts")

abstract class GenerateLauncherShortcutResources : DefaultTask() {
    @get:Input
    abstract val applicationId: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val xmlDirectory = outputDirectory.dir("xml").get().asFile
        xmlDirectory.mkdirs()
        xmlDirectory.resolve("shortcuts.xml").writeText(
            """<?xml version="1.0" encoding="utf-8"?>
<shortcuts xmlns:android="http://schemas.android.com/apk/res/android">
    <shortcut
        android:shortcutId="launcher_new_tab"
        android:enabled="true"
        android:icon="@mipmap/ic_shortcut_new_tab"
        android:shortcutShortLabel="@string/new_tab_title"
        android:shortcutLongLabel="@string/command_new_regular_tab_name">
        <intent
            android:action="dev.sk2andy.materialbrowser.action.NEW_TAB"
            android:targetPackage="${applicationId.get()}"
            android:targetClass="dev.sk2andy.materialbrowser.LauncherShortcutActivity" />
    </shortcut>
    <shortcut
        android:shortcutId="launcher_new_private_tab"
        android:enabled="true"
        android:icon="@mipmap/ic_shortcut_private_tab"
        android:shortcutShortLabel="@string/incognito"
        android:shortcutLongLabel="@string/command_new_incognito_tab_name">
        <intent
            android:action="dev.sk2andy.materialbrowser.action.NEW_PRIVATE_TAB"
            android:targetPackage="${applicationId.get()}"
            android:targetClass="dev.sk2andy.materialbrowser.LauncherShortcutActivity" />
    </shortcut>
</shortcuts>
""".trimIndent(),
            Charsets.UTF_8,
        )
    }
}

abstract class GenerateGeckoContentTopInsetScript : DefaultTask() {
    @get:InputFile
    abstract val sourceFile: RegularFileProperty

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val source = sourceFile.get().asFile.readText(Charsets.UTF_8)
        val template = source
            .substringAfter("        \"\"\"\n", missingDelimiterValue = "")
            .substringBefore("\n        \"\"\".trimIndent()", missingDelimiterValue = "")
        check(template.isNotEmpty()) { "WebContentTopInsetScript template was not found." }
        val escapedDollar = "${'$'}" + "{'${'$'}'}"
        val script = template
            .trimIndent()
            .replace(escapedDollar, "${'$'}")
            .replace("${'$'}bridgeName", "CandyContentTopInset")
        check(escapedDollar !in script) {
            "WebContentTopInsetScript contains unresolved Kotlin dollar escapes."
        }
        val destination = outputFile.get().asFile
        destination.parentFile.mkdirs()
        destination.writeText(script + "\n", Charsets.UTF_8)
    }
}

android {
    namespace = "dev.sk2andy.materialbrowser"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        // Upstream's minSdk. A host app with a lower minSdk needs tools:overrideLibrary="dev.sk2andy.materialbrowser" and must keep Candy
        // behind an API 31 check (see README.md).
        minSdk = 31
        consumerProguardFiles(
            "upstream/app/proguard-rules.pro",
            "upstream/app/proguard-foss-rules.pro",
        )

        // upstream's values for its "foss" distribution (a library has no flavors / applicationId / versionName of its own)
        buildConfigField("String", "APPLICATION_ID", "\"$hostApplicationId\"")
        buildConfigField("String", "VERSION_NAME", "\"$candyVersionName\"")
        buildConfigField("int", "VERSION_CODE", candyVersionCode)
        buildConfigField("boolean", "ENABLE_GITHUB_UPDATES", "false")
        buildConfigField("boolean", "NIGHTLY_BUILD", "false")
        buildConfigField("boolean", "FOSS_DISTRIBUTION", "true")
        buildConfigField("boolean", "SYSTEM_WEBVIEW_ONLY", "false")
        buildConfigField("boolean", "TRUST_USER_CERTIFICATES", "false")
        // Firefox Android's public client registration requires its native WebChannel return path.
        buildConfigField("String", "MOZILLA_CLIENT_ID", "\"a2270f727f45f648\"")
        buildConfigField("String", "MOZILLA_REDIRECT_URI", "\"urn:ietf:wg:oauth:2.0:oob:oauth-redirect-webchannel\"")
        buildConfigField("boolean", "ENABLE_PERFORMANCE_DIAGNOSTICS", "false")
        buildConfigField("String", "RELEASE_NOTES_VERSION", "\"$candyVersionName\"")
    }

    sourceSets {
        getByName("main") {
            // src/main (CandyHost.kt) + the fetched upstream sources: main + the "foss" distribution + the "gecko" assets
            manifest.srcFile("upstream/app/src/main/AndroidManifest.xml")
            java.srcDirs("upstream/app/src/main/java", "upstream/app/src/foss/java")
            res.srcDirs("upstream/app/src/main/res", "upstream/app/src/foss/res")
            assets.srcDirs(
                "upstream/app/src/main/assets",
                "upstream/app/src/gecko/assets",
                layout.buildDirectory.dir("generated/candySyncIcons/assets").get().asFile,
                layout.buildDirectory.dir("generated/releaseNotes/assets").get().asFile,
                layout.buildDirectory.dir("generated/geckoPrivacy/assets").get().asFile,
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

androidComponents {
    onVariants { variant ->
        val capitalizedVariantName = variant.name.replaceFirstChar(Char::uppercaseChar)
        val generateLauncherShortcuts = tasks.register<GenerateLauncherShortcutResources>(
            "generate${capitalizedVariantName}LauncherShortcutResources",
        ) {
            applicationId.set(hostApplicationId)
        }
        variant.sources.res?.addGeneratedSourceDirectory(
            generateLauncherShortcuts,
            GenerateLauncherShortcutResources::outputDirectory,
        )
    }
}

val generateCandySyncDeviceIconAsset by tasks.registering(Copy::class) {
    val catalog = upstream.file("sync/protocol/device-icons-v1.json")
    inputs.file(catalog)
    from(catalog)
    into(layout.buildDirectory.dir("generated/candySyncIcons/assets"))
    rename { "candy_sync_device_icons_v1.json" }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

val generateGeckoFormDraftAsset by tasks.registering(Copy::class) {
    from(upstream.file("app/src/main/assets/web_text_operations.js"))
    from(upstream.file("app/src/main/assets/form_drafts.js"))
    into(layout.buildDirectory.dir("generated/geckoPrivacy/assets/candy_privacy"))
}

val generateGeckoPrivacyRuleAssets by tasks.registering(Sync::class) {
    val ruleAssets = listOf("candy_default_rules.txt")
    from(ruleAssets.map { fileName -> upstream.file("app/src/main/assets/$fileName") })
    into(layout.buildDirectory.dir("generated/geckoPrivacy/assets/candy_privacy/rules"))
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

val generateGeckoContentTopInsetScript by tasks.registering(GenerateGeckoContentTopInsetScript::class) {
    sourceFile.set(
        upstream.file("app/src/main/java/dev/sk2andy/materialbrowser/browser/WebContentTopInsetScript.kt"),
    )
    outputFile.set(
        layout.buildDirectory.file("generated/geckoPrivacy/assets/candy_privacy/content_top_inset.js"),
    )
}

// upstream packs its release notes (+ the screenshots they link to, tag-pinned URLs below docs/screenshots) as assets
val releaseNotesFile = upstream.file("release-notes/$candyVersionName.md").asFile
val releaseNotesImageFiles = providers.provider {
    val prefix = "https://raw.githubusercontent.com/sk2andy/candy-browser/v$candyVersionName/docs/screenshots/"
    if (!releaseNotesFile.isFile) {
        emptyList()
    } else {
        Regex("""!\[([^]]+)]\(([^)]+)\)""").findAll(releaseNotesFile.readText(Charsets.UTF_8))
            .mapNotNull { match ->
                match.groupValues[2].takeIf { it.startsWith(prefix) }
                    ?.removePrefix(prefix)
                    ?.let { name -> upstream.file("docs/screenshots/$name").asFile }
                    ?.takeIf(File::isFile)
            }
            .toList()
    }
}

val generateReleaseNotesAsset by tasks.registering(Sync::class) {
    inputs.files(releaseNotesImageFiles)
    if (releaseNotesFile.isFile) {
        from(releaseNotesFile) { rename { "candy_release_notes.md" } }
    }
    from(releaseNotesImageFiles) { into("release-notes-images") }
    into(layout.buildDirectory.dir("generated/releaseNotes/assets"))
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

tasks.named("preBuild").configure {
    dependsOn(generateCandySyncDeviceIconAsset)
    dependsOn(generateGeckoFormDraftAsset)
    dependsOn(generateGeckoPrivacyRuleAssets)
    dependsOn(generateGeckoContentTopInsetScript)
    dependsOn(generateReleaseNotesAsset)
}

dependencies {
    // upstream's :shared (Kotlin Multiplatform, Android target) and :pocket-runtime (JNI + ONNX), built from candy/upstream/ (see settings.gradle.kts)
    implementation(project(":candy-shared"))
    implementation(project(":candy-pocket"))
    implementation("com.optimaize.languagedetector:language-detector:0.6") {
        exclude(group = "com.intellij", module = "annotations")
    }
    // Optimaize requires an SLF4J 1.x binding in minified builds. Keep detector logging silent.
    runtimeOnly("org.slf4j:slf4j-nop:1.7.36")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    // GeckoView resolves Media3 core at 1.11.1; keep the system-session API on that same version.
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
    implementation("androidx.webkit:webkit:1.16.0")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("com.google.guava:guava:33.2.1-android")
    implementation("com.github.Dimezis:BlurView:version-3.2.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.23.2")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.24.3")
    implementation("com.lambdapioneer.argon2kt:argon2kt:1.6.0")
    implementation("org.mozilla.components:service-firefox-accounts:160.0")
    implementation("org.mozilla.components:browser-storage-sync:160.0")
    implementation("org.mozilla.components:support-appservices:160.0")
    implementation("org.mozilla.appservices:syncmanager:160.0")
    implementation("org.mozilla.components:lib-fetch-httpurlconnection:160.0")
    implementation("org.mozilla.telemetry:glean:70.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation(geckoViewDependency)
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material3:material3:1.4.0-alpha08")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
}
