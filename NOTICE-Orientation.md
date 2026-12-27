# Orientation Control

The `:orientation` module is **OrientationFaker / Orientation Control** by 大前良介 (OHMAE Ryosuke).

- License: MIT, full text in `LICENSE-Orientation`.
- Source: upstream commit `f5d3b10da072d8c93485cd91e7f822c872e4b51c` (version 6.1.2). The upstream repository is no longer public;
  the commit was taken from the fork https://github.com/octoclonius/orientation-faker.
- No code from the 7.11.2 APK is included.

Changes: built as a library (own `OrientationInit` instead of `App`); resources prefixed `or_`; own database / settings names; removed the
self-updater, review prompt, old-preference cleanup (it would delete the host's default preferences) and the share / Play Store / mail /
source / privacy menu items; foreground service type, receiver flags and window insets for current Android.
