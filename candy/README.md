# :candy — Candy Browser as an AAR

Candy Browser (https://github.com/sk2andy/candy-browser) as an Android library, package `dev.sk2andy.materialbrowser` (upstream namespace kept).
Pinned in `UPSTREAM_VERSION` (commit). License and obligations: `../NOTICE-Candy.md` (**PolyForm Noncommercial 1.0.0** — read it before shipping).

The sources are **not** in the project zip. `tools/fetch-upstream.sh` fetches them into `candy/upstream/` and `tools/prepare-upstream.py` patches them
(every patch asserts its anchor, so a changed upstream fails at fetch time).

## Modules

| Module | Built from | Is |
|---|---|---|
| `:candy` | `candy/` + `candy/upstream/app/src/{main,foss,gecko}` | the browser (Gecko engine, Compose UI), library instead of application |
| `:candy-shared` | `candy/upstream/shared` | upstream's Kotlin Multiplatform `:shared` (Android target; the iOS targets are skipped on Linux) |
| `:candy-pocket` | `candy/upstream/pocket-runtime` | upstream's `:pocket-runtime` (JNI + ONNX Runtime, CMake, NDK 27.2.12479018) |

## Switch on / build the AAR

The modules are **off by default** (the signed release build of `:app` is not touched). Switch on with `CANDY_ENABLE=1` (env) or `-PcandyEnable=true`.

* GitHub: Actions -> "Build Candy Browser AAR" -> Run workflow. The run artifact `candy-aar` has the three `.aar` files and `candy-dependencies.txt`.
* Local: `CANDY_ENABLE=1 ./gradlew :candy:assembleRelease :candy-shared:assembleRelease :candy-pocket:assembleRelease`
  -> `candy/build/outputs/aar/candy-release.aar`, `candy/upstream/shared/build/outputs/aar/shared-release.aar`, `candy/upstream/pocket-runtime/build/outputs/aar/pocket-runtime-release.aar`.

An AAR does not contain its dependencies (GeckoView, Mozilla Components, Compose, OkHttp ...): the consuming app needs them too, see `candy-dependencies.txt`.
Inside this project, `implementation(project(":candy"))` brings everything.

## Which Candy build this is

Upstream's **foss** distribution: GeckoView engine, no Google Play services (no Cast, QR scanner, GenAI, Play credentials), `BuildConfig.ENABLE_GITHUB_UPDATES = false`,
no performance diagnostics. versionName / versionCode and the GeckoView version are read from upstream's own files.

## Using it from the host app (not done by default)

1. `app/build.gradle.kts`: `implementation(project(":candy"))`, and build with `CANDY_ENABLE=1` (or remove the `if (candyEnabled)` guards in `settings.gradle.kts`).
2. minSdk: Candy is minSdk 31, `:app` is 26. Add `tools:overrideLibrary="dev.sk2andy.materialbrowser"` to the `<uses-sdk>` of `:app`'s manifest and only start Candy on API 31+.
3. The host `Application.onCreate` must call `CandyHost.install(this)` in **every** process (Candy uses `:guestBubble`, `:guestCleanup`, `:engineRestart`, `:dataTransfer`).
4. Start it: `startActivity(Intent().setClassName(packageName, "dev.sk2andy.materialbrowser.MainActivity"))`.
5. `BuildConfig.APPLICATION_ID` of the library is `hostApplicationId` in `candy/build.gradle.kts` (`com.srizwan.win11`). Change it there if the app's package is renamed
   (the UltimateBuild package rename already replaces it, it is plain text).
6. Resource names are not prefixed: when `:app` depends on `:candy`, a name that exists in another module (`app_name`, `ic_launcher*`, `Theme.MaterialBrowser` ...) is resolved by merge priority.
   Check the merged result before shipping.

## State changes against upstream

See the header of `tools/prepare-upstream.py` and `build.gradle.kts`. In short: library instead of application, `<application>` tag emptied (host's Application is used),
default launcher alias disabled, `CandyApplication` replaced by `CandyHost.install(app)`, foss distribution fixed. The `MainActivity` http / https / text-share intent filters
are kept as upstream has them (the host app becomes a choice for "open link" when Candy is enabled).

## Not verified

This module was written without a Gradle build (the authoring environment could not reach Google / Maven / Mozilla hosts). `fetch-upstream.sh` and `prepare-upstream.py`
were run against the real pinned commit; the Gradle files, the Kotlin compile and the manifest merge are untested until the first workflow run.
