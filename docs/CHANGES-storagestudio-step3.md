# CHANGES — built-in Storage Studio (android-storage), step 3: start-up, API 28 gate, resource prefix

New files
- `storagestudio/src/main/kotlin/com/snatik/storage/app/StorageStudioInit.kt`
- `docs/CHANGES-storagestudio-step3.md`

Changed files (on top of step 2)
- `app/src/main/kotlin/com/srizwan/win11/App.kt`: `StorageStudioInit.init(this)` after `SealInit.init` (launcher process, errors logged)
- `app/src/main/AndroidManifest.xml`: `<uses-sdk tools:overrideLibrary="com.snatik.storage.app"/>`
- `storagestudio/build.gradle.kts`: minSdk 28 (upstream's value)
- `storagestudio/tools/prepare-upstream.py`: `ss_` prefix for all upstream resources and their references
- `storagestudio/src/main/AndroidManifest.xml`: `@string/ss_notif_title`, comment
- `storagestudio/README.md`, `NOTICE-StorageStudio.md`

Removed from step 2: `storagestudio/src/main/res/xml/ss_provider_paths.xml` (upstream's `provider_paths.xml` is now renamed to it by the script, a second copy would be a duplicate resource)
