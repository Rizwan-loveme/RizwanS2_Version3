# CHANGES — built-in WhatsApp Web (:whatsapp)

New module `:whatsapp` (package `com.srizwan.whatsapp`), a WebView client of web.whatsapp.com with camera / microphone / location / file permissions,
message notifications (bridged from the page's Web Notifications, kept alive by a foreground service) and downloads. See `whatsapp/README.md`.

New files
- `whatsapp/build.gradle.kts`, `whatsapp/consumer-rules.pro`, `whatsapp/README.md`, `whatsapp/src/main/AndroidManifest.xml`
- `whatsapp/src/main/java/com/srizwan/whatsapp/`: `WhatsAppActivity.kt`, `WaWeb.kt`, `WaScripts.kt`, `WaBridge.kt`, `WaNotifier.kt`, `WaService.kt`, `WaBootReceiver.kt`, `WaDownloads.kt`, `WaPrefs.kt`
- `whatsapp/src/main/res/`: `values/strings.xml`, `values/colors.xml`, `values/themes.xml`, `drawable/wa_ic_back.xml`, `wa_ic_refresh.xml`, `wa_ic_more.xml`, `wa_ic_notification.xml`
- `app/src/main/kotlin/com/srizwan/win11/WhatsAppLauncher.kt`: `WHATSAPP_NAME`, `MainActivity.openWhatsApp(phone, text)`
- `docs/CHANGES-whatsapp.md`

Changed files (every other line of each file is unchanged)
- `settings.gradle.kts`: `include(":whatsapp")` (after the Podroid modules), with a comment
- `app/build.gradle.kts`: `implementation(project(":whatsapp"))` after `:camera`
- `app/src/main/kotlin/com/srizwan/win11/StartApps.kt`: `BUILTIN_CLS_WHATSAPP`, `WHATSAPP_PATH` (chat bubble + hollow handset), Start menu entry, section `"whatsapp"`
- `app/src/main/kotlin/com/srizwan/win11/MainActivity.kt`: section `"whatsapp"` -> `openWhatsApp()`; deep link `rizwans2://whatsapp` (alias `wa`, optional `?phone=` and `?text=`); doc comment of `handleDeepLink`
- `app/src/main/kotlin/com/srizwan/win11/Win11Shell.kt`: `VectorIconView.WHATSAPP` (path, colour `#25D366`, even-odd fill) for the Home screen icon
- `app/src/main/kotlin/com/srizwan/win11/TerminalShare.kt`: terminal entry `whatsapp`

Manifest permissions added by the module (merged into the app): `FOREGROUND_SERVICE_SPECIAL_USE`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`,
`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; the others (`INTERNET`, `CAMERA`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, ...) are already in `:app`.

Checked here: the module's Kotlin compiles with kotlinc 2.1.20 against android.jar API 34 and small androidx stand-ins; the injected JavaScript was run in Node
with stubs (notification bridge, permission, tap-to-open). Not run: Gradle (Maven servers unreachable from the sandbox), so the first CI build may show errors;
send the log. Not tried on a device: login, background delivery, calls.
