# :amaze — built-in Amaze File Manager

Amaze File Manager (https://github.com/TeamAmaze/AmazeFileManager, GPL-3.0-or-later) as the built-in **"Amaze"** app, package `com.amaze.filemanager`
(upstream package kept: the sources import its `R` / `BuildConfig`). See `../NOTICE-Amaze.md` for license and the list of changes.
It works like `:ppsspp`: **the upstream sources are not in the project zip, they are fetched when the project is built.**

## How the fetch works

| piece | what it does |
|---|---|
| `UPSTREAM_VERSION` | the pinned upstream **commit** (one line). Change it to move to another Amaze version, then check the patches below still apply |
| `tools/fetch-upstream.sh` | `git fetch --depth 1` of that commit into `upstream/`, drops tests / docs / the Rust crate, runs `prepare-upstream.py`, writes `upstream/.prepared` (= commit + hash of the patch script). Does nothing when that line already matches |
| `tools/prepare-upstream.py` | the patches (below). Every text patch asserts its anchor is found exactly once, so a changed upstream stops the fetch with a clear message |
| `../settings.gradle.kts` | runs the fetch script **before any project is configured** (the module compiles the fetched sources). `AMAZE_SKIP_FETCH=1` = use `upstream/` as it is (offline) |
| CI (`UltimateBuild.yml`, `Build_withoutme.yml`) | caches `amaze/upstream` (key = pin + both scripts) and runs the script in its own step, so a fetch / patch error shows early |

Needs `bash`, `git`, `python3` and access to github.com (Linux / macOS / CI; on Windows use WSL or Git Bash). `amaze/upstream/` is in `.gitignore`.

## Module layout (`build.gradle.kts`)

One Android library for upstream's four modules: `app` (+ its `fdroid` flavor), `file_operations`, `portscanner`, `commons_compress_7z`
(their packages differ, nothing clashes). Own manifest in `src/main/AndroidManifest.xml`; `src/main/java/.../AmazeFileProvider.java` is the only Java file of this project.
Dependencies are listed in `build.gradle.kts` with upstream's versions, except Room 2.8.5 and OkHttp 4.12.0 (same as `:j2me` / `:seal` / `:youtube`).
`:app` only adds `implementation(project(":amaze"))` and the packaging excludes for the duplicate licence files of Amaze's libraries.

## The patches (`prepare-upstream.py`)

1. **Application class.** Amaze casts `getApplication()` to `AppConfig` in `BasicActivity`, four services and more, so Win11's `App` now **extends `AppConfig`**
   (`AppConfig -> GlideApplication -> MultiDexApplication -> Application`). Because `App` also runs in the BlackBox, `:midlet` and `:mame` processes,
   `AppConfig` is patched to be cheap: `onCreate` only stores the instance; the old `onCreate` body (SSH config, Room databases, SMB handler, utilities provider,
   StrictMode policy) is `amazeLazyInit()`, called the first time `getInstance()`, `getUtilsProvider()`, `getUtilsHandler()`, `getExplorerDatabase()` or `getUtilitiesDatabase()` is used.
   ACRA is not started (it would replace the launcher's crash handler); `GlideApplication` no longer calls `Glide.get` in `onCreate`.
2. **No Rust.** `NativeOperations.isDirectory` (the only function of upstream's `rootoperations` JNI library) is `java.io.File(path).isDirectory`.
3. **Old language codes** `values-id/he/yi` -> `values-in/iw/ji`.
4. **Resource clashes.** The script compares Amaze's resources with `*/src/main/res` of every other module and renames the clashing ones with `amz_` in the definitions and in all
   Java / Kotlin / XML references. Today: `string/author, change, close, create, error, install, save, search, warning` and `xml/preferences` (clash with `:j2me`).
   The two `mipmap/ic_launcher*` clashes are left alone (the app's icon is used in Amaze's About screen). A clash of another type prints a WARNING instead of failing.
5. **Fingerprint check.** `SecurityPrefsFragment` used `android.hardware.fingerprint.FingerprintManager`, which is not in the compileSdk 37 `android.jar` ("Unresolved reference").
   It now asks `androidx.biometric.BiometricManager.canAuthenticate(BIOMETRIC_WEAK)` (the class `DecryptFingerprintDialog` already uses): hardware present = `BIOMETRIC_SUCCESS` or
   `BIOMETRIC_ERROR_NONE_ENROLLED`, "not enrolled" = `BIOMETRIC_ERROR_NONE_ENROLLED`.
6. **Task-description icon.** `ThemedActivity.onCreate` cast `R.mipmap.ic_launcher` to `BitmapDrawable`. That resource is the host app's *adaptive* icon (the `mipmap/ic_launcher` clash above), so
   Amaze's `MainActivity` crashed on start with `ClassCastException: AdaptiveIconDrawable cannot be cast to BitmapDrawable`. A small helper now draws any drawable into a bitmap.
7. **Search sort icon colour.** `SearchView` read `com.google.android.material.R.color.accent_material_light`. Material 1.11 (what `:app` resolves) does not have that field at runtime, so
   Amaze's `MainActivity` crashed on start with `NoSuchFieldError: accent_material_light` (it compiled because Amaze was written for Material 1.5). The same colour (teal 500, `#009688`) is used as a literal.

Not a patch but needed for the same reason: `build.gradle.kts` passes `room.generateKotlin=false` to KSP. Upstream's DAOs are Java; Room 2.7+ would generate Kotlin for them by default
and that code does not compile against the Java platform types ("Return type mismatch" / "Argument type mismatch" in `*Dao_Impl.kt`). Java output is what upstream compiles too.

## How it is opened (`app/.../AmazeLauncher.kt`)

- Start menu / Home screen: entry **"Amaze"** (`StartApps.kt`, section `amaze`, `MainActivity.kt`), vector icon (`Win11Shell.kt`), terminal `builtin` list (`TerminalShare.kt`).
- Deep link `rizwans2://amaze`, and `rizwans2://amaze?path=/storage/emulated/0/Download` to start in that folder (existing folder on the shared storage only, same rule as `rizwans2://files?path=`).
- Amaze's `MainActivity` is `singleInstance` (own task, like PPSSPP) and has no launcher / share / open-with intent filters, so it does not appear in other apps' lists.
  Amaze asks for its storage / all-files permission itself on first start.

## Not done / things to check on the first build

- **Not built or run here.** The sandbox could not reach Maven / Google repositories, so nothing was compiled. The fetch + patch script was run against the pinned commit and the manifest class / resource
  references were checked, but Gradle, KSP (Room, Glide), Kotlin and the manifest merge have not been run. Expect to read the first CI log.
- Repositories: `settings.gradle.kts` got the Liferay mirror (upstream lists it too) for the old jcenter-only artifacts (`material-dialogs 0.9.6.0`, `systembartint 1.0.4`); JitPack was already there (`MPAndroidChart`, `AmazeTrashBin`).
- Material Components: `:app` uses 1.11.0, Amaze was tested on 1.5.0 ("1.5 requires targetSdk 31" in upstream's catalog); Gradle resolves 1.11.0 for the whole app, so some Amaze widgets / dialogs can look slightly different.
- `network_security_config` (cleartext only for 127.0.0.1) is application-level and is not merged; the launcher's own policy applies.
- RAR archives are not supported (F-Droid flavor stubs), cloud storage plugins (CloudRail) are stubs.
- Amaze's own app shortcuts, "Open with Amaze" / "Save to Amaze" entries and the QS tile for the FTP server are not registered.
