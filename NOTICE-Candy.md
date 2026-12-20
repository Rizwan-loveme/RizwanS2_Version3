# Candy Browser notice

The `:candy`, `:candy-shared` and `:candy-pocket` modules build **Candy Browser**, https://github.com/sk2andy/candy-browser, Copyright the Candy Browser authors.
Pinned in `candy/UPSTREAM_VERSION` (commit `7399d9a0e34b6a90df541a12b20c95d88c7295e8`, version 0.50.0). Fetched at build time into `candy/upstream/` (not in this repository).

Licenses (from upstream's `LICENSING.md`, fetched into `candy/upstream/LICENSING.md` together with `LICENSE`):
- Candy Browser first-party source: **PolyForm Noncommercial License 1.0.0**. Third-party code, dependencies, models, filter data and vendored assets keep their own licenses and notices.
- The distribution of this license is **not open source**: noncommercial purposes only; the license text controls.

## Obligations to check before publishing an APK

- **Noncommercial only.** An app that contains Candy Browser may only be used / distributed for the noncommercial purposes the PolyForm text allows. Check this against how this app is distributed (ads, paid, store listings).
- **License compatibility:** this project also ships GPL code (Amaze, OpenManager, Seal, ...). A PolyForm Noncommercial license adds a restriction the GPL does not allow, so
  one APK that contains both **may not be distributable**. Get advice, or permission from the Candy Browser author, before shipping `:candy` inside `:app`.
  This is why the Candy modules are off by default and `:app` does not depend on them.
- **Third-party notices:** Candy's own `third_party_notices.txt` belongs to its "full" distribution and is not packed here; GeckoView (MPL-2.0) and Mozilla Components keep their notices.

## State changes against upstream

Listed in `candy/tools/prepare-upstream.py` (header) and `candy/build.gradle.kts` (header): application -> library, foss distribution fixed, `<application>` manifest attributes removed,
default launcher alias disabled, `CandyApplication` replaced by `CandyHost.install(app)`.
