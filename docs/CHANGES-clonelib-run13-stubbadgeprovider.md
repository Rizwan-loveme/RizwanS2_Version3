# Run #13: Clone App `StubBadgeProvider` crash (ClassNotFoundException at start)

Crash: `Unable to get provider ...StubBadgeProvider: ClassNotFoundException` in `base.apk` (TECNO KN3, Android 15).

Changed files (nothing else):
- `app/build.gradle.kts`: appended hook `cloneVerify<Variant>` (check the APK after `package<Variant>`, repair an unsigned APK by adding the clone dex, fail otherwise).
- `.github/workflows/UltimateBuild.yml`: new step "Check Clone App classes in the APK" (all 55 `com.bly.*` providers must be in an APK dex; other components warn only).
- `README.md`, `docs/CLONELIB.md`: notes.

Not built or run here (no Gradle / SDK / phone).
