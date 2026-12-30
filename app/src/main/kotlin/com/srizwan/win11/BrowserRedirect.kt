package com.srizwan.win11

import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Toast
import java.util.WeakHashMap

// =====================================================================
// AUTOMATIC REDIRECT GUARD
//
// A page that sends the tab to ANOTHER SITE by itself (script `location = ...`, meta refresh, a server redirect
// after an ad script ran, ...) — e.g. the address is  google.com  and the page turns it into  luggy.com —
// is stopped, and a dialog asks:
//
//      Redirect detected
//      google.com wants to take this tab to luggy.com
//      [ ] Remember for this site (until the app is closed)
//                                              [Allow]  [Block]
//
//  * Allow -> the new address is loaded now.   Block -> the tab stays on the page it was on.
//  * Never asked for: a link / button the USER tapped (request.hasGesture), an address typed in the address bar,
//    the first load of an empty tab (about:blank), moves inside the same site (www.x.com -> m.x.com),
//    and the server redirect chain of a link the user tapped a moment ago (google.com/url?q=... -> target).
//  * "Remember" is kept in memory only (reset when the app is closed), per "from site -> to site".
//  * Called from the WebViewClient of the tabs (BrowserUi.kt: addNewTab) and of the popups (BrowserPopup.kt).
// =====================================================================

/** time of the last navigation of a WebView that the user started (tap on a link) */
private val lastUserNav = WeakHashMap<WebView, Long>()
/** "fromSite>toSite" -> allowed (kept until the app is closed) */
private val redirectDecisions = HashMap<String, Boolean>()
/** true while the dialog is on screen: further automatic redirects are blocked until it is answered */
private var redirectDialogOpen = false
private var lastRedirectToast = 0L

/** a server redirect that follows a tap within this time belongs to that tap (link shorteners, google.com/url, ...) */
private const val USER_REDIRECT_WINDOW_MS = 5000L

private val SECOND_LEVEL_LABELS = setOf("co", "com", "org", "net", "gov", "edu", "ac", "or", "ne", "go")

/** Rough "site" of a host: www.google.com / accounts.google.com -> google.com, news.bbc.co.uk -> bbc.co.uk. */
internal fun siteOf(host: String?): String {
    val h = host?.lowercase()?.trim('.').orEmpty()
    if (h.isEmpty()) return ""
    if (h.all { it.isDigit() || it == '.' } || h.contains(':')) return h // IP address
    val parts = h.split('.')
    if (parts.size <= 2) return h
    val keep = if (parts.last().length == 2 && parts[parts.size - 2] in SECOND_LEVEL_LABELS) 3 else 2
    return parts.takeLast(keep).joinToString(".")
}

/**
 * Call at the top of shouldOverrideUrlLoading. Returns true when the navigation was taken over here (it is cancelled;
 * if the user taps "Allow" the address is loaded afterwards). Returns false when the page may load normally.
 *
 * [bringFront]: the request comes from a floating overlay popup while another app is on screen - the app is brought
 * to the front first so the dialog can be seen.
 */
internal fun MainActivity.guardRedirect(view: WebView, request: WebResourceRequest, bringFront: Boolean = false): Boolean {
    if (!request.isForMainFrame) return false
    val scheme = request.url.scheme?.lowercase() ?: return false
    if (scheme != "http" && scheme != "https") return false

    val now = SystemClock.uptimeMillis()
    val isRedirect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && request.isRedirect

    // the user tapped a link / button: that is their own choice
    if (request.hasGesture() && !isRedirect) { lastUserNav[view] = now; return false }
    // the server redirect chain of a link that was tapped a moment ago
    if (isRedirect && now - (lastUserNav[view] ?: 0L) < USER_REDIRECT_WINDOW_MS) return false

    // a form submit (POST) never comes through here, only its server redirect does: the screen tap tells it was the user
    if (isRedirect && now - ((view as? BgWebView)?.lastTouchAt ?: 0L) < USER_REDIRECT_WINDOW_MS) return false

    val fromUrl = view.url
    if (fromUrl.isNullOrEmpty() || fromUrl == "about:blank") return false // first load of an empty tab
    val fromHost = runCatching { Uri.parse(fromUrl).host }.getOrNull()
    val toHost = request.url.host
    val fromSite = siteOf(fromHost)
    val toSite = siteOf(toHost)
    if (fromSite.isEmpty() || toSite.isEmpty() || fromSite == toSite) return false // same site

    val toUrl = request.url.toString()
    val key = "$fromSite>$toSite"
    when (redirectDecisions[key]) {
        true -> return false
        false -> { redirectBlockedToast(toHost ?: toSite); return true }
        null -> { /* ask below */ }
    }
    if (redirectDialogOpen) return true // one dialog at a time; further automatic redirects are refused

    if (bringFront) bringAppToFront()
    redirectDialogOpen = true
    var answered = false
    fun answer(allow: Boolean, remember: Boolean) {
        if (answered) return
        answered = true
        redirectDialogOpen = false
        if (remember) redirectDecisions[key] = allow
        if (allow) {
            try { view.loadUrl(toUrl) } catch (e: Exception) { AppLog.e("BrowserRedirect", "cannot load the redirect", e) }
        } else {
            redirectBlockedToast(toHost ?: toSite)
        }
    }
    runOnUiThread {
        try {
            val remember = CheckBox(this).apply {
                text = "Remember for this site (until the app is closed)"
                textSize = 13f
                setTextColor(Color.parseColor("#D0D0D0"))
                buttonTintList = ColorStateList.valueOf(Color.parseColor("#4CC2FF"))
            }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(4), 0, 0)
                addView(remember)
            }
            val shown = if (toUrl.length > 120) toUrl.take(117) + "…" else toUrl
            W11Dialog.Builder(this)
                .setTitle("Redirect detected")
                .setMessage("${fromHost ?: fromSite} wants to take this tab to ${toHost ?: toSite}\n\n$shown")
                .setView(box)
                .setCancelable(false)
                .setPositiveButton("Allow") { _, _ -> answer(true, remember.isChecked) }
                .setNegativeButton("Block") { _, _ -> answer(false, remember.isChecked) }
                .show()
        } catch (e: Exception) {
            AppLog.e("BrowserRedirect", "cannot show the redirect dialog", e)
            answer(false, false)
        }
    }
    return true
}

private fun MainActivity.redirectBlockedToast(host: String) {
    val now = SystemClock.uptimeMillis()
    if (now - lastRedirectToast < 2000) return
    lastRedirectToast = now
    Toast.makeText(this, "Redirect to $host blocked", Toast.LENGTH_SHORT).show()
}
