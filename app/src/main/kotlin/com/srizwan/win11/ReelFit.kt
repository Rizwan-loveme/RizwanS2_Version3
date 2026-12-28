package com.srizwan.win11

import android.view.View
import android.widget.FrameLayout

/*
 * Reels are drawn as wide as the page, so in the built-in browser (tab bar + address bar + taskbar) their bottom
 * is cut off. The page is made a little narrower, just enough for the whole reel to fit. No full screen.
 */

/** Height the reel can use divided by the height it wants; "2" when there is no tall video on screen. */
private const val REEL_JS = """(function(){
  var v = document.querySelectorAll('video');
  for (var i = 0; i < v.length; i++) {
    var r = v[i].getBoundingClientRect();
    if (r.width > innerWidth * 0.9 && r.height > r.width * 1.5 && r.top >= 0 && r.top < 160) return (innerHeight - r.top) / r.height;
  }
  return 2;
})()"""

private var reelLoopRunning = false
private var lastRatio = 1f

internal fun MainActivity.startReelFit() {
    if (reelLoopRunning) return
    reelLoopRunning = true
    val host = window.decorView
    lateinit var tick: Runnable
    tick = Runnable {
        if (isDestroyed) { reelLoopRunning = false; return@Runnable }
        try { fitReel() } catch (e: Exception) { AppLog.e("ReelFit", "fit failed", e) }
        host.postDelayed(tick, 1200)
    }
    host.postDelayed(tick, 1200)
}

private fun MainActivity.fitReel() {
    val wv = webTabs.getOrNull(currentTabIndex)?.webView ?: return
    if (wv.visibility != View.VISIBLE || !wv.isShown) return
    val site = wv.url?.let { android.net.Uri.parse(it).host } ?: return
    if (!site.endsWith("facebook.com") && !site.endsWith("instagram.com")) { setSideMargin(wv, 0); return }
    wv.evaluateJavascript(REEL_JS) { result ->
        val ratio = result?.toFloatOrNull() ?: return@evaluateJavascript
        val steady = kotlin.math.abs(ratio - lastRatio) < 0.02f // not in the middle of a swipe
        lastRatio = ratio
        if (!steady) return@evaluateJavascript
        val full = (wv.parent as? View)?.width ?: return@evaluateJavascript
        val margin = (wv.layoutParams as? FrameLayout.LayoutParams)?.leftMargin ?: return@evaluateJavascript
        val now = full - margin * 2
        when {
            ratio >= 1.05f -> setSideMargin(wv, 0)          // no reel any more
            ratio < 0.98f -> setSideMargin(wv, (full - maxOf(now * ratio, full * 0.8f).toInt()) / 2)
        }
    }
}

private fun setSideMargin(wv: View, margin: Int) {
    val lp = wv.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.leftMargin == margin) return
    lp.leftMargin = margin
    lp.rightMargin = margin
    wv.layoutParams = lp
}
