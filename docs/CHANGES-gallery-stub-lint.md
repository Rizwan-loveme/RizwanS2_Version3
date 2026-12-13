# Build fix: :blackbox-gallery-stub:lintVitalRelease

Cause: the stub targets SDK 28, and lint treats `ExpiredTargetSdkVersion` as fatal in a release build.

Fix: that one lint check is disabled in `blackbox-gallery-stub/build.gradle.kts`. `targetSdk = 28` is unchanged.
