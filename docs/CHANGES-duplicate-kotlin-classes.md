# Build fix: :app:checkReleaseDuplicateClasses

Cause: `kotlin-android-extensions-runtime:1.4.31` (a dependency of `com.tbuonomo:dotsindicator:4.2`, used by `:blackbox`)
and `kotlin-parcelize-runtime:2.4.20` both contain `kotlinx.android.parcel.*`.

Fix: `app/build.gradle.kts` excludes `kotlin-android-extensions-runtime`.

To check on a device: open the BlackBox main screen (it shows the dots indicator).
