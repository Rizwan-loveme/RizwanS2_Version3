# :headquarter — built-in Headquarter

Upstream: https://github.com/itsmebillah/headquarter (Apache-2.0), commit in `UPSTREAM_VERSION`.

- `tools/build-upstream.sh` builds upstream (Node, Rust, Go, NDK) into `upstream/`. Run it before Gradle.
- Without `upstream/.prepared` the module is left out of the build and Headquarter is hidden in the launcher.
- Only `Build_withoutme.yml` (tick box `include_headquarter`) runs the script.
- Runs in its own process `:headquarter`. ABIs: arm64-v8a, armeabi-v7a.
- Its self-updater is silenced (version stamped 999.0.0). To update: change `UPSTREAM_VERSION`.
