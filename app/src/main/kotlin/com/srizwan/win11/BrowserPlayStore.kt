package com.srizwan.win11

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.Toast
import java.util.WeakHashMap

// =====================================================================
// LINKS THAT LEAVE THE BROWSER (Play Store, YouTube, Facebook, WhatsApp, Telegram, maps, phone, e-mail, ...)
//
// The built-in browser never opens another app by itself. A market:// / intent:// / custom-scheme link or a
// https://play.google.com/store/... link shows a dialog:
//      [Continue in website]   [Open app]
// ([Cancel] instead of the first button when the link has no website, e.g. tel: or mailto:)
// Called from the WebViewClient of the tabs (BrowserUi.kt) and of the popups (BrowserPopup.kt).
// =====================================================================

private const val PLAY_PKG = "com.android.vending"
private const val PLAY_HOST = "play.google.com"
private const val PLAY_WEB = "https://play.google.com/store"
/** after the dialog is answered, automatic jumps back to the app are ignored for this long */
private const val WEB_CHOICE_MS = 15000L

private val webChosenAt = WeakHashMap<WebView, Long>()
private var playDialogOpen = false

/** [webUrl] null = there is no website for this link; [appIntent] is what "Open app" starts */
private class AppLink(val title: String, val webUrl: String?, val appIntent: Intent)

/** schemes the WebView handles itself */
private val INNER_SCHEMES = setOf("http", "https", "about", "data", "blob", "file", "content", "javascript")

private fun isPlayStoreUrl(u: Uri): Boolean =
    u.host.equals(PLAY_HOST, true) && u.path.orEmpty().startsWith("/store")

/** market://details?id=x -> https://play.google.com/store/apps/details?id=x (also search / developer links) */
private fun marketToWeb(u: Uri): String {
    val query = u.encodedQuery?.let { "?$it" }.orEmpty()
    return when (u.host?.lowercase()) {
        "details", "launch" -> "$PLAY_WEB/apps/details$query"
        "search" -> "$PLAY_WEB/search$query" + if (query.isNotEmpty() && u.getQueryParameter("c") == null) "&c=apps" else ""
        "dev" -> "$PLAY_WEB/apps/dev$query"
        "developer" -> "$PLAY_WEB/apps/developer$query"
        else -> PLAY_WEB
    }
}

private fun viewIntent(uri: Uri) = Intent(Intent.ACTION_VIEW, uri)

private fun isWebUrl(u: String?) = u != null && (u.startsWith("https://", true) || u.startsWith("http://", true))

/** the website of a custom-scheme link; null when there is none */
private fun MainActivity.websiteOf(u: Uri): String? {
    val raw = u.toString()
    val scheme = u.scheme?.lowercase().orEmpty()
    // opaque links such as vnd.youtube:ID have no query parameters
    fun q(name: String) = if (u.isHierarchical) u.getQueryParameter(name) else null
    return when (scheme) {
        "market" -> marketToWeb(u)
        "whatsapp" -> if (u.host == "send") "https://api.whatsapp.com/send?${u.encodedQuery.orEmpty()}"
            else "https://web.whatsapp.com"
        "tg" -> q("domain")?.let { "https://t.me/" + Uri.encode(it) } ?: "https://web.telegram.org"
        "vnd.youtube", "youtube" -> {
            val id = raw.substringAfter(':').trimStart('/').substringBefore('?')
            if (id.length == 11) "https://www.youtube.com/watch?v=$id" else "https://www.youtube.com"
        }
        "geo", "maps" -> {
            val place = raw.substringAfter("q=", "").substringBefore('&')
                .ifEmpty { raw.substringAfter(':').substringBefore('?') }
            "https://www.google.com/maps/search/?api=1&query=$place"
        }
        else -> buildFallbackUrl(raw, scheme)
    }
}

private fun appName(scheme: String): String = when (scheme) {
    "market" -> "Play Store"
    "tel" -> "Phone"
    "mailto" -> "Email"
    "sms", "smsto", "mms", "mmsto" -> "Messages"
    "geo", "maps" -> "Maps"
    "whatsapp" -> "WhatsApp"
    "tg" -> "Telegram"
    "fb", "facebook" -> "Facebook"
    "youtube", "vnd.youtube" -> "YouTube"
    "instagram" -> "Instagram"
    "twitter", "x" -> "X (Twitter)"
    else -> "Open link"
}

/** null when [url] stays inside the browser */
private fun MainActivity.appLinkOf(url: Uri): AppLink? {
    val scheme = url.scheme?.lowercase() ?: return null
    if (scheme == "http" || scheme == "https") {
        if (!isPlayStoreUrl(url)) return null
        return AppLink("Play Store", url.toString(), viewIntent(url).setPackage(PLAY_PKG))
    }
    if (scheme in INNER_SCHEMES) return null

    if (scheme == "intent" || scheme == "android-app") return runCatching {
        val flags = if (scheme == "intent") Intent.URI_INTENT_SCHEME else Intent.URI_ANDROID_APP_SCHEME
        val intent = Intent.parseUri(url.toString(), flags)
        // a web page may only reach activities that accept links from a browser
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        val data = intent.data
        val pkg = intent.`package`
        val web = intent.getStringExtra("browser_fallback_url")?.takeIf { isWebUrl(it) }
            ?: data?.takeIf { isWebUrl(it.toString()) }?.toString()
            ?: data?.let { websiteOf(it) }
            ?: pkg?.takeIf { it.isNotEmpty() }?.let { "$PLAY_WEB/apps/details?id=$it" }
        val title = if (pkg == PLAY_PKG || data?.scheme.equals("market", true)) "Play Store"
            else appName(data?.scheme?.lowercase().orEmpty())
        AppLink(title, web, intent)
    }.getOrNull()

    val intent = when (scheme) {
        "tel" -> Intent(Intent.ACTION_DIAL, url)
        "mailto", "sms", "smsto", "mms", "mmsto" -> Intent(Intent.ACTION_SENDTO, url)
        "market" -> viewIntent(url).setPackage(PLAY_PKG)
        else -> viewIntent(url)
    }
    return AppLink(appName(scheme), websiteOf(url), intent)
}

/** Returns true when the navigation was taken over here. */
internal fun MainActivity.guardPlayStore(view: WebView, request: WebResourceRequest, bringFront: Boolean = false): Boolean {
    val url = request.url
    val scheme = url.scheme?.lowercase() ?: return false
    if (scheme == "http" || scheme == "https") {
        if (!request.isForMainFrame) return false
        // moving around inside the Play website is normal browsing
        if (runCatching { Uri.parse(view.url.orEmpty()).host }.getOrNull().equals(PLAY_HOST, true)) return false
    } else if (scheme in INNER_SCHEMES) return false

    // a link that cannot be read is refused: it must not reach the old "open at once" code
    val link = appLinkOf(url) ?: return scheme != "http" && scheme != "https"

    val tapped = request.hasGesture() &&
        !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && request.isRedirect)
    val answered = webChosenAt[view]
    // the page tries to open the app again by itself right after the dialog was answered: ignore it
    if (!tapped && answered != null && SystemClock.uptimeMillis() - answered < WEB_CHOICE_MS) return true
    if (playDialogOpen) return true

    if (bringFront) bringAppToFront()
    playDialogOpen = true
    runOnUiThread {
        try {
            val dialog = W11Dialog.Builder(this)
                .setTitle(link.title)
                .setMessage("এই লিংকটি কোথায় খুলবেন?")
                .setPositiveButton("Open app") { _, _ -> openLinkedApp(view, link) }
                .setNegativeButton(if (link.webUrl != null) "Continue in website" else "Cancel") { _, _ ->
                    openLinkedWeb(view, link)
                }
                .show()
            dialog.setOnDismissListener {
                playDialogOpen = false
                webChosenAt[view] = SystemClock.uptimeMillis()
            }
        } catch (e: Exception) {
            playDialogOpen = false
            AppLog.e("BrowserPlayStore", "cannot show the dialog", e)
        }
    }
    return true
}

private fun openLinkedWeb(view: WebView, link: AppLink) {
    val web = link.webUrl ?: return
    webChosenAt[view] = SystemClock.uptimeMillis()
    try { view.loadUrl(web) } catch (e: Exception) { AppLog.e("BrowserPlayStore", "cannot load the page", e) }
}

private fun MainActivity.openLinkedApp(view: WebView, link: AppLink) {
    try {
        startActivity(link.appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        // the app is not installed: stay in the browser
        if (e !is ActivityNotFoundException) AppLog.e("BrowserPlayStore", "cannot open the app", e)
        Toast.makeText(this, "প্রয়োজনীয় অ্যাপ পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
        openLinkedWeb(view, link)
    }
}
