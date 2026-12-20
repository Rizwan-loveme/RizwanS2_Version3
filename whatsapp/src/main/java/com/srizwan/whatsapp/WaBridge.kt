package com.srizwan.whatsapp

import android.content.Context
import android.webkit.JavascriptInterface

/**
 * The `WaAndroid` object the injected script talks to. The WebView only ever shows web.whatsapp.com (every other address is opened
 * outside), and every call is ignored when the page that is loaded is not that host.
 */
class WaBridge internal constructor(private val app: Context) {

    private fun trusted() = WaWeb.host == WaWeb.HOST

    @JavascriptInterface
    fun showNotification(title: String?, body: String?, key: String?, icon: String?) {
        if (!trusted()) return
        WaNotifier.showMessage(app, title.orEmpty().take(200), body.orEmpty().take(1000), key.orEmpty().take(200), icon.orEmpty())
    }

    @JavascriptInterface
    fun cancel(key: String?) {
        if (!trusted()) return
        WaNotifier.cancelKey(app, key.orEmpty())
    }

    @JavascriptInterface
    fun beginDownload(id: String?, name: String?, mime: String?): Boolean {
        if (!trusted() || id.isNullOrBlank()) return false
        return WaDownloads.begin(app, id, name.orEmpty(), mime.orEmpty())
    }

    @JavascriptInterface
    fun chunk(id: String?, base64: String?, last: Boolean) {
        if (!trusted() || id.isNullOrBlank()) return
        WaDownloads.chunk(app, id, base64.orEmpty(), last)
    }

    @JavascriptInterface
    fun abortDownload(id: String?) {
        if (!trusted() || id.isNullOrBlank()) return
        WaDownloads.abort(app, id)
    }
}
