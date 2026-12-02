# Automatic redirect guard (BrowserRedirect.kt)

When a page sends the tab to another site by itself (address `google.com` turns into `luggy.com`), the redirect is
stopped and a dialog **"Redirect detected"** asks **Allow / Block** (with "Remember for this site until the app is closed").

* Allow -> the new address loads. Block -> the tab stays on the current page ("Redirect to X blocked" toast).
* Not asked for: user taps (`hasGesture`), typed addresses, first load of an empty tab, same-site moves (www -> m),
  server redirect chain of a link tapped within the last 5 s (e.g. google.com/url?q=...).
* Works in tabs (`BrowserUi.kt` addNewTab) and popups (`BrowserPopup.kt` configurePopupWebView).
* Not compiled here (no Gradle / Android SDK): please build once and report any error.
