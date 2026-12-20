# Open with, default browser, battery "Allow", no default SMS app

## Why Downloads showed "No app can open this"
The Downloads list sent every file to the own "Open with" sheet, and the sheet only lists apps that declare a matching VIEW filter.
Nothing declared `.html`, so the list was empty, and the built-in Gallery / Video player / "HTML to app" were never tried first.

## What changed
- **Built-in apps first** (`BrowserUi.kt` openDownloaded, `FileManagerUi.kt` openFile, `ExternalOpen.kt`):
  a finished download goes through the same routes as the File Manager: image -> Gallery, video -> video player,
  `.html` / `.htm` -> web app in the built-in browser, pdf / txt / zip / J2ME / PSP -> their built-in screens.
  Only files without a built-in app reach the "Open with" sheet.
- **HTML to app** (`BrowserWebApps.kt` openHtmlFile): opens the file as a web app (added once, never twice).
- **Other apps' "Open with"** (`AndroidManifest.xml`, `ExternalOpen.kt` handleExternalView): MainActivity now takes VIEW for
  `text/html` and `.html` / `.htm` names (file and content uris) and for `http` / `https` links (new tab of the built-in browser).
- **Default browser**: http / https VIEW filter + `APP_BROWSER` marker, so the app is listed in Settings > Default apps > Browser app.
  A role request is asked after start (max 2 times in total, once per start). `rizwans2://defaultbrowser` asks again.
- **Battery optimization**: `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` + the system "Allow" screen after start
  (max 3 times in total, once per start). `rizwans2://battery` asks again.
- **Default SMS app removed**: no role request, no banner, no SMS_DELIVER / WAP_PUSH receivers, no quick-reply service,
  no sms: / mms: filters, no RECEIVE_MMS / RECEIVE_WAP_PUSH. Messages still reads and sends.

- **Browser Home button**: an icon-only Home button (new `VectorIconView.HOME`) right beside Back in the browser toolbar; it shows the home page in the current tab.

- **Home button in the browser toolbar** (`BrowserUi.kt`): an icon-only Home (vector) button right beside Back; a tap shows the
  browser home page in the current tab (`showHomeInTab`, BrowserHome.kt). Order: Back, Home, Forward, address pill ...

## Files
```
app/src/main/AndroidManifest.xml
app/src/main/kotlin/com/srizwan/win11/ExternalOpen.kt   (new)
app/src/main/kotlin/com/srizwan/win11/MainActivity.kt
app/src/main/kotlin/com/srizwan/win11/BrowserUi.kt
app/src/main/kotlin/com/srizwan/win11/BrowserWebApps.kt
app/src/main/kotlin/com/srizwan/win11/FileManagerUi.kt
app/src/main/kotlin/com/srizwan/win11/SmsDefault.kt
app/src/main/kotlin/com/srizwan/win11/SmsUi.kt
app/src/main/kotlin/com/srizwan/win11/Win11Shell.kt
docs/CHANGES-open-with-browser-battery.md
```
