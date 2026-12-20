pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    // এই লাইনটি রিপোজিটরি কনফ্লিক্ট দূর করবে
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        // FreeReflection (used by the BlackBox engine in :Bcore)
        maven { url = uri("https://www.jitpack.io") }
        // :amaze (Amaze File Manager): upstream also lists this repository (it mirrors the old jcenter artifacts: material-dialogs 0.9.6.0, systembartint 1.0.4).
        // Last on purpose: Gradle only asks it for what the repositories above do not have.
        maven { url = uri("https://repository.liferay.com/nexus/content/repositories/public/") }
        // :candy (Candy Browser): GeckoView + Mozilla Components + Application Services + Glean. Only these groups are asked of this repository.
        maven {
            url = uri("https://maven.mozilla.org/maven2/")
            content {
                includeGroup("org.mozilla.geckoview")
                includeGroupByRegex("org\\.mozilla\\.(components|appservices|telemetry)(\\..*)?")
            }
        }
    }
}

// Amaze File Manager (:amaze): the upstream sources are fetched (and patched, see amaze/tools/prepare-upstream.py) HERE, before any project is configured,
// because the :amaze module compiles them. Same job as :ppsspp's fetchPpssppUpstream task, but at settings time. Quick no-op when amaze/upstream is already
// prepared for the pinned commit (amaze/UPSTREAM_VERSION). Needs bash + git + python3 (Linux / macOS / CI). Offline / own copy: AMAZE_SKIP_FETCH=1.
run {
    val amazeDir = File(settingsDir, "amaze")
    val fetchScript = File(amazeDir, "tools/fetch-upstream.sh")
    if (fetchScript.isFile) {
        try {
            val proc = ProcessBuilder("bash", fetchScript.absolutePath).directory(amazeDir).inheritIO().start()
            if (proc.waitFor() != 0) {
                throw GradleException("amaze/tools/fetch-upstream.sh failed (see the lines above). Needs bash, git and python3 and access to github.com.")
            }
        } catch (e: java.io.IOException) {
            if (!File(amazeDir, "upstream/.prepared").isFile) {
                throw GradleException("Cannot run bash to fetch Amaze File Manager (amaze/tools/fetch-upstream.sh): ${e.message}")
            }
        }
    }
}

// Storage Studio (sromku/android-storage, Apache-2.0) as a built-in app: the upstream sources are fetched HERE, before any project is configured,
// at the commit pinned in storagestudio/UPSTREAM_VERSION (same idea as the Amaze block above). Quick no-op when storagestudio/upstream is already present
// for that pin. Needs bash + git + python3 (Linux / macOS / CI).
// Offline / own copy: STORAGESTUDIO_SKIP_FETCH=1.
run {
    val studioDir = File(settingsDir, "storagestudio")
    val fetchScript = File(studioDir, "tools/fetch-upstream.sh")
    if (fetchScript.isFile) {
        try {
            val proc = ProcessBuilder("bash", fetchScript.absolutePath).directory(studioDir).inheritIO().start()
            if (proc.waitFor() != 0) {
                throw GradleException("storagestudio/tools/fetch-upstream.sh failed (see the lines above). Needs bash, git, python3 and access to github.com.")
            }
        } catch (e: java.io.IOException) {
            if (!File(studioDir, "upstream/.prepared").isFile) {
                throw GradleException("Cannot run bash to fetch Storage Studio (storagestudio/tools/fetch-upstream.sh): ${e.message}")
            }
        }
    }
}

// OpenManager (uamo11/OpenManager, GPL-3.0) as a built-in app: upstream sources are fetched at the commit pinned in openmanager/UPSTREAM_VERSION.
// MUST stay after the Amaze and Storage Studio blocks: its resource-clash scan reads their fetched resources. Needs bash + git + python3 (Linux / macOS / CI).
// Offline / own copy: OPENMANAGER_SKIP_FETCH=1.
run {
    val openManagerDir = File(settingsDir, "openmanager")
    val fetchScript = File(openManagerDir, "tools/fetch-upstream.sh")
    if (fetchScript.isFile) {
        try {
            val proc = ProcessBuilder("bash", fetchScript.absolutePath).directory(openManagerDir).inheritIO().start()
            if (proc.waitFor() != 0) {
                throw GradleException("openmanager/tools/fetch-upstream.sh failed (see the lines above). Needs bash, git, python3 and access to github.com.")
            }
        } catch (e: java.io.IOException) {
            if (!File(openManagerDir, "upstream/.prepared").isFile) {
                throw GradleException("Cannot run bash to fetch OpenManager (openmanager/tools/fetch-upstream.sh): ${e.message}")
            }
        }
    }
}

// Vault X (paradox1905006/Vault-X, GPL-3.0) as a built-in app: upstream sources are fetched at the commit pinned in vaultx/UPSTREAM_VERSION.
// MUST stay after the OpenManager block: :vaultx compiles against the ARSCLib classes inside OpenManager's APKEditor jar (openmanager/upstream/app/libs).
// Needs bash + git + python3 (Linux / macOS / CI). Offline / own copy: VAULTX_SKIP_FETCH=1.
run {
    val vaultXDir = File(settingsDir, "vaultx")
    val fetchScript = File(vaultXDir, "tools/fetch-upstream.sh")
    if (fetchScript.isFile) {
        try {
            val proc = ProcessBuilder("bash", fetchScript.absolutePath).directory(vaultXDir).inheritIO().start()
            if (proc.waitFor() != 0) {
                throw GradleException("vaultx/tools/fetch-upstream.sh failed (see the lines above). Needs bash, git, python3 and access to github.com.")
            }
        } catch (e: java.io.IOException) {
            if (!File(vaultXDir, "upstream/.prepared").isFile) {
                throw GradleException("Cannot run bash to fetch Vault X (vaultx/tools/fetch-upstream.sh): ${e.message}")
            }
        }
    }
}

// Fulguris (Slion/Fulguris, CPAL-1.0 / MPL-2.0) as a built-in app: upstream sources (+ its Preference and AppIntro submodules) are fetched at the commit
// pinned in fulguris/UPSTREAM_VERSION. MUST stay after the OpenManager block: its resource-clash scan reads the fetched resources of all three above.
// Needs bash + git + python3 (Linux / macOS / CI). Offline / own copy: FULGURIS_SKIP_FETCH=1.
run {
    val fulgurisDir = File(settingsDir, "fulguris")
    val fetchScript = File(fulgurisDir, "tools/fetch-upstream.sh")
    if (fetchScript.isFile) {
        try {
            val proc = ProcessBuilder("bash", fetchScript.absolutePath).directory(fulgurisDir).inheritIO().start()
            if (proc.waitFor() != 0) {
                throw GradleException("fulguris/tools/fetch-upstream.sh failed (see the lines above). Needs bash, git, python3 and access to github.com.")
            }
        } catch (e: java.io.IOException) {
            if (!File(fulgurisDir, "upstream/.prepared").isFile) {
                throw GradleException("Cannot run bash to fetch Fulguris (fulguris/tools/fetch-upstream.sh): ${e.message}")
            }
        }
    }
}

// QuickBall (chayanforyou/QuickBall, GPL-3.0) floating ball: upstream sources are fetched at the commit pinned in quickball/UPSTREAM_VERSION.
// Needs bash + git + python3 (Linux / macOS / CI). Offline / own copy: QUICKBALL_SKIP_FETCH=1.
run {
    val quickBallDir = File(settingsDir, "quickball")
    val fetchScript = File(quickBallDir, "tools/fetch-upstream.sh")
    if (fetchScript.isFile) {
        try {
            val proc = ProcessBuilder("bash", fetchScript.absolutePath).directory(quickBallDir).inheritIO().start()
            if (proc.waitFor() != 0) {
                throw GradleException("quickball/tools/fetch-upstream.sh failed (see the lines above). Needs bash, git, python3 and access to github.com.")
            }
        } catch (e: java.io.IOException) {
            if (!File(quickBallDir, "upstream/.prepared").isFile) {
                throw GradleException("Cannot run bash to fetch QuickBall (quickball/tools/fetch-upstream.sh): ${e.message}")
            }
        }
    }
}

// Podroid (ExTV/Podroid, GPL-2.0-or-later) rootless Podman / Alpine Linux VM: upstream sources are fetched at the commit pinned in podroid/UPSTREAM_VERSION, and the prebuilt VM
// files (QEMU, UML, kernel, initrd, rootfs) are taken out of the official release APK named in podroid/RELEASE_TAG (about 325 MB, curl with retries).
// Needs bash + git + python3 + curl (Linux / macOS / CI). Offline / own copy: PODROID_SKIP_FETCH=1 (sources in podroid/upstream) or PODROID_APK=/path/to/release.apk.
run {
    val podroidDir = File(settingsDir, "podroid")
    val fetchScript = File(podroidDir, "tools/fetch-upstream.sh")
    if (fetchScript.isFile) {
        try {
            val proc = ProcessBuilder("bash", fetchScript.absolutePath).directory(podroidDir).inheritIO().start()
            if (proc.waitFor() != 0) {
                throw GradleException("podroid/tools/fetch-upstream.sh failed (see the lines above). Needs bash, git, python3, curl and access to github.com.")
            }
        } catch (e: java.io.IOException) {
            if (!File(podroidDir, "upstream/.prepared").isFile) {
                throw GradleException("Cannot run bash to fetch Podroid (podroid/tools/fetch-upstream.sh): ${e.message}")
            }
        }
    }
}

// Candy Browser (sk2andy/candy-browser, PolyForm Noncommercial 1.0.0) as an Android library (AAR): :candy + upstream's :shared and :pocket-runtime as :candy-shared / :candy-pocket.
// OFF by default (the release build of :app does not depend on it): switch on with env CANDY_ENABLE=1 or -PcandyEnable=true (the CandyAar workflow does). When on, the upstream
// sources are fetched at the commit pinned in candy/UPSTREAM_VERSION and patched (candy/tools/prepare-upstream.py). Needs bash + git + python3 (Linux / macOS / CI).
// Offline / own copy: CANDY_SKIP_FETCH=1 (uses candy/upstream as it is).
val candyEnabled = System.getenv("CANDY_ENABLE") == "1" || settings.providers.gradleProperty("candyEnable").orNull == "true"
if (candyEnabled) {
    val candyDir = File(settingsDir, "candy")
    val fetchScript = File(candyDir, "tools/fetch-upstream.sh")
    if (fetchScript.isFile) {
        try {
            val proc = ProcessBuilder("bash", fetchScript.absolutePath).directory(candyDir).inheritIO().start()
            if (proc.waitFor() != 0) {
                throw GradleException("candy/tools/fetch-upstream.sh failed (see the lines above). Needs bash, git, python3 and access to github.com.")
            }
        } catch (e: java.io.IOException) {
            if (!File(candyDir, "upstream/.prepared").isFile) {
                throw GradleException("Cannot run bash to fetch Candy Browser (candy/tools/fetch-upstream.sh): ${e.message}")
            }
        }
    }
}

rootProject.name = "Win11"
include(":app")
// BlackBox engine (parallel apps / "Open in black box"): see NOTICE-BlackBox.md
include(":Bcore")
include(":black-reflection")
include(":compiler")
include(":blackbox")
include(":blackbox-gallery-stub")
// Built-in YouTube app (native client: NewPipeExtractor + Media3), package com.srizwan.YouTube
include(":youtube")
// Glass video player (Media3 ExoPlayer, 4K ready) + the built-in Video app, package com.srizwan.video.
// Used by the File Manager (video files), the Start menu and the Home screen.
include(":video")
// Glass Gallery (photos + albums + full-screen viewer), package com.srizwan.gallery.
// Used by the File Manager (image files), the Start menu and the Home screen.
include(":gallery")
// Own "Open with" / Share sheets and file picker (replaces the system chooser for this app's own calls), package com.srizwan.chooser.
// Own module, resources prefixed "ch_", glass UI, no text of its own. Used by :app, :gallery and :video. Built step by step, see README.md.
include(":chooser")
// J2ME Loader (Java ME games / apps, .jar + .jad) as the built-in "J2ME" app, package ru.playsoftware.j2meloader (upstream package kept).
// Upstream: https://github.com/nikita36078/J2ME-Loader (Apache-2.0), see NOTICE-J2ME-Loader.md. :j2me-dexlib is upstream's ":dexlib".
// Used by the Start menu, the Home screen, the rizwans2://j2me deep link and the File Manager (.jar / .jad files).
include(":j2me")
include(":j2me-dexlib")
// Built-in Camera app (CameraX: photo, video, front / back, flash, zoom, focus), package com.srizwan.camera, resources prefixed "cm_".
// Used by the Start menu, the Home screen, the rizwans2://camera deep link and the built-in Browser (page camera / file upload with capture).
include(":camera")
// PPSSPP (PSP emulator) as the built-in "PPSSPP" app, package org.ppsspp.ppsspp (upstream package kept: the JNI names depend on it).
// Upstream: https://github.com/hrydgard/ppsspp (GPL-2.0-or-later), pinned in ppsspp/UPSTREAM_VERSION (v1.20.4), see NOTICE-PPSSPP.md.
// The C++ core is NOT in the project zip: ppsspp/tools/fetch-upstream.sh clones it into ppsspp/upstream/ at build time.
// Resources prefixed "pp_". Used by the Start menu, the Home screen, the rizwans2://ppsspp deep link and the File Manager (.iso / .cso / .pbp), built step by step, see ppsspp/README.md.
include(":ppsspp")
// MAME (arcade emulator) as the built-in "MAME" app: MAME4droid (Current) v1.41.2 by Seleuco, MAME core 0.289, package com.seleuco.mame4droid (upstream package kept: the JNI names depend on it).
// Upstream: https://github.com/seleuco/MAME4droid-Current (GPL-2.0-or-later: the source headers say "version 2 or any later version"), pinned in mame/UPSTREAM_VERSION + mame/UPSTREAM_SHA256, see NOTICE-MAME4droid.md.
// The Java frontend is in the project; the MAME core libMAME4droid.so (367 MB) and res/raw/files.zip (64 MB) are NOT in the project zip: mame/tools/fetch-upstream.sh downloads them (SHA-256 checked) before every build.
// Resources prefixed "mm_". Built step by step, see mame/README.md. Start menu / Home icon / rizwans2://mame hooks: app/.../MameLauncher.kt (step 7).
include(":mame")
// Seal (video / audio downloader, yt-dlp) as the built-in downloader app, package com.junkfood.seal (upstream package kept: the sources import its R / BuildConfig).
// Upstream: https://github.com/JunkFood02/Seal (GPL-3.0), pinned in seal/UPSTREAM_VERSION + seal/UPSTREAM_COMMIT (v2.0.0-alpha.5), see NOTICE-Seal.md.
// The Kotlin sources are IN the project (seal/src, seal-color/src); the yt-dlp engine (Python, yt-dlp, FFmpeg, aria2c) is a Maven library, so nothing is fetched at build time.
// Resources prefixed "sl_". Built step by step, see seal/README.md. App hooks (Start menu, Home icon, rizwans2://seal, browser) come in part 6.
include(":seal-color")
include(":seal")
// TUI-ConsoleLauncher (Linux terminal launcher theme) as the built-in "Terminal" theme, package ohi.andre.consolelauncher (upstream package kept: the sources import its R / BuildConfig).
// Upstream: https://github.com/fandreuz/TUI-ConsoleLauncher (MIT), see NOTICE-TUI.md and the "Two launcher themes" section of README.md.
// Only the Java sources, resources (prefix "tui_") and a trimmed library manifest are in the project; :app stays the only HOME activity. Built step by step, see README.md (all 13 steps done: module, dependencies, sources, resources, Java references, manifest + licence, terminal screen as a normal activity, saved theme + routing, switch UI, shared lists + built-in apps, polish, final check; always part of every build, not an optional module).
include(":tui")
// Amaze File Manager (TeamAmaze/AmazeFileManager, GPL-3.0-or-later) as the built-in "Amaze" file manager app, package com.amaze.filemanager (upstream package kept: the sources import its R / BuildConfig).
// Upstream: https://github.com/TeamAmaze/AmazeFileManager, pinned in amaze/UPSTREAM_VERSION (commit), see NOTICE-Amaze.md and amaze/README.md.
// The sources are NOT in the project zip: amaze/tools/fetch-upstream.sh (run from this file, above) fetches them into amaze/upstream/ and amaze/tools/prepare-upstream.py patches them.
// One module for upstream's :app + :file_operations + :portscanner + :commons_compress_7z. Resources clashing with other modules are renamed "amz_".
// Used by the Start menu, the Home screen and the rizwans2://amaze deep link (App.kt now extends Amaze's AppConfig, see amaze/README.md).
include(":amaze")
// Storage Studio (sromku/android-storage, Apache-2.0) as the built-in "Storage Studio" app, package com.snatik.storage.app (upstream package kept: the sources import its R / BuildConfig).
// Upstream: https://github.com/sromku/android-storage, pinned in storagestudio/UPSTREAM_VERSION (commit), see NOTICE-StorageStudio.md and storagestudio/README.md.
// The sources are NOT in the project zip: storagestudio/tools/fetch-upstream.sh (run from the block above) fetches them into storagestudio/upstream/ and storagestudio/tools/prepare-upstream.py patches them.
// One module for upstream's :storage + :core:{fs,shell,apps,data,intents,capture,net} + :app. Built step by step, see storagestudio/README.md.
include(":storagestudio")
// OpenManager (uamo11/OpenManager, GPL-3.0) as the built-in "OpenManager" app: dual-pane file manager + APK / DEX tools, package me.zhanghai.android.files (upstream package kept).
// Pinned in openmanager/UPSTREAM_VERSION, see NOTICE-OpenManager.md and openmanager/README.md. Sources are fetched at build time (block above).
// Used by the Start menu, the Home screen, the terminal and the rizwans2://openmanager deep link.
include(":openmanager")
// Vault X (paradox1905006/Vault-X, GPL-3.0) as the built-in "Vault X" app: five UI styles, file manager, APK manager, Telegram cloud, share links, tools; package com.dparadox.vaultx (upstream package kept).
// Pinned in vaultx/UPSTREAM_VERSION, see NOTICE-VaultX.md and vaultx/README.md. Sources are fetched at build time (block above).
// Used by the Start menu, the Home screen, the terminal and the rizwans2://vaultx deep link.
include(":vaultx")
// Fulguris (Slion/Fulguris, CPAL-1.0 / MPL-2.0) as the built-in "Fulguris" browser, package "fulguris" (upstream namespace kept), runs in its own process.
// Pinned in fulguris/UPSTREAM_VERSION, see NOTICE-Fulguris.md and fulguris/README.md. Sources are fetched at build time (block above).
// :fulguris-preference and :fulguris-appintro build the two library submodules from fulguris/upstream/subs/.
// Used by the Start menu, the Home screen, the terminal and the rizwans2://fulguris deep link.
include(":fulguris")
include(":fulguris-preference")
include(":fulguris-appintro")
// QuickBall floating ball (:quickball), package io.github.chayanforyou.quickball, its own process. See NOTICE-QuickBall.md and quickball/README.md.
include(":quickball")
// Podroid (ExTV/Podroid): the built-in "Podroid" app, package com.excp.podroid (upstream kept), runs in its own process ":podroid". Pinned in podroid/UPSTREAM_VERSION + RELEASE_TAG,
// see NOTICE-Podroid.md and podroid/README.md. Sources and VM files are fetched at build time (block above).
// :podroid-terminal-emulator / :podroid-terminal-view build Podroid's vendored Termux terminal from podroid/upstream/.
include(":podroid")
include(":podroid-terminal-emulator")
include(":podroid-terminal-view")
// WhatsApp Web (:whatsapp), package com.srizwan.whatsapp: the built-in "WhatsApp Web" app, a WebView client of https://web.whatsapp.com with camera / microphone /
// location / file upload, message notifications (the page's Web Notifications are bridged to Android notifications, kept alive by a foreground service) and downloads.
// No third-party source code, nothing is fetched at build time. Resources prefixed "wa_". See whatsapp/README.md and docs/CHANGES-whatsapp.md.
// Used by the Start menu, the Home screen, the terminal and the rizwans2://whatsapp deep link.
include(":whatsapp")
// Candy Browser as an AAR (see the block above; only when candyEnabled). package "dev.sk2andy.materialbrowser" (upstream namespace kept). Pinned in candy/UPSTREAM_VERSION,
// see NOTICE-Candy.md and candy/README.md. :candy-shared (Kotlin Multiplatform, Android target) and :candy-pocket (JNI + ONNX Runtime) are built from candy/upstream/.
if (candyEnabled) {
    include(":candy")
    include(":candy-shared")
    include(":candy-pocket")
    project(":candy-shared").projectDir = File(settingsDir, "candy/upstream/shared")
    project(":candy-pocket").projectDir = File(settingsDir, "candy/upstream/pocket-runtime")
}
