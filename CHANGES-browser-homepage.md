# Built-in browser: HomePage with bookmarks (new tab)

Only the built-in browser is touched (Fulguris and the other modules are unchanged).

Files changed (all in `app/src/main/kotlin/com/srizwan/win11/`):
* `BrowserHome.kt` — NEW: the home page, bookmark store, favicon loader, tab helpers (`showHomeInTab`, `leaveHome`, `browserGoBack`).
* `BrowserUi.kt` — `WebTab` gets `home` / `isHome` / `fromHome`; the "+" button and `addNewTab` open `HOME_URL`;
  `switchTab` / `closeTab` / `onPageStarted` know the home view; `loadUrlInCurrentTab` now calls the new `loadInTab`.
* `MainActivity.kt` — first tab = home page; saved tabs: `about:blank` becomes a home tab; a home tab is saved as `about:home`;
  system Back uses `browserGoBack()`.
* `BrowserPopup.kt` — "pop out" is refused for a home tab; the "one tab must stay" fallback opens the home page.

## Behaviour
* Every new tab (the "+" button, the first tab at start-up, a restored blank tab) opens the **HomePage**: a search box and the bookmark tiles.
* Typing an address / search in the box or in the address bar, or tapping a tile, shows the page in the same tab.
* **+ Add** tile: Name (optional) + Address. Long-press a tile: Open in new tab / Edit / Delete.
* **Icon is detected from the link**: the page's `apple-touch-icon` / `<link rel="icon">` (biggest first), then `/favicon.ico`,
  then a public favicon service. Until it arrives (or when none exists) the tile shows the site's first letter.
  Icons are cached in memory and in `cacheDir/favicons/`. A dark icon gets a light tile.
* Back (toolbar and system) uses the page history first, then returns to the home page the tab came from.
* Bookmarks are kept in SharedPreferences `browser_home` (key `bookmarks`, JSON) and shared by all tabs.

Not compiled in this environment (no Android SDK here): please build once and tell me any error.
