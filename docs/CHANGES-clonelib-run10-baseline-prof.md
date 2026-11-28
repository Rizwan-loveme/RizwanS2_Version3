# Run #10: `:app:packageRelease` — `assets/dexopt/baseline.prof` already contains entry

## Log
```
Execution failed for task ':app:packageRelease'.
> Zip file '.../app-release-unsigned.apk' already contains entry 'assets/dexopt/baseline.prof', cannot overwrite
```
Run #10 got past `:clonelib:verifyReleaseResources` (the run #9 `bar_gravity` fix worked; the new log line listed the dropped attrs the clone still uses) and past
compile / R8 / dex. Everything else in the log is harmless: the `w:` deprecation warnings, the `Info: ... acra ... kotlin.Metadata 2.4.0` lines (R8 info), "Unable to strip libraries".

## Cause
CloneApp (apktool output) contains `assets/dexopt/baseline.prof` and `baseline.profm`. AGP puts the host's own baseline profile at the same path in the apk
(`mergeReleaseArtProfile` / `compileReleaseArtProfile`), so the packager meets two entries with one name. Assets have no `pickFirst`.

## Fix (`clonelib/build.gradle.kts`)
- New task `cloneCopyAssets` (Sync): copies CloneApp `assets/` to `build/clone-assets/` **without `dexopt/`**; everything else is copied unchanged.
  `:clonelib` uses that copy as its assets. The clone's profile only lists methods of the clone's old dex (an ART startup hint, not code), so nothing breaks without it.
- Every `*Assets*` task depends on `cloneCopyAssets` explicitly (same reason as `cloneSanitizeRes`: AGP does not follow a dependency hidden behind `srcDir(provider)`).
- Checked: the other 33 files of the clone's assets have no name in common with any `src/main/assets` of the host modules.
