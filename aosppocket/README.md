# AOSP Pocket (built-in Android guest)

Module `:aosppocket`, own process `:pocket`. Opened from the Start menu, Home screen, terminal and `rizwans2://aosppocket` (alias `pocket`).

- Needs Android 9+ and a 64-bit ARM phone. Upstream calls the project experimental.
- Guest images are not in the APK. Pocket Manager downloads them on first use (about 300 MB to 600 MB).
- Build: Java sources from `UPSTREAM_VERSION`; libraries and assets from the release APK in `RELEASE_TAG`, checked with `RELEASE_SHA256`. Update all three together.
- `libproot.so` is packaged as `libpocketproot.so` because `:ananbox` has its own.
- Upstream targets API 28. This app targets 37. If the guest does not start and the log says "Permission denied", build with `-PappTargetSdk=28`.
- Not built into an APK or run on a phone yet.
