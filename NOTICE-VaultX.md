# Vault X notice

The `:vaultx` module is **Vault X**, https://github.com/paradox1905006/Vault-X (package `com.dparadox.vaultx`).
Pinned in `vaultx/UPSTREAM_VERSION`: commit `95a23ec765573f202c9adb152456690dd64614a1` (version 0.4.3, versionCode 37).

License: **GNU General Public License v3.0** (see `LICENSE-VaultX`). Bundled third-party code keeps its own license (TDLib, Ktor, Apache Commons Compress,
PdfBox-Android, JSch, Shizuku API, AOSP apksig, Bouncy Castle, ARSCLib from OpenManager's APKEditor jar, and the Maven libraries listed in `vaultx/build.gradle.kts`).
The public share links download the `cloudflared` binary (Apache-2.0, Cloudflare) from its GitHub release at build time.

The sources are **not** stored in the project zip: `vaultx/tools/fetch-upstream.sh` fetches exactly that commit into `vaultx/upstream/`
before every build. The corresponding source of the shipped code is the pinned commit plus the `vaultx/` folder of this project.

Changes made for Win11 (December 2026), all applied by `vaultx/tools/prepare-upstream.py`:
- `VaultXApp.kt` is not the Application: every `(application as VaultXApp).sl` becomes `VaultXInit.sl(...)` (start-up runs lazily in `VaultXInit`).
- FileProvider authority `<package>.vaultx.fileprovider` (own subclass `VaultXFileProvider`), documents-provider authority `<package>.vaultx.documents`.
- `Thumbs.kt`, `MediaScreen.kt`, `LibraryScreen.kt`: the Coil ImageLoader with the video-frame decoder is passed explicitly.
- `MainActivity.kt`: "Decline" on the privacy screen finishes only this activity. `DriveClient.kt`: the Drive sign-in page returns to Vault X's own `MainActivity`.
- `UpdateChecker.kt`: the self-updater is disabled (it would install the stand-alone Vault X APK, not update this app).
- Resources whose names do not start with `vx_` / `marin_` get the prefix `vx_` (`app_name`, `ic_launcher`, `file_paths`, ...).
- Not used: upstream's Gradle files, R8 rules (kept as `consumer-rules.pro`), Gradle wrapper, fastlane, branding. Own manifest and Gradle file; some library versions differ (see `vaultx/build.gradle.kts`).
