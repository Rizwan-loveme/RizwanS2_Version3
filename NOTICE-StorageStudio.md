# Storage Studio (android-storage) notice

The `:storagestudio` module (added step by step) is **Storage Studio**, the app that grew out of the `android-storage` library,
https://github.com/sromku/android-storage, by Roman Kushnarenko (sromku) and contributors.
Pinned in `storagestudio/UPSTREAM_VERSION`: commit `f22296e82dd67ed910115f641f018e1dda591014` (2026-09-23, "Music picker: preview each song before choosing"; upstream has no release tags).

License: **Apache License, Version 2.0** (see `LICENSE-StorageStudio`).
Third-party code it bundles keeps its own license: the native RAW pipeline uses LibRaw (`app/src/main/cpp/libraw`: LGPL-2.1 or CDDL-1.0, see the
`COPYRIGHT`, `LICENSE.LGPL` and `LICENSE.CDDL` files inside the fetched folder); the libraries it depends on (Compose, Media3, Koin, Coil, Ktor, jadx, ZXing,
Shizuku and others) are listed in upstream's Gradle files.

The sources are **not** stored in the project zip: `storagestudio/tools/fetch-upstream.sh` fetches exactly that commit into `storagestudio/upstream/`
before every build (from `settings.gradle.kts` and from CI). The corresponding source of the shipped code is the pinned upstream commit plus
the `storagestudio/` folder of this project plus the changes listed below.

Changes made for Win11 (the "state changes" rule of Apache-2.0 section 4(b)):
- Step 1: none to upstream code. The sources are only fetched into `storagestudio/upstream/`; tests, docs, screenshots, the demo Gradle wrapper, the signing template and the changelog are removed after the fetch.
- Step 2: `app/src/main/kotlin/com/snatik/storage/app/util/Intents.kt`: the FileProvider authority `"${context.packageName}.provider"` (already used by :seal) became `"${context.packageName}.storagestudio.provider"` (`storagestudio/tools/prepare-upstream.py`).
- Step 2: the module manifest (`storagestudio/src/main/AndroidManifest.xml`) is upstream's with the `<application>` attributes and the launcher filter removed and its own FileProvider subclass (`StorageStudioFileProvider`, `ss_provider_paths`); the Gradle build is `storagestudio/build.gradle.kts`.
- Step 3: `prepare-upstream.py` renames every resource upstream defines with the prefix `ss_` (values of type string, plurals, bool, color; the files in `res/xml` and `res/mipmap-*`) and the matching `R.<type>.<name>` references in all Kotlin sources and `@type/name` references in resource files.
- Step 3: `storagestudio/src/main/kotlin/com/snatik/storage/app/StorageStudioInit.kt` (new, Win11 code) replaces upstream's `StorageApp` Application class, which is not used (its start-up is called from the launcher's `App.kt`).
- Step 4: no change to upstream code. The native sources (`rawdev.cpp`, LibRaw) are compiled by `storagestudio/build.gradle.kts` with upstream's CMakeLists.txt, NDK and ABIs set by this project (see `storagestudio/README.md`). LibRaw's COPYRIGHT, LGPL and CDDL texts are in `storagestudio/licenses/`.
- Step 5 and step 6: no change to upstream code (launcher hooks and checks are Win11 code in `app/`; step 6 only scans and documents).
- Later steps will list here every further patch, as `amaze/tools/prepare-upstream.py` does for Amaze.
