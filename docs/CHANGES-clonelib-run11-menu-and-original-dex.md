# Run #11: Clone App is a menu item (not a theme card) + original dex instead of dex2jar jars

## 1. Menu
Clone App was a third card in the "Launcher theme" dialog. It is not a theme, so it is now a menu item of its own:
Start menu > user menu (the glass menu with "Settings") now shows **Settings, Clone App, Launcher theme**.
- `Win11Shell.showUserMenu`: new item "Clone App" (id 3), added only when `isCloneAppAvailable(ctx)` is true; a tap closes the Start menu and calls `ctx.openCloneApp()`.
- `ThemeSwitchUi.kt`: the third card and `clonePreview()` are removed. The dialog has the two theme cards again (Win11, Terminal) and nothing else changed there.
- `CloneAppLauncher.kt`: only the comments changed (same `CLONE_NAME`, `isCloneAppAvailable`, `openCloneApp`).

## 2. Log
```
java.lang.VerifyError: Rejecting class com.pengyou.cloneapp.SplashActivity that attempts to sub-type erroneous class com.pengyou.cloneapp.BaseActivity
Caused by: java.lang.VerifyError: Verifier rejected class com.pengyou.cloneapp.BaseActivity: void BaseActivity.onCreate(Bundle) failed to verify:
  [0x6F] 'this' argument 'Reference java.lang.Object' not instance of 'Reference: yt1'
```
## Cause
The jars in `CloneApp/clonelib/decompiled/jar` are dex2jar output. The clone's original dex was optimised by R8: where `new X()` has an empty constructor, the dex has
`new-instance v0, Le61;` + `invoke-direct {v0}, Ljava/lang/Object;-><init>()V`. dex2jar turns that into `new java/lang/Object`. In `BaseActivity.onCreate` (edge-to-edge setup)
five branches (SDK >= 30 / 29 / 28 / 26 / else) create such an object and then call `yt1.w(...)` on it, so the verifier sees `Object` where `yt1` is needed.
Counted in the original dex (androguard): **1491 such places in 917 classes**. So BaseActivity is only the first class that fails; patching single classes cannot work.

## Fix
- `clonelib/build.gradle.kts`: no classes any more (jar merge task, `hostOwnedPackages` and `api(files(jar))` removed). It keeps res, assets, native libs, manifest.
- `app/build.gradle.kts` (end of file): hook `cloneInjectOriginalDex` on `mergeDex<Variant>` / `mergeProjectDex<Variant>`. After the task has written the host's dex files, the 5 original files
  `clonelib-repo/clonelib/decompiled/dex/classes*.dex` are copied unchanged as `classesN+1.dex ...`. The clone dex is an input of the task (build cache key). The build fails if the
  folder is empty. Log line: `cloneInjectOriginalDex: 5 clone dex file(s) added ...`.
- Host classes come first in the class path, so androidx / kotlin / material / okhttp ... are still the host's versions (same as before with `hostOwnedPackages`).
- Dex format 035 / 037, fine for minSdk 26.
- `.github/workflows/UltimateBuild.yml`: the CloneApp check now needs `decompiled/dex/classes*.dex` instead of `decompiled/jar/*.jar`.

## Not tested here
No Android SDK / AGP could be downloaded in the sandbox, so the Gradle hook was written against the documented task names and NOT run. After the CI run check:
(1) the log has `cloneInjectOriginalDex: 5 clone dex file(s) added`; (2) the apk has more `classesN.dex` than before (unzip -l); (3) Start menu > user menu shows "Clone App"; (4) tapping it opens the splash screen without VerifyError.
If the log line is missing, the dex folder name of the task differs: send the `:app:mergeDexRelease` lines of the log.

## Run #12 fix (build log)
`:app` script compilation failed: `Unresolved reference: io` / `nio` (build.gradle.kts 165:31, 166:18). Inside the task lambda the name `java` is the Gradle `java` extension, so
`java.io.File` / `java.nio.file.Files` did not resolve. Fixed with imports at the top of `app/build.gradle.kts` (`File`, `Files`, `StandardCopyOption`) and the short names in the hook.

## Run #13 fix (second build log)
Run #12 got past script compilation and the hook ran (`cloneInjectOriginalDex: 5 clone dex file(s) added ... (after the host's 7)`), then
`:app:l8DexDesugarLibRelease FAILED: Type androidx.profileinstaller.ProfileInstallReceiver is defined multiple times: classes10.dex, classes3.dex`.
The L8 (core library desugaring) task reads the WHOLE merged dex folder, and the clone dex repeats androidx classes.
Fix: the copy no longer happens inside `mergeDex<Variant>`. New tasks `cloneInjectOriginalDexRelease` / `...Debug` (app/build.gradle.kts, end): depend on the merge task, run after
`l8DexDesugarLib<Variant>` and the ART profile tasks, and `package<Variant>` depends on them. So only the packager sees the clone dex.
Check in the next log: `cloneInjectOriginalDexRelease: 5 clone dex file(s) added` appears AFTER `:app:l8DexDesugarLibRelease`.
