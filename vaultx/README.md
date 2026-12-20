# :vaultx — built-in Vault X

[Vault X](https://github.com/paradox1905006/Vault-X) (GPL-3.0) as a built-in app, the same way `:openmanager`, `:storagestudio` and `:amaze` are built in.
License and changes: `../NOTICE-VaultX.md`. **The upstream sources are not in the project zip, they are fetched when the project is built.**

## Pieces

| piece | what it does |
|---|---|
| `UPSTREAM_VERSION` | pinned upstream commit (0.4.3, versionCode 37) |
| `tools/fetch-upstream.sh` | fetches that commit into `upstream/`, drops what is not compiled, runs the patch script. `VAULTX_SKIP_FETCH=1` = offline |
| `tools/prepare-upstream.py` | the patches (listed at its top). A patch whose anchor changed upstream stops the build |
| `build.gradle.kts` | one library module: Kotlin + Compose + Room (KSP), cloudflared download (as upstream), ARSCLib from OpenManager's jar |
| `src/main/AndroidManifest.xml` | own library manifest (changes in the comment at its top) |
| `src/main/kotlin/com/dparadox/vaultx/VaultXInit.kt` | lazy start-up (ServiceLocator, notification channels, TDLib recovery) and the Coil loader |
| `src/main/kotlin/com/dparadox/vaultx/VaultXFileProvider.kt` | own FileProvider subclass |
| `consumer-rules.pro` | upstream's R8 keep rules (`:app` does not minify today) |

## Entry points (in `:app`)

`VaultXLauncher.kt`, Start menu / Home entry (`StartApps.kt`), section and deep link `rizwans2://vaultx` (alias `rizwans2://vx`) in `MainActivity.kt`,
terminal `builtin` list (`TerminalShare.kt`), icon type (`Win11Shell.kt`). `App.kt` is untouched: nothing of Vault X starts until it is opened
(or one of its services / providers is used).

## What differs from the stand-alone app

- Opened from inside the launcher only: it is not listed in other apps' "Open with" / "Share" sheets or as a file picker (`PickerActivity`, `TextEditorActivity`,
  `InstallerActivity` are `exported="false"`). To add them, copy their intent filters from upstream's manifest into `src/main/AndroidManifest.xml` and set `exported="true"`.
  It stays available in the system file picker (documents provider, off until its switch in Vault X's Settings is on), for share servers, FTP and background audio.
- No self-update (update the host app instead). No second crash handler: the launcher's handler stays.
- Google Drive sign-in returns through `vaultx://drive` into Vault X's `MainActivity`.
- Public share links need `cloudflared`, which Gradle downloads at build time (arm64 only; skipped when offline). Own binary: `vaultx/src/main/jniLibs/arm64-v8a/libcloudflared.so`.

## Effects on the rest of the project

- Needs `openmanager/upstream` (its fetch runs first in `settings.gradle.kts` and CI): APK clone / merge / contents use the ARSCLib 1.3.9 classes inside OpenManager's
  `APKEditor-1.4.8.jar` (upstream Vault X: ARSCLib 1.4.0). A second copy from Maven would be a duplicate class.
- Gradle takes the higher version of shared libraries for the whole app: Ktor 3.5.2 (upstream 2.3.12), Room 2.8.5, Compose BOM 2026.08.00, coil 2.7.0, WorkManager 2.10.1.
- `:app` resource / manifest merge: Vault X declares `rikka.shizuku.ShizukuProvider` and `SystemForegroundService` exactly like the other modules, so they merge into one.

## Status

The fetch + patch script was run against the pinned commit and its result scanned. **Nothing was compiled or run** (no Android SDK / Google Maven where this was written).
Run `./gradlew :vaultx:compileReleaseKotlin`, then `:app:assembleRelease`; send the log of the first error and it becomes a patch.
Most likely first errors: Kotlin 1.9 -> 2.4 (K2) strictness in upstream's Compose code, Ktor 2 -> 3 API changes in `share/ShareServer.kt` and `stream/StreamServer.kt`, ARSCLib 1.4.0 -> 1.3.9 in `data/files/Apk*.kt`.
