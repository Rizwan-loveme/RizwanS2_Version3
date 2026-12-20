# Built-in browser: Tabs button (glass dialog), Web apps, Back / Forward from memory

Only the built-in browser is touched (Fulguris and the other modules are unchanged). All existing details stay as they were.

Files (all in `app/src/main/kotlin/com/srizwan/win11/`):
* `BrowserTabsDialog.kt` — NEW: the Tabs button and its glass dialog (Tabs side, Apps side), swipe / X delete.
* `BrowserWebApps.kt` — NEW: web apps (HTML file / folder / local website), the file serving, the add dialogs.
* `BrowserPageMemory.kt` — NEW: Back / Forward take the page from memory / cache.
* `BrowserUi.kt` — toolbar: new Tabs button right after Downloads; Forward uses memory; `shouldInterceptRequest` serves web apps; `onPageFinished` restores the cache mode.
* `BrowserHome.kt` — `browserGoBack()` uses memory.
* `BrowserPopup.kt` — popups also serve web apps (so an app keeps working after "pop out"); new import.
* `MainActivity.kt` — `webAppPickCallback` + `webAppPickLauncher` (the file / folder picker for web apps), next to the other launchers.

## 1. Tabs button (vector icon only)
* New button at the right of the Downloads button. Tap: the dialog opens right under it on the **Tabs** side. Long-press: opens on the **Apps** side.
* Glass dialog: translucent card, soft border, the page behind is dimmed (and blurred on Android 12+ when the device allows it). Tap outside / Back closes it.
* **Tabs**: all tabs in one vertical list (title, site, letter / globe / app icon, speaker icon while a tab plays audio, the open tab is outlined).
  Tap = switch to that tab. **X** = close the tab. **Swipe left or right** = close the tab (the line fades out). **+** (top right) = new tab.
  The last tab cannot be closed (same rule as before: "Cannot close last tab"; the swiped line slides back).
* The header shows the counters: `Tabs · 3`, `Apps · 2`.

## 2. Web apps (like a browser extension)
Apps side of the dialog: buttons **HTML file**, **Folder**, **Local site**.
* **HTML file**: choose a `.html` / `.htm` file with the app's own file picker; the file and the files beside it (css / js / images) run as one app.
* **Folder**: choose a folder (index.html, or the first .html file, is the start page; a folder without one shows a file list).
* **Local site**: an address such as `localhost:3000` or `192.168.0.5:8080` (`http://` is added for local addresses, `https://` otherwise).
* Tap an app = it opens in a **new tab**. The list is kept in SharedPreferences `browser_webapps` (key `apps`, JSON).
  **X** or swipe removes the app from the list only; its files are never touched.
* How a file / folder app runs: the tab loads `https://<id>.webapp.local/<file>` and the files are answered from the device inside
  `shouldInterceptRequest` (no server, no port, no manifest change). Because the address never changes, localStorage / IndexedDB / cookies of
  the app stay between visits. fetch / XHR / ES modules / fonts / audio / video (with Range seeking) work. Paths are checked: nothing outside the app
  folder can be read (`..` and symlinks out of the folder give 403). Files are read again on every load: edit the HTML, reload, see the change.
* A web app tab is saved and restored with the other tabs like any page.
* Not supported: service workers (the system WebView needs a real server for them).
* A page of the app that sends the tab to another site goes through the normal redirect guard (Allow / Block).

## 3. Back / Forward from memory
* While a history step runs (Back button, system Back, Forward button) the tab's WebView uses `LOAD_CACHE_ELSE_NETWORK`: the page and its files come from the cache
  (even expired ones); only what is not cached is fetched. When the page has finished loading the normal mode (`LOAD_DEFAULT`) is back; if no finish event arrives
  the normal mode is restored after 20 s.
* Tabs are never destroyed when you switch (the WebViews stay alive), so switching tabs never reloads a page.
* Limit of the Android system WebView: there is no real back/forward cache, so a page that forbids caching (`Cache-Control: no-store`) is still loaded again,
  and a page's running JavaScript state is not frozen.

Not compiled in this environment (no Android SDK / Gradle here): please build once with `./gradlew :app:assembleDebug` and tell me any error.
