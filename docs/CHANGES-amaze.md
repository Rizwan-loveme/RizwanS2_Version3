# CHANGES — built-in Amaze File Manager (:amaze)

New files
- `amaze/build.gradle.kts`, `amaze/consumer-rules.pro`, `amaze/UPSTREAM_VERSION`, `amaze/README.md`
- `amaze/tools/fetch-upstream.sh`, `amaze/tools/prepare-upstream.py`
- `amaze/src/main/AndroidManifest.xml`, `amaze/src/main/java/com/amaze/filemanager/AmazeFileProvider.java`
- `app/src/main/kotlin/com/srizwan/win11/AmazeLauncher.kt`
- `NOTICE-Amaze.md`, `LICENSE-Amaze`, `docs/CHANGES-amaze.md`

Changed files
- `settings.gradle.kts`: Liferay repository; fetch of `amaze/upstream` before configuration; `include(":amaze")`
- `app/build.gradle.kts`: `implementation(project(":amaze"))`; packaging excludes for duplicate licence files
- `app/src/main/kotlin/com/srizwan/win11/App.kt`: `App` extends `com.amaze.filemanager.application.AppConfig`
- `app/src/main/kotlin/com/srizwan/win11/MainActivity.kt`: Start menu section `amaze`, deep link `rizwans2://amaze[?path=]`
- `app/src/main/kotlin/com/srizwan/win11/StartApps.kt`: built-in "Amaze" entry + icon
- `app/src/main/kotlin/com/srizwan/win11/Win11Shell.kt`: `VectorIconView.AMAZE` (path + colour)
- `app/src/main/kotlin/com/srizwan/win11/TerminalShare.kt`: `builtin` list entry
- `.github/workflows/UltimateBuild.yml`, `.github/workflows/Build_withoutme.yml`: cache + fetch step
- `.gitignore`: `amaze/upstream/`
