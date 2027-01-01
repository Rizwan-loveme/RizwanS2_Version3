# AOSP Pocket

- Source: https://github.com/Kreijstal/aosp-pocket (commit in `aosppocket/UPSTREAM_VERSION`, release in `aosppocket/RELEASE_TAG`)
- Repository licence: Apache-2.0 (`LICENSE-AOSPPocket`). Runtime sources are marked GPL-3.0-only; Anbox (GPL-3.0), PRoot (GPL-2.0-or-later),
  talloc (LGPL-3.0-or-later) and Boost (BSL-1.0) are parts of the native libraries. Their texts ship in the APK under `assets/licenses/`.
- Changes: `libproot.so` renamed to `libpocketproot.so`; the clipboard helper dex is read from `assets/pocket-helper.dex` (`tools/prepare-upstream.py`).
