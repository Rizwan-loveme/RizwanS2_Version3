package com.srizwan.win11

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.Executors

// Built-in browser: HomePage shown by every new tab, with bookmarks.
// A bookmark icon (favicon) is detected automatically from the bookmark's link.
// Tab plumbing (WebTab.home, switchTab, addNewTab, closeTab, back) lives in BrowserUi.kt; this file holds the page itself.

/** Sentinel address: "open this tab on the home page". Never loaded into a WebView. */
const val HOME_URL = "about:home"

// ── Tab helpers ──────────────────────────────────────────────

/** Shows the home page in [tab] (the tab's WebView stays alive underneath, hidden). */
internal fun MainActivity.showHomeInTab(tab: WebTab) {
    if (tab.home != null) return
    val hv = BrowserHomeView(this, tab)
    tab.home = hv
    hv.isClickable = true // touches on empty places must not reach a batch page kept underneath
    tab.title = "New Tab"
    tab.url = ""
    webContainer.addView(
        hv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    )
    val current = webTabs.getOrNull(currentTabIndex) === tab
    hv.visibility = if (current) View.VISIBLE else View.GONE
    tab.webView.visibility = View.GONE
    if (current) urlBar.setText("")
    updateTabTitles()
    updateNavButtons()
}

/** The tab starts showing a real page: the home page is removed and the WebView is shown. */
internal fun MainActivity.leaveHome(tab: WebTab) {
    val hv = tab.home ?: return
    tab.home = null
    tab.fromHome = true
    try { webContainer.removeView(hv) } catch (e: Exception) { }
    if (webTabs.getOrNull(currentTabIndex) === tab) tab.webView.visibility = View.VISIBLE
}

/**
 * Back button of the browser, as in Chrome: page history first, then the home page the tab came from, then the tab is closed
 * (the opener tab or the previous one is shown; the last tab turns into a home page). false = home page of the only tab.
 */
internal fun MainActivity.browserGoBack(): Boolean {
    if (closeReader()) return true // Back leaves reader mode first
    val tab = webTabs.getOrNull(currentTabIndex) ?: return false
    return try {
        when {
            !tab.isHome && tab.webView.canGoBack() -> { tab.webView.goBackFromMemory(); true } // page from memory / cache (BrowserPageMemory.kt)
            !tab.isHome && tab.fromHome -> { showHomeInTab(tab); true }
            !tab.isHome || webTabs.size > 1 -> closeTab(currentTabIndex, preferPrevious = true)
            else -> false
        }
    } catch (e: Exception) { false }
}

// ── Bookmarks ────────────────────────────────────────────────

internal data class Bookmark(val title: String, val url: String)

internal object BookmarkStore {
    private const val PREFS = "browser_home"
    private const val KEY = "bookmarks"
    private val listeners = mutableListOf<() -> Unit>()

    fun load(ctx: Context): MutableList<Bookmark> {
        val out = mutableListOf<Bookmark>()
        try {
            val raw = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return out
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val u = o.optString("url")
                if (u.isNotEmpty()) out.add(Bookmark(o.optString("title"), u))
            }
        } catch (e: Exception) { }
        return out
    }

    fun save(ctx: Context, list: List<Bookmark>) {
        try {
            val arr = JSONArray()
            list.forEach { arr.put(JSONObject().put("title", it.title).put("url", it.url)) }
            ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, arr.toString()).apply()
        } catch (e: Exception) { }
        listeners.toList().forEach { it() }
    }

    fun addListener(l: () -> Unit) { if (!listeners.contains(l)) listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
}

/** "youtube.com" -> "https://youtube.com". null when it does not look like an address. */
internal fun normalizeBookmarkUrl(input: String): String? {
    var s = input.trim()
    if (s.isEmpty() || s.contains(" ")) return null
    if (!s.contains("://") && !s.startsWith("about:")) s = "https://$s"
    val host = try { Uri.parse(s).host } catch (e: Exception) { null } ?: return null
    if (!host.contains(".") && host != "localhost") return null
    return s
}

internal fun bookmarkHost(url: String): String =
    (try { Uri.parse(url).host } catch (e: Exception) { null } ?: url).removePrefix("www.")

// ── Favicon (icon detected from the link) ────────────────────

internal object FaviconLoader {
    private const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    private val mem = LruCache<String, Bitmap>(96)
    private val failed: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    /** Calls [cb] on the main thread: the bitmap, or null when no icon could be found (the tile keeps its letter). */
    fun load(ctx: Context, url: String, cb: (Bitmap?) -> Unit) {
        val host = try { Uri.parse(url).host?.lowercase() } catch (e: Exception) { null }
        if (host.isNullOrEmpty()) { cb(null); return }
        mem.get(host)?.let { cb(it); return }
        if (failed.contains(host)) { cb(null); return }
        val appCtx = ctx.applicationContext
        pool.execute {
            var bmp: Bitmap? = null
            try {
                bmp = fromDisk(appCtx, host) ?: fromNetwork(url, host)?.also { toDisk(appCtx, host, it) }
            } catch (e: Throwable) { }
            if (bmp != null) mem.put(host, bmp) else failed.add(host)
            main.post { cb(bmp) }
        }
    }

    /** true when the icon is mostly dark (it would vanish on a dark tile). */
    fun isDarkIcon(b: Bitmap): Boolean {
        return try {
            val s = Bitmap.createScaledBitmap(b, 8, 8, true)
            var sum = 0.0
            var weight = 0.0
            for (y in 0 until 8) for (x in 0 until 8) {
                val p = s.getPixel(x, y)
                val a = Color.alpha(p) / 255.0
                if (a < 0.1) continue
                sum += (0.299 * Color.red(p) + 0.587 * Color.green(p) + 0.114 * Color.blue(p)) / 255.0 * a
                weight += a
            }
            weight > 0 && sum / weight < 0.35
        } catch (e: Exception) { false }
    }

    private fun cacheFile(ctx: Context, host: String): File {
        val dir = File(ctx.cacheDir, "favicons")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, host.replace(Regex("[^a-z0-9.]"), "_") + ".png")
    }

    private fun fromDisk(ctx: Context, host: String): Bitmap? {
        val f = cacheFile(ctx, host)
        if (!f.exists() || f.length() == 0L) return null
        return try { BitmapFactory.decodeFile(f.absolutePath) } catch (e: Exception) { null }
    }

    private fun toDisk(ctx: Context, host: String, bmp: Bitmap) {
        try {
            FileOutputStream(cacheFile(ctx, host)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: Exception) { }
    }

    private fun fromNetwork(pageUrl: String, host: String): Bitmap? {
        for (u in candidates(pageUrl, host)) {
            val got = httpGet(u, 1_500_000) ?: continue
            val b = decode(got.first) ?: continue
            return b
        }
        return null
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val b = try { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) } catch (e: Throwable) { null } ?: return null
        if (b.width < 16 || b.height < 16) return null
        return if (maxOf(b.width, b.height) > 192) Bitmap.createScaledBitmap(b, 128, 128, true) else b
    }

    private class Cand(val url: String, val score: Int)

    /** Icon addresses to try, best first: icons the page declares (apple-touch-icon / biggest), /favicon.ico, then a public favicon service. */
    private fun candidates(pageUrl: String, host: String): List<String> {
        val out = ArrayList<String>()
        try {
            val page = httpGet(pageUrl, 150_000)
            if (page != null) {
                val html = String(page.first, Charsets.ISO_8859_1)
                val base = URL(page.second)
                val found = ArrayList<Cand>()
                for (m in Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html)) {
                    val tag = m.value
                    val rel = attr(tag, "rel")?.lowercase() ?: continue
                    if (!rel.contains("icon") || rel.contains("mask-icon")) continue
                    val href = attr(tag, "href")?.replace("&amp;", "&")?.trim() ?: continue
                    if (href.isEmpty() || href.startsWith("data:")) continue
                    if (href.substringBefore('?').lowercase().endsWith(".svg")) continue
                    if (attr(tag, "type")?.lowercase()?.contains("svg") == true) continue
                    val size = Regex("(\\d+)\\s*x\\s*\\d+", RegexOption.IGNORE_CASE)
                        .find(attr(tag, "sizes") ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val abs = try { URL(base, href).toString() } catch (e: Exception) { continue }
                    found.add(Cand(abs, (if (rel.contains("apple-touch")) 10000 else 0) + size))
                }
                found.sortByDescending { it.score }
                found.map { it.url }.distinct().take(3).forEach { out.add(it) }
            }
        } catch (e: Exception) { }
        out.add("https://$host/favicon.ico")
        out.add("https://t3.gstatic.com/faviconV2?client=SOCIAL&type=FAVICON&size=128&url=" + Uri.encode("https://$host"))
        return out
    }

    private fun attr(tag: String, name: String): String? {
        val m = Regex("\\b" + name + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(tag) ?: return null
        return m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }
    }

    /** Small GET with manual redirects (http -> https too). Returns the bytes and the final address. */
    private fun httpGet(start: String, limit: Int): Pair<ByteArray, String>? {
        var cur = start
        for (i in 0 until 6) {
            if (!cur.startsWith("http://") && !cur.startsWith("https://")) return null
            val c = URL(cur).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 6000
                c.readTimeout = 6000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", UA)
                c.setRequestProperty("Accept", "*/*")
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: return null
                    cur = URL(URL(cur), loc).toString()
                    continue
                }
                if (code !in 200..299) return null
                val out = ByteArrayOutputStream()
                c.inputStream.use { ins ->
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        total += n
                        if (total >= limit) break
                    }
                }
                return Pair(out.toByteArray(), cur)
            } finally {
                try { c.disconnect() } catch (e: Exception) { }
            }
        }
        return null
    }
}

// ── The page ─────────────────────────────────────────────────

/** Limits the content to a comfortable reading width (tablets / wide windows) and centres it. */
private class CappedColumn(private val act: MainActivity) : LinearLayout(act) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.getSize(widthMeasureSpec)
        val cap = act.dp(640)
        val spec = if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && size > cap)
            MeasureSpec.makeMeasureSpec(cap, MeasureSpec.EXACTLY) else widthMeasureSpec
        super.onMeasure(spec, heightMeasureSpec)
    }
}

/** Tiles in rows; the number of columns follows the width. */
private class HomeGrid(private val act: MainActivity) : ViewGroup(act) {
    private val tw = act.dp(96)
    private val th = act.dp(100)
    private var cols = 1

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        cols = maxOf(1, w / tw)
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(tw, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(th, MeasureSpec.EXACTLY)
            )
        }
        val rows = (childCount + cols - 1) / cols
        setMeasuredDimension(w, rows * th)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val n = childCount
        val used = minOf(cols, maxOf(n, 1)) * tw
        val left0 = ((r - l) - used) / 2
        for (i in 0 until n) {
            val x = left0 + (i % cols) * tw
            val y = (i / cols) * th
            getChildAt(i).layout(x, y, x + tw, y + th)
        }
    }
}

internal class BrowserHomeView(private val act: MainActivity, private val tab: WebTab) : FrameLayout(act) {
    private val accent = Color.parseColor("#4CC2FF")
    private val grid = HomeGrid(act)
    private val emptyHint = TextView(act)
    private val search = EditText(act)
    private val listener: () -> Unit = { refresh() }
    private val letterColors = intArrayOf(
        Color.parseColor("#4CC2FF"), Color.parseColor("#FF8A65"), Color.parseColor("#81C784"),
        Color.parseColor("#BA68C8"), Color.parseColor("#FFD54F"), Color.parseColor("#F06292")
    )

    init {
        setBackgroundColor(Color.parseColor("#191919"))
        isClickable = true // swallows touches so they never reach the hidden WebView below

        val scroll = ScrollView(act).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        val column = CappedColumn(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(act.dp(16), act.dp(44), act.dp(16), act.dp(32))
        }

        // search pill
        val pill = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, act.dp(46))
            background = GradientDrawable().apply {
                cornerRadius = act.dp(23).toFloat()
                setColor(Color.parseColor("#262626"))
                setStroke(1, Color.parseColor("#3A3A3A"))
            }
            setPadding(act.dp(16), 0, act.dp(8), 0)
        }
        pill.addView(VectorIconView(act, VectorIconView.SEARCH).apply {
            setIconColor(Color.parseColor("#9D9D9D"))
            layoutParams = LinearLayout.LayoutParams(act.dp(18), act.dp(18))
        })
        search.apply {
            hint = "Search Google or enter address"
            setHintTextColor(Color.parseColor("#8A8A8A"))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = null
            setPadding(act.dp(10), 0, act.dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ ->
                val q = text.toString().trim()
                if (q.isNotEmpty()) {
                    hideKeyboard()
                    act.loadInTab(tab, q)
                }
                true
            }
        }
        pill.addView(search)
        column.addView(pill)

        column.addView(View(act), LinearLayout.LayoutParams(1, act.dp(30)))
        column.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        emptyHint.apply {
            text = "No bookmarks yet. Tap + to add your favourite sites."
            textSize = 13f
            setTextColor(Color.parseColor("#8A8A8A"))
            gravity = Gravity.CENTER
            setPadding(0, act.dp(8), 0, 0)
        }
        column.addView(emptyHint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        scroll.addView(
            column,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        )
        addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        BookmarkStore.addListener(listener)
        refresh()
    }

    override fun onDetachedFromWindow() {
        BookmarkStore.removeListener(listener)
        super.onDetachedFromWindow()
    }

    private fun hideKeyboard() {
        try {
            search.clearFocus()
            (act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken, 0)
        } catch (e: Exception) { }
    }

    fun refresh() {
        val list = BookmarkStore.load(act)
        grid.removeAllViews()
        list.forEach { grid.addView(makeTile(it)) }
        grid.addView(makeAddTile())
        emptyHint.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun box(color: String, strokeColor: String? = null): GradientDrawable = GradientDrawable().apply {
        cornerRadius = act.dp(16).toFloat()
        setColor(Color.parseColor(color))
        if (strokeColor != null) setStroke(act.dp(1), Color.parseColor(strokeColor))
    }

    private fun tile(iconBox: FrameLayout, label: String): LinearLayout {
        val t = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(act.dp(4), act.dp(6), act.dp(4), 0)
            background = act.rippleBg(12)
            isClickable = true
        }
        t.addView(iconBox, LinearLayout.LayoutParams(act.dp(56), act.dp(56)))
        t.addView(TextView(act).apply {
            text = label
            textSize = 12f
            setTextColor(Color.parseColor("#D0D0D0"))
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(act.dp(2), act.dp(6), act.dp(2), 0)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return t
    }

    private fun makeTile(b: Bookmark): View {
        val host = bookmarkHost(b.url)
        val name = b.title.ifBlank { host }
        val iconBox = FrameLayout(act).apply { background = box("#2B2B2B") }
        val letter = TextView(act).apply {
            text = host.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(letterColors[Math.abs(host.hashCode()) % letterColors.size])
        }
        val image = ImageView(act).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        iconBox.addView(letter, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        iconBox.addView(image, FrameLayout.LayoutParams(act.dp(32), act.dp(32), Gravity.CENTER))

        FaviconLoader.load(act, b.url) { bmp ->
            if (bmp != null) {
                image.setImageBitmap(bmp)
                image.visibility = View.VISIBLE
                letter.visibility = View.GONE
                if (FaviconLoader.isDarkIcon(bmp)) iconBox.background = box("#E6E6E6")
            }
        }

        return tile(iconBox, name).apply {
            setOnClickListener { act.loadInTab(tab, b.url) }
            setOnLongClickListener { showMenu(b); true }
        }
    }

    private fun makeAddTile(): View {
        val iconBox = FrameLayout(act).apply { background = box("#222222", "#3A3A3A") }
        iconBox.addView(TextView(act).apply {
            text = "+"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(accent)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return tile(iconBox, "Add").apply {
            contentDescription = "Add bookmark"
            setOnClickListener { showBookmarkDialog(null, "", "") }
        }
    }

    private fun showMenu(b: Bookmark) {
        W11Dialog.Builder(act)
            .setTitle(b.title.ifBlank { bookmarkHost(b.url) })
            .setItems(arrayOf("Open in new tab", "Edit", "Delete")) { _, which ->
                when (which) {
                    0 -> act.addNewTab(b.url, switch = true)
                    1 -> showBookmarkDialog(b, b.title, b.url)
                    2 -> W11Dialog.confirm(act, "Delete bookmark", "Delete \"${b.title.ifBlank { bookmarkHost(b.url) }}\"?", "Delete") {
                        val list = BookmarkStore.load(act)
                        list.removeAll { it.url == b.url }
                        BookmarkStore.save(act, list)
                    }
                }
            }
            .show()
    }

    /** Add (existing == null) or edit a bookmark. The icon is found from the address, so only a name and a link are asked. */
    private fun showBookmarkDialog(existing: Bookmark?, draftName: String, draftUrl: String) {
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(20), act.dp(4), act.dp(20), act.dp(4))
        }
        val name = EditText(act).apply {
            hint = "Name (optional)"
            setSingleLine(true)
            setText(draftName)
        }.glassStyle()
        val link = EditText(act).apply {
            hint = "Address, e.g. youtube.com"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(draftUrl)
        }.glassStyle()
        col.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(link, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = act.dp(10)
        })
        W11Dialog.Builder(act)
            .setTitle(if (existing == null) "Add bookmark" else "Edit bookmark")
            .setView(col)
            .setPositiveButton("Save") { _, _ ->
                val nameText = name.text.toString().trim()
                val linkText = link.text.toString().trim()
                val url = normalizeBookmarkUrl(linkText)
                if (url == null) {
                    Toast.makeText(act, "Enter a valid address", Toast.LENGTH_SHORT).show()
                    showBookmarkDialog(existing, nameText, linkText) // the dialog closed itself: open it again with what was typed
                } else {
                    val list = BookmarkStore.load(act)
                    val title = nameText.ifBlank { bookmarkHost(url) }
                    val oldUrl = existing?.url
                    list.removeAll { it.url == url && it.url != oldUrl } // no duplicate addresses
                    val idx = if (oldUrl != null) list.indexOfFirst { it.url == oldUrl } else -1
                    if (idx >= 0) list[idx] = Bookmark(title, url) else list.add(Bookmark(title, url))
                    BookmarkStore.save(act, list)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
