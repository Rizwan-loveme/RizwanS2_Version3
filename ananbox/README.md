# Ananbox (built-in Android container)

Module `:ananbox`, package `com.github.ananbox`, own process `:ananbox`. Opened from the Start menu, Home screen, terminal and `rizwans2://ananbox`.

- Needs Android 11+ and a 64-bit ARM phone.
- Sources and ROM are fetched at build time (`tools/fetch-upstream.sh`). Pins: `UPSTREAM_VERSION`, `ANBOX_VERSION`, `ROM_URL`, `ROM_SHA256`.
- The host sources are pinned to v0.0.2 because the ROM is the v0.0.2 release. Newer source uses a different handshake; change them together.
- The ROM holds no host package name, so it is not modified. The host writes its own package name at run time (`ParcelConstructor.kt`), so a CI package rename needs nothing extra.
- The ROM is inside the APK (about 180 MB) and is unpacked into `files/ananbox/` on first start.
- Build host needs `clang lld autoconf automake libtool bison flex pkg-config`, NDK 25.2.9519653, CMake 3.22.1.
- Logs: `files/ananbox/proot.log`, `files/ananbox/rootfs/data/system.log`.
- Upstream says the container is work in progress and still buggy.
- If the guest fails to start with "Permission denied" in proot.log, build with `-PappTargetSdk=28`.
