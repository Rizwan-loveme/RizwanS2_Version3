package com.srizwan.whatsapp

import android.app.DownloadManager
import android.content.Context
import android.content.MutableContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/** What the screen (activity) offers to the page while it is in front. When there is none, the page's requests are declined. */
interface WaUi {
    fun chooseFiles(cb: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean
    fun onWebPermission(request: PermissionRequest)
    fun onWebPermissionCanceled(request: PermissionRequest)
    fun onGeolocation(origin: String, cb: GeolocationPermissions.Callback)
    fun showCustomView(view: View, cb: WebChromeClient.CustomViewCallback)
    fun hideCustomView()
    fun onProgress(percent: Int)
    fun onUnread(count: Int)
    fun onLoadFailed()
    fun onLoadOk()
    fun onRendererGone()
}

/**
 * Holds the one WebView of WhatsApp Web for the whole process, so the page (and its session / connection) lives on when the screen is
 * closed: the activity attaches it to its layout and detaches it again; [WaService] keeps the process alive.
 * Session data (cookies, IndexedDB, local storage) is kept by the WebView itself, so the QR code is scanned only once.
 */
internal object WaWeb {
    const val HOST = "web.whatsapp.com"
    const val HOME_URL = "https://web.whatsapp.com/"

    @Volatile var host: String? = null
    @Volatile var activityResumed = false
    @Volatile var unread = 0
    @Volatile var ui: WaUi? = null

    private var web: WebView? = null
    private var wrapper: MutableContextWrapper? = null

    fun existing(): WebView? = web

    /** The WebView (created on first use, then loads WhatsApp Web). Main thread only. */
    fun obtain(ctx: Context): WebView {
        web?.let { return it }
        val app = ctx.applicationContext
        // A MutableContextWrapper lets the screen (activity) be the context while it shows the page, and the application take over when it is gone.
        val mw = MutableContextWrapper(app)
        val wv = WebView(mw)
        wrapper = mw
        web = wv
        configure(app, wv)
        wv.loadUrl(HOME_URL)
        return wv
    }

    /** Puts the page into [container] (the screen is now its context). */
    fun attach(activity: android.app.Activity, container: ViewGroup): WebView {
        val wv = obtain(activity)
        wrapper?.setBaseContext(activity)
        (wv.parent as? ViewGroup)?.removeView(wv)
        container.addView(wv, 0, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        wv.onResume()
        wv.resumeTimers()
        return wv
    }

    /** Takes the page out of the screen again; it keeps running (the application is its context). */
    fun detach(app: Context) {
        val wv = web ?: return
        (wv.parent as? ViewGroup)?.removeView(wv)
        wrapper?.setBaseContext(app.applicationContext)
    }

    private fun desktopUserAgent(ctx: Context): String {
        val def = try { WebSettings.getDefaultUserAgent(ctx) } catch (_: Throwable) { "" }
        val major = Regex("Chrome/(\\d+)").find(def)?.groupValues?.get(1) ?: "124"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
    }

    @Suppress("SetJavaScriptEnabled", "DEPRECATION")
    private fun configure(app: Context, wv: WebView) {
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.javaScriptCanOpenWindowsAutomatically = false
        s.setSupportMultipleWindows(false)
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.userAgentString = desktopUserAgent(app)
        applyLayout(app, wv)
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(wv, true)
        // Keep the page's process important even when no screen shows it (needed for background notifications).
        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        wv.setBackgroundColor(0xFF0B141A.toInt())
        wv.addJavascriptInterface(WaBridge(app), "WaAndroid")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(wv, WaScripts.MAIN, setOf("https://$HOST"))
            } catch (_: Throwable) {
            }
        }
        wv.webViewClient = Client(app)
        wv.webChromeClient = Chrome(app)
        wv.setDownloadListener { url, ua, cd, mime, _ -> handleDownload(app, wv, url, ua, cd, mime) }
    }

    /** Phone-width responsive page (default) or the wide desktop viewport with zoom. */
    fun applyLayout(ctx: Context, target: WebView? = null) {
        val wv = target ?: web ?: return
        val s = wv.settings
        val desktop = WaPrefs.desktopSite(ctx)
        s.useWideViewPort = desktop
        s.loadWithOverviewMode = desktop
        s.setSupportZoom(desktop)
        s.builtInZoomControls = desktop
        s.displayZoomControls = false
        s.textZoom = 100
    }

    fun reload() { web?.reload() }

    fun destroy() {
        val wv = web ?: return
        web = null
        host = null
        unread = 0
        try {
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.removeJavascriptInterface("WaAndroid")
            wv.webChromeClient = null
            wv.destroy()
        } catch (_: Throwable) {
        }
    }

    /** Removes only WhatsApp Web's data (not the app's Browser): storage of that origin and its cookies. */
    fun clearWhatsAppData(then: () -> Unit) {
        val wv = web ?: return then()
        wv.loadUrl("about:blank")
        wv.postDelayed({
            try { WebStorage.getInstance().deleteOrigin("https://$HOST") } catch (_: Throwable) {}
            val cm = CookieManager.getInstance()
            listOf("https://$HOST/", "https://whatsapp.com/", "https://www.whatsapp.com/").forEach { u ->
                cm.getCookie(u)?.split(";")?.forEach { c ->
                    val name = c.substringBefore('=').trim()
                    if (name.isNotEmpty()) {
                        val d = Uri.parse(u).host
                        cm.setCookie(u, "$name=; Max-Age=0; Path=/")
                        cm.setCookie(u, "$name=; Max-Age=0; Path=/; Domain=.${d?.removePrefix("www.")}")
                    }
                }
            }
            cm.flush()
            unread = 0
            then()
        }, 600)
    }

    // ── clients ──────────────────────────────────────────────────────

    private fun openOutside(app: Context, uri: Uri) {
        try {
            app.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) {
        }
    }

    private class Client(private val app: Context) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val u = request.url
            val h = u.host?.lowercase()
            val scheme = u.scheme?.lowercase()
            if ((scheme == "https" || scheme == "http") && h == HOST) return false
            if (scheme == "about" || scheme == "blob" || scheme == "data") return false
            // wa.me/<phone>?text=...  and  api.whatsapp.com/send?phone=...&text=...  open the chat inside WhatsApp Web.
            if (h == "wa.me") {
                val phone = u.pathSegments.firstOrNull()?.filter { it.isDigit() }.orEmpty()
                if (phone.isNotEmpty()) {
                    view.loadUrl(chatUrl(phone, u.getQueryParameter("text")))
                    return true
                }
            }
            if (h == "api.whatsapp.com" && u.path == "/send") {
                val phone = u.getQueryParameter("phone")?.filter { it.isDigit() }.orEmpty()
                if (phone.isNotEmpty()) {
                    view.loadUrl(chatUrl(phone, u.getQueryParameter("text")))
                    return true
                }
            }
            if (request.isForMainFrame || request.hasGesture()) openOutside(app, u)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            host = try { Uri.parse(url).host?.lowercase() } catch (_: Throwable) { null }
            if (host == HOST && !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                view.evaluateJavascript(WaScripts.MAIN, null)
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (host == HOST) view.evaluateJavascript(WaScripts.MAIN, null)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame && request.url.host == HOST) ui?.onLoadFailed()
        }

        override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
            // The page's renderer died (memory): drop this WebView; the screen builds a new one.
            destroy()
            ui?.onRendererGone()
            return true
        }
    }

    private class Chrome(private val app: Context) : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            ui?.onProgress(newProgress)
            if (newProgress >= 100) ui?.onLoadOk()
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            val m = Regex("^\\((\\d+)\\)").find(title.orEmpty())
            val n = m?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (n != unread) {
                unread = n
                ui?.onUnread(n)
                WaNotifier.refreshService(app)
            }
        }

        override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            val u = ui
            if (u == null) { cb.onReceiveValue(null); return true }
            return u.chooseFiles(cb, params)
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            val u = ui
            if (u == null || request.origin.host != HOST) { request.deny(); return }
            u.onWebPermission(request)
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest) {
            ui?.onWebPermissionCanceled(request)
        }

        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
            val u = ui
            if (u == null || Uri.parse(origin).host != HOST) callback.invoke(origin, false, false) else u.onGeolocation(origin, callback)
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            val u = ui
            if (u == null) callback.onCustomViewHidden() else u.showCustomView(view, callback)
        }

        override fun onHideCustomView() { ui?.hideCustomView() }

        // Some phones crash in the video player when this is null.
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    fun chatUrl(phone: String, text: String?): String {
        val b = Uri.parse("${HOME_URL}send").buildUpon().appendQueryParameter("phone", phone.filter { it.isDigit() })
        if (!text.isNullOrEmpty()) b.appendQueryParameter("text", text)
        return b.build().toString()
    }

    // ── downloads ────────────────────────────────────────────────────

    private fun handleDownload(app: Context, wv: WebView, url: String, ua: String?, cd: String?, mime: String?) {
        val fallback = URLUtil.guessFileName(url, cd, mime)
        when {
            url.startsWith("blob:") -> {
                wv.evaluateJavascript(
                    "window.__waSaveBlob&&window.__waSaveBlob(${JSONObject.quote(url)},${JSONObject.quote(mime.orEmpty())},${JSONObject.quote(fallback)})", null
                )
            }
            url.startsWith("data:") -> {
                try {
                    val comma = url.indexOf(',')
                    val head = url.substring(5, comma)
                    val bytes = if (head.contains("base64")) Base64.decode(url.substring(comma + 1), Base64.DEFAULT)
                    else Uri.decode(url.substring(comma + 1)).toByteArray()
                    val id = "data" + System.nanoTime()
                    val m = head.substringBefore(';').ifEmpty { mime.orEmpty() }
                    if (WaDownloads.begin(app, id, fallback, m)) {
                        WaDownloads.chunk(app, id, Base64.encodeToString(bytes, Base64.NO_WRAP), true)
                    }
                } catch (_: Throwable) {
                    Toast.makeText(app, R.string.wa_save_failed, Toast.LENGTH_SHORT).show()
                }
            }
            url.startsWith("http://") || url.startsWith("https://") -> {
                try {
                    val r = DownloadManager.Request(Uri.parse(url))
                        .setMimeType(mime)
                        .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url).orEmpty())
                        .addRequestHeader("User-Agent", ua.orEmpty())
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "${WaDownloads.FOLDER}/$fallback")
                    (app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(r)
                    Toast.makeText(app, app.getString(R.string.wa_saved, fallback), Toast.LENGTH_SHORT).show()
                } catch (_: Throwable) {
                    Toast.makeText(app, R.string.wa_save_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
