# :openmanager — built-in OpenManager

[OpenManager](https://github.com/uamo11/OpenManager) (GPL-3.0) as a built-in app, the same way `:storagestudio` and `:amaze` are built in.
License and changes: `../NOTICE-OpenManager.md`. **The upstream sources are not in the project zip, they are fetched when the project is built.**

## Pieces

| piece | what it does |
|---|---|
| `UPSTREAM_VERSION` | pinned upstream commit (2.0.56) |
| `tools/fetch-upstream.sh` | fetches that commit into `upstream/`, drops what is not compiled, runs the patch script. `OPENMANAGER_SKIP_FETCH=1` = offline |
| `tools/prepare-upstream.py` | the patches (listed at its top). A patch whose anchor changed upstream stops the build |
| `build.gradle.kts` | one library module: Kotlin, Java (media3 dav1d), AIDL, CMake native code, `APKEditor-1.4.8.jar` |
| `src/main/AndroidManifest.xml` | own library manifest (changes in the comment at its top) |
| `src/main/kotlin/.../OpenManagerInit.kt` | start-up and the own preferences file |

## Entry points (in `:app`)

`OpenManagerLauncher.kt`, Start menu / Home entry (`StartApps.kt`), section and deep link `rizwans2://openmanager` (alias `rizwans2://om`) in `MainActivity.kt`,
terminal `builtin` list (`TerminalShare.kt`), icon type (`Win11Shell.kt`), start-up in `App.kt`.

## What differs from the stand-alone app

- Opened from inside the launcher only: it is not listed in other apps' "Open with" / "Share" sheets or as a file picker. It stays available in the
  system file picker (documents provider), as a Quick Settings tile (FTP server) and for background audio. To add "Open with", copy the intent filters of
  `SmartOpenActivity` from upstream's manifest into `src/main/AndroidManifest.xml` and set `exported="true"`.
- No self-update (update the host app instead). No separate crash screen handler: the launcher's handler stays.
- Native ABIs: `arm64-v8a,armeabi-v7a` (`-PopenmanagerAbis=...`). The AV1 software decoder (dav1d) exists for 64-bit only.
- Android 17 (target 37): LAN features (FTP / SFTP / SMB / WebDAV / web access) may need the local-network permission granted in the app's system settings;
  upstream does not request it.

## Effects on the rest of the project

- Gradle takes the higher version of shared libraries for the whole app: appcompat 1.8.0, material 1.14.0, fragment 1.9.1, OkHttp 5.1.0 (through dav4jvm),
  libsu 5.2.2 (also used by `:amaze`). Check the launcher's and Amaze's screens after the first build.
- `:app` replaces the other BouncyCastle artifacts with `jdk18on` and takes the first copy of duplicate txt / xml / properties files.

## Status

The fetch + patch script was run and its result scanned. **Nothing was compiled or run** (no Gradle / Google Maven where this was written).
Run `./gradlew :openmanager:compileReleaseKotlin`, then `:app:assembleRelease`; send the log of the first error and it becomes a patch.
