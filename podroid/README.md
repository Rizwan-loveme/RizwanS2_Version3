# :podroid

Rootless Podman / Docker / LXC in an Alpine Linux micro-VM (QEMU, AVF or UML) from ExTV/Podroid, fetched at build time into `podroid/upstream/`.

- Open: Start menu, Home screen icon, terminal (`podroid`), `rizwans2://podroid`. 64-bit ARM phones only.
- Runs in its own process `:podroid` (own Hilt component, own DataStore); the launcher's `App` starts only `PodroidInit` there.
- Build needs: bash, git, python3, curl, network access to github.com. The first fetch downloads the release APK (about 325 MB) and takes the VM files out of it (`tools/fetch-native.py`); the APK grows by about 300 MB.
- Update: change the commit in `UPSTREAM_VERSION` and the release in `RELEASE_TAG` together (the VM files must match the sources); a patch that no longer matches stops the build.
- Offline: `PODROID_SKIP_FETCH=1` (ready `podroid/upstream/`) or `PODROID_APK=/path/Podroid-v1.3.0-release.apk`.
- First start: Start VM, wait for "Ready". The VM files are copied into the app's files folder (about 300 MB free space needed).
- AVF (Pixel 8+): `adb shell pm grant com.srizwan.win11 android.permission.MANAGE_VIRTUAL_MACHINE` and `...USE_CUSTOM_VIRTUAL_MACHINE` (upstream's texts name com.excp.podroid, the package here is the launcher's).
- Modules: `:podroid` (app code, Compose + Hilt), `:podroid-terminal-emulator` (libpodroidtermux.so, ndk-build; renamed from libtermux.so because :openmanager ships a libtermux.so too), `:podroid-terminal-view`.
