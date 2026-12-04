# CHANGES — built-in Storage Studio (android-storage), step 6b: first CI log

Log: `:app:processReleaseMainManifest` failed with one merge error: `uses-permission#android.permission.WRITE_EXTERNAL_STORAGE@maxSdkVersion` = 28 in `:app`, 29 in `:storagestudio`.

New files
- `docs/CHANGES-storagestudio-step6b.md`

Changed files (on top of step 6)
- `app/src/main/AndroidManifest.xml`: WRITE_EXTERNAL_STORAGE now `maxSdkVersion="29"` with `tools:replace="android:maxSdkVersion"` (adds the permission on Android 10 only; the app's other versions are unchanged)
- `storagestudio/README.md`: step table row 3b

What the log showed besides the error
- `:storagestudio` native build (CMake, LibRaw, arm64-v8a) ran through; only `NO_LCMS` / `NO_JPEG` / `NO_JASPER` macro-redefined warnings (the command-line defines and LibRaw's headers both set them, harmless)
- `:storagestudio` resources, R file and KSP ran; its Kotlin compile and `:app` compile did not run yet (the build stopped at the manifest), so compile errors may still follow
- Warnings only: AGP 9 says the `org.jetbrains.kotlin.android` plugin in `:storagestudio` is no longer needed; `extractNativeLibs` in `:app`'s manifest (line 75) should be removed (AGP upgrade assistant), both unrelated to the failure
