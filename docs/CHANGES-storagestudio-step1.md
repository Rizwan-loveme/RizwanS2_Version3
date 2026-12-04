# CHANGES — built-in Storage Studio (android-storage), step 1: fetch at build time

New files
- `storagestudio/UPSTREAM_VERSION`, `storagestudio/README.md`, `storagestudio/tools/fetch-upstream.sh`
- `NOTICE-StorageStudio.md`, `LICENSE-StorageStudio`, `docs/CHANGES-storagestudio-step1.md`

Changed files
- `settings.gradle.kts`: fetch of `storagestudio/upstream` before configuration (the module is not included yet)
- `.github/workflows/UltimateBuild.yml`, `.github/workflows/Build_withoutme.yml`: cache + fetch step
- `.gitignore`: `storagestudio/upstream/`
