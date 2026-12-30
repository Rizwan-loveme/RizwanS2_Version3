package com.srizwan.win11

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat

// =====================================================================
// Shared by the tabs (BrowserUi.kt) and the pop-up windows (BrowserPopup.kt):
// dead renderer, HTTP login box, certificate warning, location, full screen video, desktop user agent.
// =====================================================================

// ── desktop user agent ──

/** Desktop Chrome with the version of the installed WebView (a fixed old version makes sites ask for an update). */
internal fun MainActivity.desktopUserAgent(): String {
    val ua = try { WebSettings.getDefaultUserAgent(this) } catch (e: Exception) { "" }
    val major = Regex("Chrome/(\\d+)").find(ua)?.groupValues?.get(1) ?: "120"
    return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
}

// ── the WebView renderer process died (out of memory / crash) ──

/** address -> when its renderer last died, so that a page that always crashes is not reloaded forever */
private val lastCrash = HashMap<String, Long>()
private var lastCrashToast = 0L
private const val CRASH_LOOP_MS = 60_000L

/** Returns true: the app stays alive, the dead WebView is replaced (tab) or closed (pop-up). */
internal fun MainActivity.recoverDeadWebView(view: WebView): Boolean {
    AppLog.e("BrowserFixes", "WebView renderer gone", RuntimeException("onRenderProcessGone"))
    Handler(Looper.getMainLooper()).post {
        try {
            val now = SystemClock.uptimeMillis()
            if (now - lastCrashToast > 3000) {
                lastCrashToast = now
                Toast.makeText(this, "The page stopped (low memory). Recovering…", Toast.LENGTH_SHORT).show()
            }
            mediaPlayingViews.remove(view)
            if (customView != null) hideVideoFullscreen()
            val popup = popupWindows.firstOrNull { it.webView === view }
            if (popup != null) closePopup(popup) else replaceDeadTab(view)
        } catch (e: Exception) {
            AppLog.e("BrowserFixes", "cannot recover the page", e)
        }
    }
    return true
}

private fun MainActivity.replaceDeadTab(dead: WebView) {
    val index = webTabs.indexOfFirst { it.webView === dead }
    if (index < 0) return
    val old = webTabs[index]
    val wasCurrent = index == currentTabIndex
    val now = SystemClock.uptimeMillis()
    var url = if (old.isHome || old.url.isEmpty()) HOME_URL else old.url
    if (url != HOME_URL) {
        val before = lastCrash[url]
        lastCrash[url] = now
        if (before != null && now - before < CRASH_LOOP_MS) url = HOME_URL
    }

    val count = webTabs.size
    addNewTab(url, switch = false, desktop = old.isDesktopMode)
    if (webTabs.size == count) return
    // move the new tab (added at the end) to the place of the dead one
    val fresh = webTabs.removeAt(webTabs.size - 1)
    fresh.fromHome = old.fromHome
    fresh.title = old.title
    webTabs.add(index, fresh)
    val chip = tabContainer.getChildAt(tabContainer.childCount - 1)
    tabContainer.removeView(chip)
    tabContainer.addView(chip, index)

    // drop the dead tab (now right after the new one)
    webTabs.removeAt(index + 1)
    tabContainer.removeViewAt(index + 1)
    webTabs.forEach { if (it.openerWebView === dead) it.openerWebView = fresh.webView }
    popupWindows.filter { it.owner == old }.forEach { it.owner = fresh }
    old.home?.let { webContainer.removeView(it) }
    old.home = null
    (dead.parent as? ViewGroup)?.removeView(dead)
    dead.destroy()

    if (wasCurrent) switchTab(index) else updateTabTitles()
}

// ── HTTP user name / password (routers, private servers) ──

internal fun MainActivity.askHttpAuth(handler: HttpAuthHandler, host: String, realm: String) {
    if (isFinishing || isDestroyed) { handler.cancel(); return }
    try {
        val user = EditText(this).apply { hint = "User name"; setSingleLine(true) }.glassStyle()
        val pass = EditText(this).apply {
            hint = "Password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }.glassStyle()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(user)
            addView(pass)
        }
        W11Dialog.Builder(this)
            .setTitle("Sign in")
            .setMessage(if (realm.isBlank()) host else "$host\n$realm")
            .setView(box)
            .setCancelable(false)
            .setPositiveButton("Sign in") { _, _ -> handler.proceed(user.text.toString(), pass.text.toString()) }
            .setNegativeButton("Cancel") { _, _ -> handler.cancel() }
            .show()
    } catch (e: Exception) {
        AppLog.e("BrowserFixes", "cannot show the sign-in box", e)
        handler.cancel()
    }
}

// ── bad certificate: stays blocked, but the user is told why ──

private var lastSslToast = 0L

internal fun MainActivity.refuseBadCertificate(handler: SslErrorHandler, error: SslError) {
    handler.cancel()
    val now = SystemClock.uptimeMillis()
    if (now - lastSslToast < 4000) return
    lastSslToast = now
    val host = runCatching { Uri.parse(error.url).host }.getOrNull().orEmpty()
    val why = when (error.primaryError) {
        SslError.SSL_EXPIRED -> "certificate expired"
        SslError.SSL_IDMISMATCH -> "certificate is for another site"
        SslError.SSL_UNTRUSTED -> "certificate is not trusted"
        SslError.SSL_NOTYETVALID, SslError.SSL_DATE_INVALID -> "wrong certificate date (check the phone's date)"
        else -> "certificate problem"
    }
    Toast.makeText(this, "Blocked, not secure: $host ($why)", Toast.LENGTH_LONG).show()
}

// ── location ──

internal fun MainActivity.hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal fun MainActivity.askWebLocation(origin: String, callback: GeolocationPermissions.Callback) {
    val site = runCatching { Uri.parse(origin).host }.getOrNull() ?: origin
    try {
        W11Dialog.Builder(this)
            .setTitle("Allow location?")
            .setMessage("$site wants to use your location.")
            .setCancelable(false)
            .setPositiveButton("Allow") { _, _ ->
                pendingGeo?.let { it.second.invoke(it.first, false, false) }
                pendingGeo = origin to callback
                if (hasLocationPermission()) finishGeoPermission()
                else geoPermissionLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            }
            .setNegativeButton("Block") { _, _ -> callback.invoke(origin, false, false) }
            .show()
    } catch (e: Exception) {
        callback.invoke(origin, false, false)
    }
}

internal fun MainActivity.finishGeoPermission() {
    val (origin, callback) = pendingGeo ?: return
    pendingGeo = null
    callback.invoke(origin, hasLocationPermission(), false)
}

// ── full screen video ──

internal fun MainActivity.showVideoFullscreen(view: View?, callback: WebChromeClient.CustomViewCallback?) {
    if (view == null || customView != null) { callback?.onCustomViewHidden(); return }
    customView = view
    customViewCallback = callback
    originalOrientation = requestedOrientation
    (window.decorView as FrameLayout).addView(
        view,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    )
    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility =
        (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
    tabLayout.visibility = View.GONE
}

internal fun MainActivity.hideVideoFullscreen() {
    if (customView == null) return
    (window.decorView as FrameLayout).removeView(customView)
    customView = null
    requestedOrientation = originalOrientation
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
    tabLayout.visibility = View.VISIBLE
    if (rootLayoutInit) ViewCompat.requestApplyInsets(rootLayout)
    customViewCallback?.onCustomViewHidden()
    customViewCallback = null
}
