package com.srizwan.win11

import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import java.util.Collections
import java.util.WeakHashMap

// =====================================================================
// BACKGROUND AUDIO / VIDEO (Step 3)
//
// A tab (or pop-up) that is playing audio must not be stopped when the user works in another tab:
//  * every page reports "playing / not playing" through the AndroidMedia bridge (MEDIA_HOOK_JS);
//  * a WebView that is playing is NOT paused (WebView.onPause) when its tab is hidden, when the
//    app goes to the background or when a dialog pop-up of another tab is shown;
//  * the page gets KEEP_ALIVE_JS so it thinks it is still visible and does not pause itself;
//  * PopupPlaybackService (foreground service) runs while something is playing, so Android keeps
//    the process and the audio alive when the app is in the background;
//  * the tab strip shows a small speaker icon on a tab that is playing.
//  * Step 3b: when the app goes to the background, a playing tab's WebView is moved into a tiny (1x1 px)
//    invisible system overlay window. A WebView that is attached to a visible window is never treated as
//    "hidden" by Android, so audio keeps playing — the same reason a floating pop-up keeps playing. It is
//    moved back into the browser when the app returns. Needs "Display over other apps" (asked once).
// All state is touched on the main thread only.
// =====================================================================

/** WebViews whose page is playing audio / video right now. Main thread only. */
internal val mediaPlayingViews: MutableSet<WebView> =
    Collections.newSetFromMap(WeakHashMap<WebView, Boolean>())

internal fun isMediaPlaying(wv: WebView): Boolean = mediaPlayingViews.contains(wv)

/** Injected into every page: reports to AndroidMedia.state(true / false) whenever a media element starts or stops. */
internal const val MEDIA_HOOK_JS = """
(function(){
  if (window.__mediaHook) return; window.__mediaHook = true;
  var list = [];
  function playing(m){ return !m.paused && !m.ended && m.readyState > 2 && !m.muted && m.volume > 0; }
  var ctxs = [];
  try {
    var AC = window.AudioContext || window.webkitAudioContext;
    if (AC && !AC.__mediaHooked) {
      var Wrapped = class extends AC {
        constructor(){ super(...arguments); ctxs.push(this); this.addEventListener('statechange', function(){ setTimeout(report, 60); }); setTimeout(report, 60); }
      };
      Wrapped.__mediaHooked = true;
      window.AudioContext = Wrapped; if (window.webkitAudioContext) window.webkitAudioContext = Wrapped;
    }
  } catch (e) {}
  function report(){
    var p = false;
    for (var j = 0; j < ctxs.length; j++) { try { if (ctxs[j].state === 'running') p = true; } catch (e) {} }
    for (var i = list.length - 1; i >= 0; i--) {
      var m = list[i];
      if (m.paused && m.isConnected === false) { list.splice(i, 1); continue; }
      if (playing(m)) p = true;
    }
    try { AndroidMedia.state(p); } catch (e) {}
  }
  function track(m){ if (m && list.indexOf(m) < 0) list.push(m); }
  ['playing','play','pause','ended','emptied','volumechange'].forEach(function(ev){
    document.addEventListener(ev, function(e){
      if (e.target && e.target.tagName) { track(e.target); setTimeout(report, 60); }
    }, true);
  });
  try {
    var origPlay = HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play = function(){
      var self = this; track(self);
      if (!self.__mediaHooked) {
        self.__mediaHooked = true;
        ['playing','pause','ended','emptied','volumechange'].forEach(function(ev){
          self.addEventListener(ev, function(){ setTimeout(report, 60); });
        });
      }
      return origPlay.apply(this, arguments);
    };
  } catch (e) {}
})();
"""

/** JavaScript bridge (one per WebView). Runs on a WebView thread, so everything is posted to the main thread. */
internal class MediaBridge(private val act: MainActivity, private val wv: WebView) {
    @JavascriptInterface
    fun state(playing: Boolean) {
        act.runOnUiThread {
            val changed = if (playing) mediaPlayingViews.add(wv) else mediaPlayingViews.remove(wv)
            if (changed) act.onMediaStateChanged()
        }
    }
}

/** Something started / stopped playing: update the speaker icons, pause hidden tabs that stopped, start / stop the service. */
internal fun MainActivity.onMediaStateChanged() {
    webTabs.forEachIndexed { i, tab ->
        if (i != currentTabIndex && !mediaPlayingViews.contains(tab.webView) && !BatchAuto.holds(tab.webView)) {
            try { tab.webView.onPause() } catch (e: Exception) { }   // a hidden tab that stopped playing can sleep again
        }
    }
    updateTabTitles()
    updatePopupService()
    // sound started while the app is open: make sure it may keep going in the background
    if (mediaPlayingViews.isNotEmpty() && !canDrawOverApps()) askOverlayPermissionOnce()
    syncBackgroundHosts()
}

// ── background hosts ────────────────────────────────────────────────

private var appInBackground = false
private val bgHosts = LinkedHashMap<WebView, FrameLayout>()

/** The app is no longer visible (Activity.onStop): park every playing page in an invisible overlay window. */
internal fun MainActivity.parkPlayingInBackground() {
    appInBackground = true
    syncBackgroundHosts()
}

/** The app is visible again (Activity.onStart) or is being destroyed: bring the pages back into the browser. */
internal fun MainActivity.unparkFromBackground() {
    appInBackground = false
    syncBackgroundHosts()
}

/** The browser screen is what the user sees. */
internal fun MainActivity.isPageOnScreen(): Boolean = !appInBackground && activeSection == "browser"

/** The batch page can be touched: it is on the browser screen, in a background window, or in a floating pop-up. */
internal fun MainActivity.isBatchPageLive(wv: WebView): Boolean =
    isPageOnScreen() || bgHosts.containsKey(wv) || popupWindows.any { it.webView === wv && it.mode == PopupMode.FLOAT }

/** A hidden tab that runs the batch stays laid out and "visible" underneath the tab the user looks at. */
internal fun MainActivity.keepBatchPageBehind(wv: WebView) {
    wv.translationZ = -1f
    wv.visibility = View.VISIBLE
    wv.isFocusable = false // its touches must not take the keyboard from the tab in front
    wv.isFocusableInTouchMode = false
    try { wv.onResume() } catch (e: Exception) { }
    try { wv.evaluateJavascript(KEEP_ALIVE_JS, null) } catch (e: Exception) { }
}

internal fun MainActivity.bringBatchPageForward(wv: WebView) {
    wv.translationZ = 0f
    wv.isFocusable = true
    wv.isFocusableInTouchMode = true
}

/** The batch ended: its page becomes an ordinary tab again. */
internal fun MainActivity.releaseBatchPage(wv: WebView) {
    syncBackgroundHosts()
    val i = webTabs.indexOfFirst { it.webView === wv }
    if (i < 0) return
    bringBatchPageForward(wv)
    if (i != currentTabIndex && !bgHosts.containsKey(wv)) {
        wv.visibility = View.GONE
        if (!isMediaPlaying(wv)) try { wv.onPause() } catch (e: Exception) { }
    }
}

internal fun MainActivity.syncBackgroundHosts() {
    fun needsHost(wv: WebView) = (appInBackground && mediaPlayingViews.contains(wv)) ||
        (BatchAuto.holds(wv) && !isPageOnScreen())
    // a page that no longer needs the window goes back into the browser
    for ((wv, host) in bgHosts.toMap()) {
        if (!needsHost(wv)) {
            restoreFromHost(wv, host); bgHosts.remove(wv)
            val current = webTabs.getOrNull(currentTabIndex)?.webView === wv
            if (!current && !mediaPlayingViews.contains(wv) && !BatchAuto.holds(wv)) {
                try { wv.onPause() } catch (e: Exception) { }
            }
        }
    }
    if (!canDrawOverApps()) return
    // a pop-up shown as a dialog would be hidden with the app: let it float (overlay) so it keeps going
    popupWindows.filter { it.mode != PopupMode.FLOAT && needsHost(it.webView) }
        .forEach { try { it.setMode(PopupMode.FLOAT) } catch (e: Exception) { } }
    for (tab in webTabs) {
        val wv = tab.webView
        if (needsHost(wv) && !bgHosts.containsKey(wv)) parkInHost(wv)
    }
}

private fun MainActivity.parkInHost(wv: WebView) {
    val host = FrameLayout(this)
    try {
        (wv.parent as? ViewGroup)?.removeView(wv)
        // the batch page keeps its size, so that its buttons stay where they are (the window itself is 1 x 1)
        val full = BatchAuto.holds(wv) && wv.width > 1 && wv.height > 1
        host.addView(wv, if (full) FrameLayout.LayoutParams(wv.width, wv.height) else FrameLayout.LayoutParams(1, 1))
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            1, 1, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = 0 }
        applicationContext.getSystemService(android.content.Context.WINDOW_SERVICE).let { it as WindowManager }
            .addView(host, lp)
        wv.visibility = View.VISIBLE
        try { wv.onResume() } catch (e: Exception) { }
        wv.evaluateJavascript(KEEP_ALIVE_JS, null)
        bgHosts[wv] = host
    } catch (e: Exception) {
        AppLog.e("BrowserMedia", "cannot keep the page in the background window", e)
        restoreFromHost(wv, host)
    }
}

private fun MainActivity.restoreFromHost(wv: WebView, host: FrameLayout) {
    try {
        (applicationContext.getSystemService(android.content.Context.WINDOW_SERVICE) as WindowManager)
            .removeViewImmediate(host)
    } catch (e: Exception) { }
    try {
        host.removeView(wv)
        (wv.parent as? ViewGroup)?.removeView(wv)
        if (webTabs.any { it.webView == wv }) {
            webContainer.addView(wv, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            wv.visibility = if (webTabs.getOrNull(currentTabIndex)?.webView == wv) View.VISIBLE else View.GONE
            if (BatchAuto.holds(wv)) {
                if (webTabs.getOrNull(currentTabIndex)?.webView == wv) bringBatchPageForward(wv) else keepBatchPageBehind(wv)
                popupWindows.forEach { if (it.root.parent === webContainer) it.root.bringToFront() }
            }
        }
    } catch (e: Exception) { AppLog.e("BrowserMedia", "cannot restore the page", e) }
}
