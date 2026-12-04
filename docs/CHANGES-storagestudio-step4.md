# CHANGES — built-in Storage Studio (android-storage), step 4: native RAW library (LibRaw)

New files
- `storagestudio/licenses/LibRaw-COPYRIGHT`, `storagestudio/licenses/LibRaw-LICENSE.LGPL`, `storagestudio/licenses/LibRaw-LICENSE.CDDL`
- `docs/CHANGES-storagestudio-step4.md`

Changed files (on top of step 3)
- `storagestudio/build.gradle.kts`: `ndkVersion` (root `ndkVer`), `ndk.abiFilters` + `externalNativeBuild.cmake` (c++17, android-28, c++_static), CMake path `upstream/app/src/main/cpp/CMakeLists.txt` (3.22.1), property `storagestudioAbis` (default arm64-v8a)
- `gradle.properties`: commented `storagestudioAbis` line
- `storagestudio/README.md`, `NOTICE-StorageStudio.md`
