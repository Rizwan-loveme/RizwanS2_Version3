# Build fix: :app:processReleaseMainManifest

Cause: `com.github.Othershe:CornerLabelView:1.0.0` (used by `:blackbox`) declares `android:label="@string/app_name"`
on `<application>`, which conflicts with the app's `android:label="RizwanS2"`.

Fix: `tools:replace="android:label"` on `<application>` in `app/src/main/AndroidManifest.xml`. The app name stays RizwanS2.
