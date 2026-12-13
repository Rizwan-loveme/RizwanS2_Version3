# Build fix: :blackbox unresolved 'imuxuan' / 'CatLoadingView'

Cause: upstream Black00Z/Blacks-BlackBox keeps two libraries in `app/libs/`; they were not copied when its app became the `:blackbox` module.

Fix:
- `blackbox/libs/catloading-release.aar`, `blackbox/libs/floatingview-release.aar` (unchanged copies from upstream `app/libs/`)
- `blackbox/build.gradle.kts`: `compileOnly` on both
- `app/build.gradle.kts`: `implementation` on both, so they are packaged in the APK
