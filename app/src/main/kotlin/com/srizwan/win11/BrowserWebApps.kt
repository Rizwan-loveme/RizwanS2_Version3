package com.srizwan.win11

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.srizwan.chooser.picker.FilePicker
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.security.SecureRandom
import java.util.Locale

// =====================================================================
// WEB APPS: an HTML file, a folder or a local website used like an app (like a browser extension)
//
//  * HTML file   : the file and the files beside it (css / js / images ...) run as one app.
//  * Folder      : a whole local website (index.html or the first .html file is the start page).
//  * Local site  : an address such as localhost:3000 or 192.168.0.5:8080 (a server running on this phone or the network).
//
//  How a file / folder app runs: the tab loads  https://<id>.webapp.local/<file>  and this file answers those requests
//  from the folder on the device (shouldInterceptRequest, see interceptWebApp). No server is started and no port is used.
//   - the address never changes, so localStorage / IndexedDB / cookies of the app stay (one origin per app)
//   - fetch / XHR / ES modules / fonts / audio / video (with Range) work; paths are checked, nothing outside the app folder is served
//   - the files are read again on every load, so editing the HTML file and reloading shows the change at once
//  Not supported: service workers (the system WebView needs a real server for them).
//
//  The apps are listed in the Tabs button's dialog, "Apps" side (BrowserTabsDialog.kt). They are kept in SharedPreferences
//  `browser_webapps` (key `apps`, JSON). Removing an app only forgets it; the files are never touched.
// =====================================================================

internal const val WEBAPP_HOST_SUFFIX = ".webapp.local"

internal data class WebApp(
    val id: String,
    val name: String,
    /** [KIND_FILE], [KIND_FOLDER] or [KIND_URL] */
    val kind: String,
    /** the folder that is served (file / folder apps) */
    val root: String,
    /** start page inside [root] ("" = folder start page) */
    val entry: String,
    /** the address of a local website ([KIND_URL]) */
    val url: String
) {
    companion object {
        const val KIND_FILE = "file"
        const val KIND_FOLDER = "folder"
        const val KIND_URL = "url"
    }
}

internal object WebAppStore {
    private const val PREFS = "browser_webapps"
    private const val KEY = "apps"
    private const val ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789"
    private val rnd = SecureRandom()
    @Volatile private var cache: List<WebApp>? = null

    fun load(ctx: Context): List<WebApp> {
        cache?.let { return it }
        val out = ArrayList<WebApp>()
        try {
            val raw = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            if (raw != null) {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val kind = o.optString("kind")
                    if (id.isEmpty() || kind.isEmpty()) continue
                    out.add(WebApp(id, o.optString("name"), kind, o.optString("root"), o.optString("entry"), o.optString("url")))
                }
            }
        } catch (e: Exception) {
            AppLog.e("WebApps", "cannot read the app list", e)
        }
        cache = out
        return out
    }

    fun save(ctx: Context, list: List<WebApp>) {
        cache = list.toList()
        try {
            val arr = JSONArray()
            list.forEach {
                arr.put(
                    JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind)
                        .put("root", it.root).put("entry", it.entry).put("url", it.url)
                )
            }
            ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
        } catch (e: Exception) {
            AppLog.e("WebApps", "cannot save the app list", e)
        }
    }

    fun byId(ctx: Context, id: String): WebApp? = load(ctx).firstOrNull { it.id == id }

    /** A host-name safe id that starts with a letter, e.g. "a7k2m9xq". */
    fun newId(ctx: Context): String {
        while (true) {
            val sb = StringBuilder("a")
            repeat(7) { sb.append(ID_CHARS[rnd.nextInt(ID_CHARS.length)]) }
            val id = sb.toString()
            if (byId(ctx, id) == null) return id
        }
    }
}

/** The address a tab loads for [app]. */
internal fun webAppUrl(app: WebApp): String =
    if (app.kind == WebApp.KIND_URL) app.url
    else "https://${app.id}$WEBAPP_HOST_SUFFIX/" + Uri.encode(app.entry, "/")

/** Opens [app] in a new tab. */
internal fun MainActivity.openWebApp(app: WebApp) {
    addNewTab(webAppUrl(app), switch = true)
}

/**
 * Opens an .html file of the device as a web app in the built-in browser (the file and the files beside it run together, see the header of this file).
 * The app is added to the Apps list once (the same file is never added twice); called by the File Manager, the Downloads list and
 * "Open with" / links from other apps (ExternalOpen.kt).
 */
internal fun MainActivity.openHtmlFile(file: File) {
    val parent = file.parentFile
    if (!file.isFile || parent == null) {
        Toast.makeText(this, "File not available", Toast.LENGTH_SHORT).show()
        return
    }
    val list = WebAppStore.load(this)
    val app = list.firstOrNull { it.kind == WebApp.KIND_FILE && it.root == parent.absolutePath && it.entry == file.name }
        ?: WebApp(WebAppStore.newId(this), file.nameWithoutExtension, WebApp.KIND_FILE, parent.absolutePath, file.name, "").also {
            WebAppStore.save(this, list + it)
        }
    if (shellInit) shell.closeStart(animated = false)
    switchToSection("browser") // also closes the Downloads list
    openWebApp(app)
}

internal fun MainActivity.removeWebApp(app: WebApp) {
    WebAppStore.save(this, WebAppStore.load(this).filter { it.id != app.id })
}

// ── Serving the files ────────────────────────────────────────

/**
 * Call at the top of shouldInterceptRequest (tabs: BrowserUi.kt, floating popups: BrowserPopup.kt).
 * Returns the answer for a request to `<id>.webapp.local`, or null for every other address (the page loads normally).
 */
internal fun MainActivity.interceptWebApp(request: WebResourceRequest): WebResourceResponse? {
    val host = request.url.host?.lowercase(Locale.ROOT) ?: return null
    if (!host.endsWith(WEBAPP_HOST_SUFFIX)) return null
    return try {
        serveWebApp(this, host.removeSuffix(WEBAPP_HOST_SUFFIX), request)
    } catch (e: Throwable) {
        AppLog.e("WebApps", "cannot serve ${request.url}", e)
        webAppError(500, "Could not read the file.")
    }
}

private fun serveWebApp(ctx: Context, id: String, request: WebResourceRequest): WebResourceResponse {
    val method = request.method?.uppercase(Locale.ROOT) ?: "GET"
    if (method != "GET" && method != "HEAD") return webAppError(405, "Only GET and HEAD are served.")
    val app = WebAppStore.byId(ctx, id)
    if (app == null || app.kind == WebApp.KIND_URL) return webAppError(404, "This web app is not installed any more.")
    val rootDir = File(app.root).canonicalFile
    if (!rootDir.isDirectory) return webAppError(404, "The folder of this web app is missing: ${app.root}")

    val rel = (request.url.path ?: "/").trimStart('/')
    val wanted = when {
        rel.isNotEmpty() -> File(rootDir, rel)
        app.entry.isNotEmpty() -> File(rootDir, app.entry)
        else -> rootDir
    }.canonicalFile
    val rootPath = rootDir.path
    if (wanted.path != rootPath && !wanted.path.startsWith(rootPath + File.separator)) {
        return webAppError(403, "This path is outside the app folder.")
    }

    var file = wanted
    if (file.isDirectory) {
        val index = listOf("index.html", "index.htm").map { File(file, it) }.firstOrNull { it.isFile }
            ?: return directoryListing(rootDir, file)
        file = index
    }
    if (!file.isFile || !file.canRead()) return webAppError(404, "Not found: /$rel")

    val mime = mimeOf(file)
    val encoding = if (isTextMime(mime)) "utf-8" else null
    val len = file.length()

    // Range (audio / video seeking)
    var start = 0L
    var end = len - 1
    var partial = false
    val rangeHeader = request.requestHeaders?.entries?.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value
    if (rangeHeader != null && rangeHeader.startsWith("bytes=") && len > 0) {
        val spec = rangeHeader.substring(6).substringBefore(',').trim()
        val a = spec.substringBefore('-').trim()
        val b = spec.substringAfter('-', "").trim()
        if (a.isEmpty()) {
            val n = b.toLongOrNull()
            if (n != null && n > 0) { start = maxOf(0L, len - n); partial = true }
        } else {
            val s = a.toLongOrNull()
            if (s != null) {
                start = s
                end = if (b.isEmpty()) len - 1 else minOf(b.toLongOrNull() ?: (len - 1), len - 1)
                partial = true
            }
        }
        if (partial && (start >= len || start > end)) {
            return WebResourceResponse(
                "text/plain", "utf-8", 416, "Range Not Satisfiable",
                mapOf("Content-Range" to "bytes */$len"), ByteArrayInputStream(ByteArray(0))
            )
        }
    }
    val count = if (len == 0L) 0L else end - start + 1

    val headers = HashMap<String, String>()
    headers["Access-Control-Allow-Origin"] = "*"
    headers["Accept-Ranges"] = "bytes"
    headers["Cache-Control"] = "no-cache"
    headers["Content-Length"] = count.toString()
    if (partial) headers["Content-Range"] = "bytes $start-$end/$len"

    val stream: InputStream = if (method == "HEAD" || count == 0L) {
        ByteArrayInputStream(ByteArray(0))
    } else {
        val fis = FileInputStream(file)
        try {
            if (start > 0) fis.channel.position(start)
        } catch (e: Exception) { fis.close(); throw e }
        if (partial) BoundedStream(fis, count) else fis
    }
    return WebResourceResponse(
        mime, encoding,
        if (partial) 206 else 200, if (partial) "Partial Content" else "OK",
        headers, stream
    )
}

/** Reads at most [left] bytes of [inp] (the end of a Range). */
private class BoundedStream(inp: InputStream, private var left: Long) : FilterInputStream(inp) {
    override fun read(): Int {
        if (left <= 0) return -1
        val r = super.read()
        if (r >= 0) left--
        return r
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (left <= 0) return -1
        val n = super.read(b, off, minOf(len.toLong(), left).toInt())
        if (n > 0) left -= n
        return n
    }
}

private fun reasonFor(code: Int): String = when (code) {
    403 -> "Forbidden"
    404 -> "Not Found"
    405 -> "Method Not Allowed"
    416 -> "Range Not Satisfiable"
    500 -> "Internal Server Error"
    else -> "Error"
}

private fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun webAppError(code: Int, msg: String): WebResourceResponse {
    val html = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>" +
        "<body style=\"font-family:sans-serif;background:#191919;color:#ddd;padding:24px\"><h2>$code</h2><p>${esc(msg)}</p></body></html>"
    return WebResourceResponse(
        "text/html", "utf-8", code, reasonFor(code),
        mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
    )
}

/** A simple list of the files of a folder that has no index.html. */
private fun directoryListing(rootDir: File, dir: File): WebResourceResponse {
    fun hrefOf(f: File): String =
        "/" + f.relativeTo(rootDir).path.split(File.separatorChar).filter { it.isNotEmpty() }
            .joinToString("/") { Uri.encode(it) }
    val items = (dir.listFiles() ?: emptyArray())
        .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
    val sb = StringBuilder()
    sb.append("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
    sb.append("<title>").append(esc(dir.name)).append("</title></head>")
    sb.append("<body style=\"font-family:sans-serif;background:#191919;color:#ddd;padding:16px\">")
    sb.append("<h3>").append(esc(dir.name)).append("</h3><ul style=\"line-height:2;list-style:none;padding:0\">")
    if (dir.path != rootDir.path) {
        sb.append("<li><a style=\"color:#4CC2FF\" href=\"").append(esc(hrefOf(dir.parentFile ?: rootDir))).append("\">..</a></li>")
    }
    for (f in items) {
        sb.append("<li><a style=\"color:#4CC2FF\" href=\"").append(esc(hrefOf(f))).append("\">")
        sb.append(esc(f.name)).append(if (f.isDirectory) "/" else "").append("</a></li>")
    }
    sb.append("</ul></body></html>")
    return WebResourceResponse(
        "text/html", "utf-8", 200, "OK",
        mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(sb.toString().toByteArray(Charsets.UTF_8))
    )
}

private val MIME_OVERRIDES = mapOf(
    "html" to "text/html", "htm" to "text/html", "xhtml" to "application/xhtml+xml",
    "js" to "text/javascript", "mjs" to "text/javascript", "css" to "text/css",
    "json" to "application/json", "map" to "application/json", "webmanifest" to "application/manifest+json",
    "wasm" to "application/wasm", "svg" to "image/svg+xml", "xml" to "text/xml", "txt" to "text/plain",
    "ico" to "image/x-icon", "png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "gif" to "image/gif",
    "webp" to "image/webp", "avif" to "image/avif", "woff" to "font/woff", "woff2" to "font/woff2", "ttf" to "font/ttf",
    "otf" to "font/otf", "mp4" to "video/mp4", "webm" to "video/webm", "mp3" to "audio/mpeg", "ogg" to "audio/ogg",
    "wav" to "audio/wav", "m4a" to "audio/mp4"
)

private fun mimeOf(f: File): String {
    val ext = f.extension.lowercase(Locale.ROOT)
    return MIME_OVERRIDES[ext]
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        ?: "application/octet-stream"
}

private fun isTextMime(m: String): Boolean =
    m.startsWith("text/") || m == "application/json" || m == "application/javascript" ||
        m == "image/svg+xml" || m == "application/manifest+json" || m == "application/xhtml+xml"

// ── Adding an app ────────────────────────────────────────────

/** "localhost:3000" -> "http://localhost:3000", "192.168.0.5:8080" -> "http://192.168.0.5:8080", "site.com" -> "https://site.com". */
internal fun normalizeSiteUrl(input: String): String? {
    var s = input.trim()
    if (s.isEmpty() || s.contains(" ")) return null
    if (!s.contains("://")) {
        val hostPart = s.substringBefore('/').substringBefore(':').lowercase(Locale.ROOT)
        val local = hostPart == "localhost" || hostPart.endsWith(".local") || hostPart.endsWith(".lan") ||
            (hostPart.isNotEmpty() && hostPart.all { it.isDigit() || it == '.' })
        s = (if (local) "http://" else "https://") + s
    }
    val scheme = try { Uri.parse(s).scheme?.lowercase(Locale.ROOT) } catch (e: Exception) { null }
    if (scheme != "http" && scheme != "https") return null
    val host = try { Uri.parse(s).host } catch (e: Exception) { null }
    return if (host.isNullOrEmpty()) null else s
}

private fun MainActivity.askWebAppName(title: String, def: String, onOk: (String) -> Unit) {
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(4), dp(20), dp(4))
    }
    val name = EditText(this).apply {
        hint = "App name"
        setSingleLine(true)
        setText(def)
        setSelection(text.length)
    }.glassStyle()
    col.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    W11Dialog.Builder(this)
        .setTitle(title)
        .setView(col)
        .setPositiveButton("Add") { _, _ -> onOk(name.text.toString().trim().ifBlank { def }) }
        .setNegativeButton("Cancel", null)
        .show()
}

private fun MainActivity.pickPath(folder: Boolean, onPicked: (File) -> Unit) {
    webAppPickCallback = { paths ->
        val f = paths.firstOrNull()?.let { File(it) }
        if (f != null && (if (folder) f.isDirectory else f.isFile)) onPicked(f)
        else Toast.makeText(this, "Nothing was chosen", Toast.LENGTH_SHORT).show()
    }
    try {
        webAppPickLauncher.launch(
            if (folder) FilePicker.intent(
                this, foldersOnly = true, startDir = Environment.getExternalStorageDirectory(),
                title = "Choose the website folder"
            ) else FilePicker.intent(
                this, mimeTypes = listOf(".html", ".htm", ".xhtml"),
                startDir = Environment.getExternalStorageDirectory(), title = "Choose an HTML file"
            )
        )
    } catch (e: Exception) {
        webAppPickCallback = null
        AppLog.e("WebApps", "cannot open the picker", e)
        Toast.makeText(this, "Cannot open the file picker", Toast.LENGTH_SHORT).show()
    }
}

private fun MainActivity.addApp(app: WebApp, reopen: () -> Unit) {
    val list = WebAppStore.load(this).toMutableList()
    list.add(app)
    WebAppStore.save(this, list)
    Toast.makeText(this, "Added \"${app.name}\"", Toast.LENGTH_SHORT).show()
    reopen()
}

/** Dialog step 1: choose an HTML file; step 2: name it. [reopen] shows the Apps list again afterwards. */
internal fun MainActivity.addWebAppFromFile(reopen: () -> Unit) {
    pickPath(folder = false) { f ->
        val parent = f.parentFile
        if (parent == null) {
            Toast.makeText(this, "This file cannot be used", Toast.LENGTH_SHORT).show(); return@pickPath
        }
        val same = WebAppStore.load(this).firstOrNull {
            it.kind == WebApp.KIND_FILE && it.root == parent.absolutePath && it.entry == f.name
        }
        if (same != null) {
            Toast.makeText(this, "Already added: ${same.name}", Toast.LENGTH_SHORT).show(); reopen(); return@pickPath
        }
        askWebAppName("Add as app", f.nameWithoutExtension) { name ->
            addApp(WebApp(WebAppStore.newId(this), name, WebApp.KIND_FILE, parent.absolutePath, f.name, ""), reopen)
        }
    }
}

/** A folder with a local website (index.html, or the first .html file, is the start page). */
internal fun MainActivity.addWebAppFromFolder(reopen: () -> Unit) {
    pickPath(folder = true) { dir ->
        val same = WebAppStore.load(this).firstOrNull { it.kind == WebApp.KIND_FOLDER && it.root == dir.absolutePath }
        if (same != null) {
            Toast.makeText(this, "Already added: ${same.name}", Toast.LENGTH_SHORT).show(); reopen(); return@pickPath
        }
        val entry = listOf("index.html", "index.htm").firstOrNull { File(dir, it).isFile }
            ?: (dir.listFiles() ?: emptyArray())
                .filter { it.isFile && (it.extension.equals("html", true) || it.extension.equals("htm", true)) }
                .minByOrNull { it.name.lowercase(Locale.ROOT) }?.name
            ?: ""
        askWebAppName("Add folder as app", dir.name) { name ->
            addApp(WebApp(WebAppStore.newId(this), name, WebApp.KIND_FOLDER, dir.absolutePath, entry, ""), reopen)
        }
    }
}

/** A website that runs on this phone or the local network (localhost:3000, 192.168.0.5:8080 ...). */
internal fun MainActivity.addWebAppFromSite(reopen: () -> Unit, draftName: String = "", draftUrl: String = "") {
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(4), dp(20), dp(4))
    }
    val name = EditText(this).apply {
        hint = "Name (optional)"
        setSingleLine(true)
        setText(draftName)
    }.glassStyle()
    val link = EditText(this).apply {
        hint = "Address, e.g. localhost:3000"
        setSingleLine(true)
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        setText(draftUrl)
    }.glassStyle()
    col.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    col.addView(link, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(10)
    })
    W11Dialog.Builder(this)
        .setTitle("Add local website")
        .setView(col)
        .setPositiveButton("Add") { _, _ ->
            val nameText = name.text.toString().trim()
            val linkText = link.text.toString().trim()
            val url = normalizeSiteUrl(linkText)
            if (url == null) {
                Toast.makeText(this, "Enter a valid address", Toast.LENGTH_SHORT).show()
                addWebAppFromSite(reopen, nameText, linkText) // the dialog closed itself: open it again with what was typed
            } else {
                val host = try { Uri.parse(url).host } catch (e: Exception) { null } ?: url
                addApp(WebApp(WebAppStore.newId(this), nameText.ifBlank { host }, WebApp.KIND_URL, "", "", url), reopen)
            }
        }
        .setNegativeButton("Cancel", null)
        .show()
}
