# CHANGES — built-in Storage Studio (android-storage), step 2: toolchain upgrade + :storagestudio module

New files
- `storagestudio/build.gradle.kts`, `storagestudio/consumer-rules.pro`, `storagestudio/src/main/AndroidManifest.xml`
- `storagestudio/src/main/kotlin/com/snatik/storage/app/StorageStudioFileProvider.kt`, `storagestudio/src/main/res/xml/ss_provider_paths.xml`
- `storagestudio/tools/prepare-upstream.py`, `docs/CHANGES-storagestudio-step2.md`

Changed files (on top of step 1)
- `build.gradle.kts`: AGP 9.4.0, Kotlin 2.4.20 (kotlin-android, compose, serialization), KSP 2.3.11, protobuf 0.10.0, stdlib pin 2.4.20, coroutines pin 1.11.0
- `gradle.properties`: `android.builtInKotlin=false`, `android.newDsl=false`
- `gradle/wrapper/gradle-wrapper.properties`: Gradle 9.7.1
- `settings.gradle.kts`: `include(":storagestudio")`
- `app/build.gradle.kts`: `implementation(project(":storagestudio"))`, packaging excludes
- `storagestudio/tools/fetch-upstream.sh`, `storagestudio/README.md`, `NOTICE-StorageStudio.md`
- `.github/workflows/UltimateBuild.yml`, `.github/workflows/Build_withoutme.yml`: Gradle 9.7.1 fallback, cache key includes `prepare-upstream.py`
