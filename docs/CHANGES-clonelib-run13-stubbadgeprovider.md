# Run #13: Clone App `StubBadgeProvider` crash (ClassNotFoundException at start)

Crash: `Unable to get provider ...StubBadgeProvider: ClassNotFoundException` in `base.apk` (TECNO KN3, Android 15).

Changed files (nothing else):
- `app/build.gradle.kts`: appended hook `cloneVerify<Variant>` (check the APK after `package<Variant>`, repair an unsigned APK by adding the clone dex, fail otherwise).
- `.github/workflows/UltimateBuild.yml`: new step "Check Clone App classes in the APK" (all 55 `com.bly.*` providers must be in an APK dex; other components warn only).
- `README.md`, `docs/CLONELIB.md`: notes.

Not built or run here (no Gradle / SDK / phone).

## Build fix (run #13b): `app/build.gradle.kts` did not compile
`e: app/build.gradle.kts:222:32 Unresolved reference: net`, `223:22 Unresolved reference: nio`, `223:96 Cannot infer a type for this parameter`.
Cause: in a Gradle Kotlin script `java.net.URI` / `java.nio.file...` is read as the `java` extension. Fix: `import java.net.URI`, `java.nio.file.FileSystems`, `java.nio.file.Path` at the top of the file and the short names in the `cloneVerify<Variant>` hook. Nothing else changed.

## Run #14 (logcat): `SplashActivity` NullPointerException "Missing required view with ID"
Cause: the clone dex has the old resource numbers; Gradle drops the `id` of `<public>`, so aapt2 renumbered (0x7f0a01ff became `:j2me` id/force_opacity_for_offscreen_keys_toggle).
Changed: `app/build.gradle.kts` only (appended: `cloneStableIds`, `--stable-ids` via `androidResources.additionalParameters`, `cloneVerifyIds<Variant>`), plus `README.md` and `docs/CLONELIB.md` notes. Not built or run here.

