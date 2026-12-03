# Amaze File Manager notice

The `:amaze` module is Amaze File Manager, https://github.com/TeamAmaze/AmazeFileManager, by Arpit Khurana, Vishal Nehra, Emmanuel Messulam,
Raymond Lai and the Team Amaze contributors (pinned in `amaze/UPSTREAM_VERSION`: commit `4d5c1b21afdcf5f6f720428de35d58f72175e041`, app version 3.11.3).

License: **GNU General Public License, version 3 or (at your option) any later version** (see `LICENSE-Amaze`). The upstream source files carry that header.
Third-party libraries it uses (Apache MINA / FtpServer, commons-compress, sshj, jcifs-ng, BouncyCastle, zip4j, xz, Glide, Room, OkHttp, libsu,
MPAndroidChart, RxJava, material-dialogs, AboutLibraries and others) keep their own licenses, listed on Amaze's own "About > Open source licenses" screen.
Amaze's name and icon belong to Team Amaze.

The Amaze sources are **not** stored in the project zip: `amaze/tools/fetch-upstream.sh` fetches exactly that commit into `amaze/upstream/` before every
build (from `settings.gradle.kts` and from CI), and `amaze/tools/prepare-upstream.py` applies the changes listed below. The corresponding source of the
shipped code is therefore the pinned upstream commit plus these changes plus the `amaze/` folder of this project.

What this means when you distribute the APK:
- keep this notice, `LICENSE-Amaze` and Amaze's in-app "About" / licenses screen;
- offer the complete corresponding source of the APK (the whole project, as in this zip, and the pinned upstream commit);
- the app links GPL-3.0 code into the same process as the Apache-2.0 (J2ME Loader, BlackBox) and GPL-2.0-or-later (PPSSPP, MAME4droid, Seal) parts.
  GPL-3.0-or-later covers all of them, so the combined APK is normally distributed under GPL-3.0-or-later. This is a general note, not legal advice: check it before publishing.

Changes made for Win11 (the GPL "state changes" rule), also listed in `amaze/README.md`:
- application module -> library module (`amaze/build.gradle.kts`); upstream's `:app`, `:file_operations`, `:portscanner` and `:commons_compress_7z` are compiled as one module;
  only the F-Droid flavor sources are used (no Google Play billing, no CloudRail, no RAR support);
- own `AndroidManifest.xml` (`amaze/src/main/`): no `<application>` attributes, no launcher / share / open-with intent filters (Amaze opens from the Start menu,
  the Home screen and `rizwans2://amaze`), no app shortcuts, no Termux permissions; `AmazeFileProvider` is a subclass of `FileProvider` (manifest merge);
- `AppConfig` / `GlideApplication`: the start-up work (databases, SSH / SMB set-up, Glide memory category) runs lazily on first use instead of in `Application.onCreate`;
  ACRA crash reporting is not started; the launcher's `App` class extends `AppConfig`;
- `NativeOperations.isDirectory` is Kotlin (`java.io.File`) instead of upstream's Rust JNI library (no Rust toolchain needed);
- resources that clash with another module of this project (`string/author, change, close, create, error, install, save, search, warning`, `xml/preferences`) are renamed with the prefix `amz_`;
- `values-id/he/yi` strings are copied to `values-in/iw/ji` (upstream's `supportOldLangCodes` task);
- `SearchView`: the sort-icon colour is the literal `#009688` (`accent_material_light`) instead of a field of Material's `R` class that newer Material versions no longer have;
- `ThemedActivity`: the task-description icon is drawn into a bitmap instead of casting the (adaptive) launcher icon to `BitmapDrawable`;
- `SecurityPrefsFragment`: the fingerprint availability check uses `androidx.biometric.BiometricManager` instead of `android.hardware.fingerprint.FingerprintManager`
  (the framework class is not available at compileSdk 37); Room generates Java (`room.generateKotlin=false`) because upstream's DAOs are Java;
- Room 2.8.5 and OkHttp 4.12.0 (the versions the other modules already use) instead of upstream's 2.6.1 and 5.1.0; compileSdk 37, minSdk 26.
