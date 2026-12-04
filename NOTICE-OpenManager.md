# OpenManager notice

The `:openmanager` module is **OpenManager**, https://github.com/uamo11/OpenManager (a fork of Material Files by Hai Zhang).
Pinned in `openmanager/UPSTREAM_VERSION`: commit `edd7a027b5a3834fceea509fa2c3b6570e4619fc` (version 2.0.56).

License: **GNU General Public License v3.0** (see `LICENSE-OpenManager`). Bundled third-party code keeps its own license (APKEditor / ARSCLib, dav1d and the
media3 dav1d extension, sora-editor (LGPL-2.1), and the Maven libraries listed in `openmanager/build.gradle.kts`).

The sources are **not** stored in the project zip: `openmanager/tools/fetch-upstream.sh` fetches exactly that commit into `openmanager/upstream/`
before every build. The corresponding source of the shipped code is the pinned commit plus the `openmanager/` folder of this project.

Changes made for Win11 (December 2026), all applied by `openmanager/tools/prepare-upstream.py`:
- `AppProvider.kt`, `AppInitializers.kt`, `AppActivity.kt`, `CrashHandler.kt`: start-up is called from the launcher's `App`; no second crash handler; heavy warm-ups wait for the first screen.
- `CustomThemeHelper.kt`, `NightModeHelper.kt`, `AppInitializers.kt`: activity callbacks ignore the launcher's activities.
- Settings are stored in `<package>_openmanager` preferences.
- `UpdateChecker.kt`: the self-updater is disabled.
- `TerminalUiHelper.kt`: the host package's private folders are known as app folders.
- `androidx/media3/decoder/av1/Dav1dDecoder.java`: own `Callback` interface (the bundled extension is written for media3 1.11, the project uses 1.8.0).
- Resources whose names exist in other modules are renamed with the prefix `omx_`; `resources.properties` is removed.
- Not used: upstream's tests, build.gradle, signing key, website, screenshots. Own manifest and Gradle file; some library versions differ (see `openmanager/build.gradle.kts`).
