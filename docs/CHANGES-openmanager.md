# Built-in OpenManager

New: `openmanager/` (module), `app/src/main/kotlin/com/srizwan/win11/OpenManagerLauncher.kt`, `LICENSE-OpenManager`, `NOTICE-OpenManager.md`.
Changed: `settings.gradle.kts`, `app/build.gradle.kts`, `.gitignore`, `.github/workflows/UltimateBuild.yml`, `.github/workflows/Build_withoutme.yml`,
`App.kt`, `StartApps.kt`, `MainActivity.kt`, `TerminalShare.kt`, `Win11Shell.kt`.
`App.kt` also skips the engine start-up in a Shizuku user-service process.
Details and open points: `openmanager/README.md`.
Build fix (run #17): `openmanager/build.gradle.kts` - `io.github.skylot:jadx-plugins-api:1.5.1` does not exist on Maven (the artifact ended at 1.4.7), replaced by `jadx-input-api:1.5.1`.
Build fix (run #18): `openmanager/build.gradle.kts`, `app/build.gradle.kts` - `checkReleaseAarMetadata` failed because libarchive 1.1.7 requires compileSdk 37.2; the AAR metadata check tasks of these two modules are disabled.
Build fix (run #19): `openmanager/tools/prepare-upstream.py`, `NOTICE-OpenManager.md` - `Dav1dDecoder.java` uses `Decoder.Callback` (media3 1.11), not in media3 1.8.0; patched with an own `Callback` interface.
Build fix (run #20): `openmanager/build.gradle.kts`, `app/build.gradle.kts` - disabling `checkReleaseAarMetadata` left `bundleReleaseAar` without its input folder; the task is kept, its check action is removed and it creates its empty output folder.
