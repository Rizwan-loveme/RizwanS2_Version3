package com.srizwan.win11

import android.os.Handler
import android.os.Looper
import android.webkit.WebSettings
import android.webkit.WebView
import java.util.WeakHashMap

// =====================================================================
// BACK / FORWARD FROM MEMORY
//
// Going Back / Forward to a page that was already open should not load it again from the network.
// While a history step (goBack / goForward) is running, the tab's WebView uses LOAD_CACHE_ELSE_NETWORK:
// the page and its files come from the WebView's own cache (memory + disk) even when they are "expired",
// and the network is only used for what is not cached. When the page has finished loading the normal
// cache mode (LOAD_DEFAULT) is back, so links and reloads behave as before.
//
//  * Used by the Back button / system Back (BrowserHome.kt: browserGoBack) and the Forward button (BrowserUi.kt).
//  * The tab WebViews themselves stay alive in memory, so switching tabs never reloads a page either.
//  * Limit of the system WebView: a page that forbids caching (Cache-Control: no-store) is still loaded again,
//    and a page's live JavaScript state is not frozen (that would be a real "back/forward cache", which the
//    Android WebView does not offer).
//  * Safety: if no page-finished event arrives (navigation cancelled), the normal cache mode is restored after 20 s.
// =====================================================================

private val memHandler = Handler(Looper.getMainLooper())
private val memRestore = WeakHashMap<WebView, Runnable>()
private const val MEMORY_MODE_MAX_MS = 20_000L

/** The next page load of [wv] (a history step) prefers the cache. Call right before goBack() / goForward(). */
internal fun enterPageMemory(wv: WebView) {
    try {
        wv.settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
        memRestore.remove(wv)?.let { memHandler.removeCallbacks(it) }
        val r = Runnable { leavePageMemory(wv) }
        memRestore[wv] = r
        memHandler.postDelayed(r, MEMORY_MODE_MAX_MS)
    } catch (e: Exception) {
        AppLog.e("PageMemory", "cannot switch the cache mode", e)
    }
}

/** Back to the normal cache mode (called when the page has finished loading, and by the safety timer). */
internal fun leavePageMemory(wv: WebView?) {
    if (wv == null) return
    try {
        memRestore.remove(wv)?.let { memHandler.removeCallbacks(it) }
        wv.settings.cacheMode = WebSettings.LOAD_DEFAULT
    } catch (e: Exception) { }
}

/** goBack() that takes the page from memory / cache. */
internal fun WebView.goBackFromMemory() {
    enterPageMemory(this)
    goBack()
}

/** goForward() that takes the page from memory / cache. */
internal fun WebView.goForwardFromMemory() {
    enterPageMemory(this)
    goForward()
}
