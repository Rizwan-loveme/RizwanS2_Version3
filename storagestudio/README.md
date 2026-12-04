# :storagestudio — built-in Storage Studio (android-storage)

Storage Studio (https://github.com/sromku/android-storage, Apache-2.0) as a built-in app, the same way `:amaze` is built in.
See `../NOTICE-StorageStudio.md` for license and changes. **The upstream sources are not in the project zip, they are fetched when the project is built.**

## How the fetch works

| piece | what it does |
|---|---|
| `UPSTREAM_VERSION` | the pinned upstream **commit** (one line; upstream has no tags). Change it to move to another version |
| `tools/fetch-upstream.sh` | `git fetch --depth 1` of that commit into `upstream/`, removes tests / docs / screenshots / demo wrapper, runs `prepare-upstream.py`, writes `upstream/.prepared` (= commit + hash of both scripts). Does nothing when that line already matches |
| `tools/prepare-upstream.py` | the patches to upstream code (each must match exactly once, listed in `../NOTICE-StorageStudio.md`). Step 2: the FileProvider authority in `Intents.kt` |
| `../settings.gradle.kts` | runs the fetch script **before any project is configured**. `STORAGESTUDIO_SKIP_FETCH=1` = use `upstream/` as it is (offline) |
| CI (`UltimateBuild.yml`, `Build_withoutme.yml`) | caches `storagestudio/upstream` (key = pin + script) and runs the script in its own step |

Needs `bash`, `git`, `python3` and access to github.com. `storagestudio/upstream/` is in `.gitignore`.

## What upstream contains (for the next steps)

- `storage/`: the 2017 library, rewritten in Kotlin (7 files, no dependencies), `com.snatik.storage`
- `core/{fs,shell,apps,data,intents,capture,net}`: seven library modules (about 77 Kotlin files)
- `app/`: the Compose app, `com.snatik.storage.app` (about 189 Kotlin files, resources, native LibRaw in `src/main/cpp`)

## Toolchain upgrade (step 2)

Upstream needs Kotlin 2.4.20 / AGP 9.4.0 (its libraries carry Kotlin 2.4 metadata that the old 2.2.10 compiler cannot read), so the whole project moved:
AGP 8.13.2 -> 9.4.0, Gradle 8.14.3 -> 9.7.1 (wrapper + the CI fallback), Kotlin 2.2.10 -> 2.4.20 (plugins, stdlib pin), KSP -> 2.3.11, protobuf plugin -> 0.10.0, coroutines pin -> 1.11.0.
`gradle.properties` gets `android.builtInKotlin=false` and `android.newDsl=false`: the modules still apply `org.jetbrains.kotlin.android` and the old DSL types.
**Not built where this was written** (no access to Google Maven). Before this step the project was on AGP 8.13.2 because `:Bcore` (Groovy + ndkBuild) did not work with AGP 9.
If the first build fails in `:Bcore` or another old module, the log names it; that is a toolchain item, not a Storage Studio item.

## The module (step 2)

- `build.gradle.kts`: ONE library module for upstream's nine Gradle modules (source dirs `upstream/{storage,core/*,app}/src/main/kotlin`, res + assets from `upstream/app`), namespace `com.snatik.storage.app`, minSdk 28 (step 3), Java 21,
  Compose + serialization + KSP (Room), dependencies = upstream's `libs.versions.toml` (Room 2.8.5 like `:seal`)
- `src/main/AndroidManifest.xml`: upstream's manifest without the `<application>` attributes and without the launcher filter, own FileProvider (see the comment at its top)
- `src/main/kotlin/.../StorageStudioFileProvider.kt`, `consumer-rules.pro`
- `:app` depends on the module, `settings.gradle.kts` includes it, `:app` packaging excludes the Ktor / jadx metadata duplicates

## Step 3: start-up, minSdk, resources

- **API 28+.** The module has minSdk 28 like upstream; `:app` (minSdk 26) carries `<uses-sdk tools:overrideLibrary="com.snatik.storage.app"/>` in its manifest. Below API 28 nothing of Storage Studio runs:
  `StorageStudioInit.isSupported` is false and `init` returns at once; the Start menu / Home hooks (step 5) use it to say "needs Android 9". This replaces an API-by-API audit of the 270 upstream files.
- **Start-up.** `StorageStudioInit.init(app)` (module class) does what upstream's `StorageApp.onCreate` does: Koin (`appModule` is loaded into the Koin that `SealInit` already started, or Koin is started when it is not running),
  the Coil 3 image loader (`SingletonImageLoader.setSafe`, because the Win11 `App` is Amaze's `AppConfig` and cannot be the loader factory), `PrivilegeManager.start()`, `AppEventLog.schedule` + first reconcile.
  `App.kt` calls it after `SealInit.init` (order matters: `SealInit` starts Koin only if nobody has), launcher process only, errors only logged.
- **Resources.** `tools/prepare-upstream.py` prefixes everything upstream defines with `ss_`: 1889 string / plurals / bool / color names, `xml/` and `mipmap-*` files, and 2306 `R.xxx.name` references in Kotlin (`android.R.*` untouched).
  `Theme.Storage` keeps its name. The manifest uses `@string/ss_notif_title` and `@xml/ss_provider_paths`.
- **Not done: compiling.** Nothing was built (no Gradle / Google Maven here), so the "first compile fixes" are whatever your first `:storagestudio:compileDebugKotlin` reports; send the log and the fixes go into `prepare-upstream.py`.

## Step 4: native RAW library (LibRaw)

- `build.gradle.kts` builds `upstream/app/src/main/cpp/CMakeLists.txt` (CMake 3.22.1, the version the CI already installs): `rawdev.cpp` (JNI, class `RawDeveloper`) + LibRaw (75 translation units, no libjpeg / lcms / jasper) into `librawdev.so`,
  with the project's NDK (`ext.ndkVer`, the one :Bcore / :j2me / :ppsspp / :mame use; upstream: 28.2), `-std=c++17`, platform android-28, static libc++ (no `libc++_shared.so` clash).
- ABIs: `arm64-v8a` by default (like :ppsspp / :mame). More: `-PstoragestudioAbis=arm64-v8a,armeabi-v7a,x86_64` (or the line in `gradle.properties`). `:app`'s `-PapkAbis` still filters the whole APK.
  On an ABI without the library the app works and only RAW developing is missing (`RawDeveloper` loads it inside `runCatching`).
- Checked here: `rawdev.cpp` and all 75 LibRaw files pass a host g++ `-std=c++17 -fsyntax-only` with the same defines (`NO_JPEG NO_LCMS NO_JASPER LIBRAW_NODLL`; stub Android headers for `jni.h` / `bitmap.h` / `log.h`);
  the real NDK build was not run.
- Licenses: LibRaw is LGPL-2.1 or CDDL-1.0 (your choice); `licenses/` holds its COPYRIGHT and both license texts. `librawdev.so` is a shared library, so the LGPL relinking right is kept by the fetched source + this build file.

## Step 5: entry points

All in `app/src/main/kotlin/com/srizwan/win11/`, same pattern as Seal / MAME:
- `StorageStudioLauncher.kt` (new): `STUDIO_NAME` ("Storage Studio"), `isStorageStudioSupported()` (= `StorageStudioInit.isSupported`, API 28+), `MainActivity.openStorageStudio()` (starts `StorageStudioInit` if needed, then opens `com.snatik.storage.app.MainActivity`; below API 28 only a toast "needs Android 9 or newer")
- `StartApps.kt`: Start menu / Home entry (section `storagestudio`, drive-stack icon, violet), only on API 28+ (the Home screen icon is the Start entry pinned, as for the other built-in apps)
- `MainActivity.kt`: section branch + deep link `rizwans2://storagestudio` (alias `rizwans2://studio`)
- `TerminalShare.kt`: the terminal's `builtin` list; `Win11Shell.kt`: icon type `STUDIO` (path, colour)

## Step 6: final checks (static, nothing compiled or run)

- Resource scan: upstream at the pinned commit was fetched and `prepare-upstream.py` run on it; no `R.<type>.<name>` reference in the Kotlin sources was left without the `ss_` prefix (upstream has no Java files and no `getIdentifier` lookups). The module manifest only uses `@string/ss_notif_title` and `@xml/ss_provider_paths`, both defined after the rename; `Theme.Storage` exists in `values` and `values-night`.
- Manifest merge: `:app` declares no `<provider>`, so the authorities `${applicationId}.shizuku` and `${applicationId}.storagestudio.provider` clash with nothing in this project state. The module's permissions are ones `:app` already declares (the merger combines them; the narrower `maxSdkVersion` on READ/WRITE_EXTERNAL_STORAGE stays on the module's lines).
- Class lookups: everything `StorageStudioInit` and `StorageStudioLauncher` use (`appModule`, `PrivilegeManager`, `AppEventLog.schedule`, `AppIconFetcher`/`AppIconKeyer`, `RawImageFetcher.Factory`/`RawImageKeyer`, `com.snatik.storage.app.MainActivity`) exists upstream; the hooks in `App.kt`, `StartApps.kt`, `MainActivity.kt`, `TerminalShare.kt`, `Win11Shell.kt` are all present.

## Known items for the next steps

- Shizuku (open, needs your `:shizuku` work): `:storagestudio` takes `dev.rikka.shizuku:api` and `:provider` 13.1.5 from Maven, and its manifest declares `rikka.shizuku.ShizukuProvider` with the authority `${applicationId}.shizuku`. When the `includeShizuku` flag is on and the Maven Shizuku artifacts are replaced by the local modules (as done for `:mika`), `:storagestudio` must use the same local modules, otherwise the same classes arrive twice. The provider declaration must also match the one of `:shizuku` (same class and attributes) or be dropped from one of the two manifests. Harmless while the flag is off.
- Compile errors from steps 2 to 5 and the real NDK build are unchecked: run `./gradlew :app:assembleDebug` and send the log, each fix becomes a patch.

## Steps

| step | what | state |
|---|---|---|
| 1 | pin, fetch script, settings fetch block, CI cache + fetch, `.gitignore`, notice, license | done |
| 2 | Kotlin 2.4.20 / AGP 9.4.0 upgrade, `:storagestudio` library module (one module for `storage`, `core/*`, `app`), manifest, FileProvider authority, dependencies | done |
| 3 | API 28 gate (`overrideLibrary`), start-up from `App.kt` (`StorageStudioInit`), `ss_` resource prefix | done (compile not run) |
| 3b | first compile fixes (from your build log) | 2nd log: `:storagestudio` Kotlin compile ran with warnings only; `:seal` consumer-rules.pro `-dontobfuscate` removed (AGP 9). 1st log: manifest merge fixed (WRITE_EXTERNAL_STORAGE maxSdkVersion 29, `tools:replace`); native LibRaw arm64 build ran through; Kotlin compile still unseen |
| 4 | native LibRaw build (CMake, NDK, `-PstoragestudioAbis`) | done (NDK build not run) |
| 5 | hooks: Start menu, Home icon, `rizwans2://storagestudio`, terminal list | done (not run) |
| 6 | final check (resource / reference scan, manifest merge review, class lookups), docs, full flat zip | done (static only) |
