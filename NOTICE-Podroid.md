# Podroid

This app includes Podroid by the Podroid contributors, https://github.com/ExTV/Podroid

- License: GNU GPL v2.0 or later, full text in `LICENSE-Podroid`. The whole app is distributed under GPL v3 (the "or later" of v2 allows it, like QuickBall's GPL-3.0).
- Source commit: `podroid/UPSTREAM_VERSION`. Prebuilt VM files (QEMU, UML, kernel, initrd, Alpine rootfs, bridge, launcher): taken unchanged from the official release `podroid/RELEASE_TAG` (their own source, including the GPL source tarball of the UML kernels, is published with that release).
- Bundled third-party parts: see `podroid/upstream/CREDITS.md` after the fetch (Linux kernel GPL-2.0, QEMU GPL-2.0, Alpine Linux, Podman, Termux terminal emulator GPL-3.0 with exceptions, fonts and colour themes under their own licences).
- Changes (applied by `podroid/tools/prepare-upstream.py`): built as a library; launcher icons, backup rules and upstream manifest removed (own manifest, own process ":podroid"); Application replaced by a plain object started by the launcher; assets moved to `assets/podroid/`; own FileProvider authority; in-app update check disabled; all resources prefixed `pd_` (terminal view `pdt_`); Hilt processed with kapt; the terminal's native library is built as `libpodroidtermux.so` (not `libtermux.so`, which `:openmanager` also ships); `HomeViewModel.meta` gets an explicit `combine<Any?, HomeMeta>` type argument (Kotlin 2.4).
