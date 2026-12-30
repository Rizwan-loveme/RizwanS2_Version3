package com.srizwan.win11

import android.content.Context
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.lang.ref.WeakReference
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
//  * the tab strip shows a small speaker icon on a tab that is playing;
//  * a playing tab stays VISIBLE (off screen) and BgWebView hides "window gone" from Chromium, so no
//    "Display over other apps" permission is needed for playback. The overlay window below is used by
//    the batch upload only.
// All state is touched on the main thread only.
// =====================================================================

/** WebViews whose page is playing audio / video right now. Main thread only. */
internal val mediaPlayingViews: MutableSet<WebView> =
    Collections.newSetFromMap(WeakHashMap<WebView, Boolean>())

internal fun isMediaPlaying(wv: WebView): Boolean = mediaPlayingViews.contains(wv)

/** WebViews whose current page has played sound at least once. */
private val pagesWithMedia: MutableSet<WebView> = Collections.newSetFromMap(WeakHashMap<WebView, Boolean>())

/**
 * True when this page must not be paused or told that it is hidden: it is playing, it has played before (the report
 * may be late, or it is between two tracks), or the phone is producing sound that the media hook did not notice.
 */
internal fun staysAwake(wv: WebView): Boolean {
    if (isMediaPlaying(wv) || pagesWithMedia.contains(wv)) return true
    val url = wv.url ?: return false
    if (!url.startsWith("http") && !url.startsWith("file")) return false
    val audio = wv.context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    return audio?.isMusicActive == true
}

/** Injected into every page: reports to AndroidMedia.state(true / false) whenever a media element starts or stops. */
internal const val MEDIA_HOOK_JS = """
(function(){
  if (window.__mediaHook) return; window.__mediaHook = true;
  var list = [];
  var frame = String(Math.random()).slice(2);
  function playing(m){ return !m.paused && !m.ended && !m.muted && m.volume > 0; }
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
    try { AndroidMedia.state(frame, p); } catch (e) {}
  }
  window.addEventListener('pagehide', function(){ try { AndroidMedia.state(frame, false); } catch (e) {} });
  window.addEventListener('pageshow', function(){ setTimeout(report, 60); });
  function track(m){ if (m && list.indexOf(m) < 0) list.push(m); }
  ['playing','play','pause','ended','emptied','volumechange'].forEach(function(ev){
    document.addEventListener(ev, function(e){
      if (e.target && e.target.tagName) { track(e.target); setTimeout(report, 60); }
    }, true);
  });
  try {
    var origShadow = Element.prototype.attachShadow;
    Element.prototype.attachShadow = function(){
      var root = origShadow.apply(this, arguments);
      ['playing','play','pause','ended','emptied','volumechange'].forEach(function(ev){
        root.addEventListener(ev, function(e){ if (e.target && e.target.tagName) { track(e.target); setTimeout(report, 60); } }, true);
      });
      return root;
    };
  } catch (e) {}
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

/**
 * The WebView of every tab and pop-up. Chromium pauses video when it is told that its window is gone (app in the
 * background, screen off). While this page is playing, it is told that the window is still visible.
 */
internal class BgWebView(context: Context) : WebView(context) {
    private var realWindowVisibility = View.VISIBLE

    /** uptime of the last finished tap on the page (used by the redirect guard) */
    var lastTouchAt = 0L
        private set

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_UP) lastTouchAt = android.os.SystemClock.uptimeMillis()
        return super.dispatchTouchEvent(ev)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        realWindowVisibility = visibility
        super.onWindowVisibilityChanged(if (staysAwake(this)) View.VISIBLE else visibility)
    }

    /** Call after the playing state changed. */
    fun syncWindowVisibility() {
        super.onWindowVisibilityChanged(if (staysAwake(this)) View.VISIBLE else realWindowVisibility)
    }
}

/** Runs the media hook before the page's own scripts, in every frame (embedded players too). Call before loading. */
internal fun installMediaHook(wv: WebView) {
    try {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
            WebViewCompat.addDocumentStartJavaScript(wv, MEDIA_HOOK_JS, setOf("*"))
    } catch (e: Exception) { AppLog.e("BrowserMedia", "cannot add the media hook", e) }
}

/** Ids of the frames that are playing, per WebView. */
private val playingFrames = WeakHashMap<WebView, HashSet<String>>()
private val pendingStops = WeakHashMap<WebView, Runnable>()
private val mediaHandler = Handler(Looper.getMainLooper())

/** A short gap (next track, buffering) must not put the page to sleep, so "stopped" is applied after a delay. */
private const val STOP_DELAY_MS = 8000L

private fun MainActivity.updatePlaying(wv: WebView) {
    pendingStops.remove(wv)?.let { mediaHandler.removeCallbacks(it) }
    if (!playingFrames[wv].isNullOrEmpty()) {
        if (mediaPlayingViews.add(wv)) onMediaStateChanged()
    } else if (mediaPlayingViews.contains(wv)) {
        val ref = WeakReference(wv)
        val stop = Runnable {
            val v = ref.get() ?: return@Runnable
            pendingStops.remove(v)
            if (mediaPlayingViews.remove(v)) onMediaStateChanged()
        }
        pendingStops[wv] = stop
        mediaHandler.postDelayed(stop, STOP_DELAY_MS)
    }
}

/** A new page is loading: what the old page reported no longer counts. */
internal fun MainActivity.resetMediaFrames(wv: WebView) {
    playingFrames.remove(wv)
    pagesWithMedia.remove(wv)
    updatePlaying(wv)
}

/** JavaScript bridge (one per WebView). Runs on a WebView thread, so everything is posted to the main thread. */
internal class MediaBridge(private val act: MainActivity, private val wv: WebView) {
    @JavascriptInterface
    fun state(frame: String, playing: Boolean) {
        act.runOnUiThread { act.reportFrame(wv, frame, playing) }
    }
}

private fun MainActivity.reportFrame(wv: WebView, frame: String, playing: Boolean) {
    val frames = playingFrames.getOrPut(wv) { HashSet() }
    if (playing) { frames.add(frame); pagesWithMedia.add(wv) } else frames.remove(frame)
    updatePlaying(wv)
}

/** A playing tab that is not selected stays VISIBLE (a GONE WebView pauses its video), but off the screen. */
internal fun keepPlayingTabAlive(wv: WebView) {
    wv.translationX = wv.resources.displayMetrics.widthPixels * 3f
    wv.visibility = View.VISIBLE
    wv.isFocusable = false
    wv.isFocusableInTouchMode = false
    try { wv.onResume() } catch (e: Exception) { }
    try { wv.evaluateJavascript(KEEP_ALIVE_JS, null) } catch (e: Exception) { }
}

/** Something started / stopped playing: update the speaker icons, pause hidden tabs that stopped, start / stop the service. */
internal fun MainActivity.onMediaStateChanged() {
    webTabs.forEachIndexed { i, tab ->
        if (i != currentTabIndex && !staysAwake(tab.webView) && !BatchAuto.holds(tab.webView)) {
            tab.webView.visibility = View.GONE
            tab.webView.translationX = 0f
            try { tab.webView.onPause() } catch (e: Exception) { }   // a hidden tab that stopped playing can sleep again
        }
    }
    updateTabTitles()
    updatePopupService()
    webTabs.forEach { (it.webView as? BgWebView)?.syncWindowVisibility() }
    popupWindows.forEach { (it.webView as? BgWebView)?.syncWindowVisibility() }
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
    wv.translationX = 0f
    wv.translationZ = -1f
    wv.visibility = View.VISIBLE
    wv.isFocusable = false // its touches must not take the keyboard from the tab in front
    wv.isFocusableInTouchMode = false
    try { wv.onResume() } catch (e: Exception) { }
    try { wv.evaluateJavascript(KEEP_ALIVE_JS, null) } catch (e: Exception) { }
}

internal fun MainActivity.bringBatchPageForward(wv: WebView) {
    wv.translationX = 0f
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
        if (staysAwake(wv)) keepPlayingTabAlive(wv)
        else {
            wv.visibility = View.GONE
            try { wv.onPause() } catch (e: Exception) { }
        }
    }
}

internal fun MainActivity.syncBackgroundHosts() {
    fun needsHost(wv: WebView) =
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
