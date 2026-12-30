package com.srizwan.win11

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.srizwan.chooser.share.Share
import org.json.JSONObject

// =====================================================================
// LINK / IMAGE LONG-PRESS MENU  (the browser's "link popup" / context menu)
// =====================================================================
//
// What it is called: the long-press context menu of a link (WebView: HitTestResult SRC_ANCHOR_TYPE / IMAGE_TYPE).
//
// Why the old one came up on a light touch: it was started by the system long-press (about 0.5 s) and by a 600 ms image timer that did not
// care about a small finger drift. Now the whole thing is decided in the page (LINK_MENU_JS):
//   - the finger must stay down for the HOLD TIME (default 700 ms, changeable in "More") and must not move more than 10 px (no scroll, no swipe),
//   - one finger only,
//   - the native long-press is swallowed (BrowserUi.kt setOnLongClickListener) so nothing else pops up before ours,
//   - a tap right after the popup is ignored, so the link is not opened by lifting the finger.
// "Off for this element" stores  host | css-path  of the pressed element; for that element (same site, same path) nothing is shown again.
// "More" -> hold time, and "Turn all back on" for the elements that were switched off.

// ── settings ─────────────────────────────────────────────────────────────

object LinkMenuPrefs {
    private const val FILE = "browser_linkmenu"
    const val DEFAULT_DELAY = 700

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun delay(c: Context): Int = sp(c).getInt("delay", DEFAULT_DELAY).coerceIn(400, 2000)
    fun setDelay(c: Context, ms: Int) { sp(c).edit().putInt("delay", ms.coerceIn(400, 2000)).apply() }

    private fun offSet(c: Context): Set<String> = HashSet(sp(c).getStringSet("off", emptySet()) ?: emptySet())
    fun offCount(c: Context): Int = offSet(c).size
    fun isOff(c: Context, host: String, key: String): Boolean = offSet(c).contains("$host|$key")
    fun addOff(c: Context, host: String, key: String) {
        val n = offSet(c).toMutableSet(); n.add("$host|$key")
        sp(c).edit().putStringSet("off", n).apply()
    }
    fun clearOff(c: Context) { sp(c).edit().remove("off").apply() }
}

internal class LinkInfo(
    val href: String, val src: String, val text: String, val host: String, val key: String, val title: String
) {
    companion object {
        fun parse(json: String): LinkInfo {
            val o = JSONObject(json)
            return LinkInfo(
                o.optString("href"), o.optString("src"), o.optString("text"),
                o.optString("host"), o.optString("key"), o.optString("title")
            )
        }
    }
}

// ── page side ────────────────────────────────────────────────────────────

/** Added once per tab (BrowserUi.kt) as "AndroidLinkMenu"; the page script below calls it. */
internal class LinkMenuBridge(private val act: MainActivity, private val webView: WebView) {
    @JavascriptInterface fun delay(): Int = LinkMenuPrefs.delay(act)
    @JavascriptInterface fun isOff(host: String, key: String): Boolean = LinkMenuPrefs.isOff(act, host, key)
    @JavascriptInterface fun show(json: String) {
        act.runOnUiThread {
            try { act.showLinkPopup(LinkInfo.parse(json), webView) }
            catch (e: Exception) { AppLog.e("LinkMenu", "popup failed", e) }
        }
    }
}

private val LINK_MENU_JS = """
(function() {
  var B = window.AndroidLinkMenu;
  if (!B || window.__w11lm) return;
  window.__w11lm = true;
  var timer = null, sx = 0, sy = 0, shownAt = 0, SLOP = 10;
  function cancel() { if (timer) { clearTimeout(timer); timer = null; } }
  function pickEl(t) {
    if (!t || !t.closest) return null;
    return t.closest('a[href]') || (t.tagName === 'IMG' ? t : t.closest('img'));
  }
  function part(n) {
    var s = n.tagName.toLowerCase();
    if (n.id && /^[A-Za-z][A-Za-z0-9_-]*${'$'}/.test(n.id)) return s + '#' + n.id;
    var c = (n.getAttribute('class') || '').split(/\s+/).filter(function(x) { return /^[A-Za-z_-][A-Za-z0-9_-]*${'$'}/.test(x); }).slice(0, 2);
    return c.length ? s + '.' + c.join('.') : s;
  }
  function keyOf(el) {
    var p = [], n = el, i = 0;
    while (n && n.nodeType === 1 && n !== document.body && n !== document.documentElement && i < 5) { p.unshift(part(n)); n = n.parentElement; i++; }
    return p.join(' > ');
  }
  document.addEventListener('touchstart', function(e) {
    cancel();
    if (e.touches.length !== 1) return;
    var el = pickEl(e.target);
    if (!el) return;
    try {
      var host = location.hostname, key = keyOf(el);
      if (B.isOff(host, key)) return;
      var a = e.target.closest('a[href]');
      var im = e.target.tagName === 'IMG' ? e.target : e.target.closest('img');
      var href = a ? (typeof a.href === 'string' ? a.href : (a.getAttribute('href') || '')) : '';
      if (href.indexOf('javascript:') === 0) href = '';
      var src = im ? (im.currentSrc || im.src || '') : '';
      if (!href && !src) return;
      var text = a ? (a.innerText || a.textContent || a.getAttribute('title') || '') : (im.alt || '');
      var info = JSON.stringify({ href: href, src: src, text: text.trim().slice(0, 300), host: host, key: key, title: document.title || '' });
      var p = e.touches[0]; sx = p.clientX; sy = p.clientY;
      timer = setTimeout(function() { timer = null; shownAt = Date.now(); B.show(info); }, B.delay());
    } catch (err) { }
  }, { capture: true, passive: true });
  document.addEventListener('touchmove', function(e) {
    if (!timer) return;
    var p = e.touches[0];
    if (Math.abs(p.clientX - sx) > SLOP || Math.abs(p.clientY - sy) > SLOP) cancel();
  }, { capture: true, passive: true });
  document.addEventListener('touchend', cancel, { capture: true, passive: true });
  document.addEventListener('touchcancel', cancel, { capture: true, passive: true });
  window.addEventListener('scroll', cancel, { capture: true, passive: true });
  document.addEventListener('contextmenu', function(e) {
    var el = pickEl(e.target);
    if (!el) return;
    try { if (!B.isOff(location.hostname, keyOf(el))) e.preventDefault(); } catch (x) { }
  }, true);
  document.addEventListener('click', function(e) {
    if (Date.now() - shownAt < 900) { e.preventDefault(); e.stopPropagation(); }
  }, true);
})();
"""

/** Runs the page script (called from onPageFinished, replaces the old image-only long-press script). */
internal fun MainActivity.installLinkMenu(webView: WebView) {
    webView.evaluateJavascript(LINK_MENU_JS, null)
}

/** The system long-press on a link / image is swallowed: only the delayed popup of the page script may show something. */
internal fun linkMenuConsumesNative(type: Int): Boolean =
    type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
        type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
        type == WebView.HitTestResult.IMAGE_TYPE

// ── popup ────────────────────────────────────────────────────────────────

private const val CARD = "#F01E2230"
private const val TEXT_DIM = "#B8C0CC"
private const val DIVIDER = "#22FFFFFF"

private fun Context.dpi(v: Int): Int = (v * resources.displayMetrics.density).toInt()

private fun pressBg(): StateListDrawable = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(Color.parseColor("#26FFFFFF")))
    addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
}

internal fun MainActivity.showLinkPopup(info: LinkInfo, webView: WebView) {
    if (isFinishing || isDestroyed) return
    val url = info.href.ifEmpty { info.src }
    if (url.isEmpty()) return
    val hasLink = info.href.isNotEmpty()
    val web = url.startsWith("http://", true) || url.startsWith("https://", true)

    val dlg = Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
    fun closing(block: () -> Unit): () -> Unit = { dlg.dismiss(); try { block() } catch (e: Exception) { AppLog.e("LinkMenu", "action failed", e) } }

    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dpi(20).toFloat(); setColor(Color.parseColor(CARD)); setStroke(dpi(1), Color.parseColor("#40FFFFFF"))
        }
        setPadding(0, dpi(6), 0, dpi(6))
    }

    // header: link icon, address (+ text), edit
    val header = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(14), dpi(10), dpi(8), dpi(10))
    }
    header.addView(circleIcon(R.drawable.ic_lp_link, 40, 20, "#334CC2FF", W11.ACCENT))
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dpi(12); rightMargin = dpi(6) }
    }
    if (info.text.isNotBlank()) col.addView(TextView(this).apply {
        text = info.text.lines().first().trim(); setTextColor(Color.WHITE); textSize = 14f; typeface = Typeface.DEFAULT_BOLD
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
    })
    col.addView(TextView(this).apply {
        text = url; setTextColor(Color.parseColor(TEXT_DIM)); textSize = 12f; maxLines = 2; ellipsize = TextUtils.TruncateAt.MIDDLE
    })
    header.addView(col)
    header.addView(circleIcon(R.drawable.ic_lp_edit, 40, 18, "#1FFFFFFF", Color.WHITE).apply {
        isClickable = true; background = circleBg("#1FFFFFFF")
        setOnClickListener { closing { showFreeCopy(url, info.text) }() }
    })
    card.addView(header)
    card.addView(divider())

    // quick row
    val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(6), dpi(12), dpi(6), dpi(12)) }
    quick.addView(tile(R.drawable.ic_lp_edit, "Free copy", "#33FFB74D", "#FFB74D", closing { showFreeCopy(url, info.text) }))
    quick.addView(tile(R.drawable.ic_lp_tab, "New tab", "#334CC2FF", "#4CC2FF", closing { addNewTab(url, switch = true) }))
    quick.addView(tile(R.drawable.ic_lp_copy, "Copy link", "#3369F0AE", "#69F0AE", closing { copyText(url) }))
    quick.addView(tile(R.drawable.ic_lp_share, "Share", "#33B388FF", "#B388FF", closing { Share.text(this, url, info.title.ifBlank { null }) }))
    card.addView(quick)
    card.addView(divider())

    // list
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (info.src.isNotEmpty()) list.addView(row(R.drawable.ic_w_download, "Save image", Color.WHITE, closing { saveImageWithName(info.src, webView) }))
    // Grab images (Page Grabber, images only): this page, the page behind the link, or the whole site
    val pageUrl = try { webView.url.orEmpty() } catch (e: Exception) { "" }
    val pageWeb = pageUrl.startsWith("http://", true) || pageUrl.startsWith("https://", true)
    val grabUa = try { webView.settings.userAgentString } catch (e: Exception) { "" }
    if (pageWeb) list.addView(row(R.drawable.ic_lp_image, "Grab images: this page", Color.WHITE, closing {
        showPageGrabber(pageUrl, pageUrl, grabUa, imagesOnly = true)
    }))
    if (hasLink && web && info.href != pageUrl) list.addView(row(R.drawable.ic_lp_image, "Grab images: this link", Color.WHITE, closing {
        showPageGrabber(info.href, pageUrl.ifEmpty { info.href }, grabUa, imagesOnly = true)
    }))
    if (pageWeb) list.addView(row(R.drawable.ic_lp_gallery, "Grab images: whole site", Color.WHITE, closing {
        showPageGrabber(pageUrl, pageUrl, grabUa, imagesOnly = true, wholeSite = true)
    }))
    if (hasLink && info.text.isNotBlank()) list.addView(row(R.drawable.ic_lp_text, "Copy link text", Color.WHITE, closing {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Link text", info.text.trim()))
        Toast.makeText(this, "Text copied", Toast.LENGTH_SHORT).show()
    }))
    list.addView(row(R.drawable.ic_lp_open, "Open in background", Color.WHITE, closing {
        addNewTab(url, switch = false)
        Toast.makeText(this, "Opened in background", Toast.LENGTH_SHORT).show()
    }))
    if (web) list.addView(row(R.drawable.ic_lp_eye, "Preview", Color.WHITE, closing { showLinkPreview(url) }))
    if (hasLink) list.addView(row(R.drawable.ic_w_download, "Download link", Color.WHITE, closing {
        when {
            info.href.startsWith("blob:") -> downloadBlobUrl(info.href, webView)
            info.href.startsWith("data:") -> downloadDataUrl(info.href)
            else -> downloadWithManager(info.href, "", "", "", -1L, webView)
        }
    }))
    if (isSealUrl(url)) list.addView(row(R.drawable.ic_w_download, "Download with $SEAL_NAME", Color.WHITE, closing { openSealWithUrl(url) }))
    if (info.key.isNotEmpty()) list.addView(row(R.drawable.ic_lp_block, "Off for this element", Color.parseColor("#FF8A80"), closing {
        LinkMenuPrefs.addOff(this, info.host, info.key)
        Toast.makeText(this, "Menu is off for this element. Turn it back on: any menu > More", Toast.LENGTH_LONG).show()
    }))
    list.addView(row(R.drawable.ic_w_settings, "More", Color.WHITE, closing { showLinkMenuSettings() }))
    card.addView(list)

    dlg.setContentView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(card) })
    dlg.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setDimAmount(0.35f)
        val w = minOf((resources.displayMetrics.widthPixels * 0.9f).toInt(), dpi(380))
        setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.CENTER)
    }
    dlg.show()
}

private fun Context.circleBg(color: String) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor(color)) }

private fun Context.circleIcon(res: Int, sizeDp: Int, iconDp: Int, bg: String, tint: Int): ImageView = ImageView(this).apply {
    layoutParams = LinearLayout.LayoutParams(dpi(sizeDp), dpi(sizeDp))
    background = circleBg(bg)
    scaleType = ImageView.ScaleType.CENTER
    setImageDrawable(Ico.drawable(this@circleIcon, res, iconDp, tint))
}

private fun Context.divider() = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1))
    setBackgroundColor(Color.parseColor(DIVIDER))
}

private fun Context.tile(res: Int, label: String, bg: String, tint: String, onClick: () -> Unit): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    isClickable = true
    addView(circleIcon(res, 48, 22, bg, Color.parseColor(tint)))
    addView(TextView(context).apply {
        text = label; setTextColor(Color.WHITE); textSize = 12f; gravity = Gravity.CENTER; maxLines = 1
        setPadding(0, dpi(6), 0, 0)
    })
    setOnClickListener { onClick() }
}

private fun Context.row(res: Int, label: String, tint: Int, onClick: () -> Unit): TextView = TextView(this).apply {
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    text = label; setTextColor(tint); textSize = 15f
    gravity = Gravity.CENTER_VERTICAL; minHeight = dpi(48)
    setPadding(dpi(18), 0, dpi(18), 0)
    iconStart(res, 20, tint, 16)
    background = pressBg()
    isClickable = true
    setOnClickListener { onClick() }
}

// ── free copy, preview, settings ─────────────────────────────────────────

/** Link address (and its text) in an editable box: select any part and copy it; "Copy" copies the selection, or everything when nothing is selected. */
internal fun MainActivity.showFreeCopy(url: String, text: String) {
    val et = EditText(this).glassStyle()
    et.setText(if (text.isBlank()) url else url + "\n\n" + text.trim())
    et.setSelection(0, 0)
    et.minLines = 3; et.maxLines = 8; et.gravity = Gravity.TOP or Gravity.START
    W11Dialog.Builder(this).setTitle("Free copy").setView(et)
        .setPositiveButton("Copy") { _, _ ->
            val all = et.text.toString()
            val a = minOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
            val b = maxOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
            val out = if (b > a) all.substring(a, b) else all
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Copied", out))
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        }
        .setNegativeButton("Close", null).show()
}

/** A small floating page for a link, opened inside the app. Closes with the X; "Open in tab" moves it to a real tab. */
internal fun MainActivity.showLinkPreview(url: String) {
    if (isFinishing || isDestroyed) return
    val d = Dialog(this)
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val wv = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        setBackgroundColor(Color.WHITE)
        // links inside the preview stay inside the preview
        webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                try { d.dismiss() } catch (e: Exception) { }
                view.post {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.destroy()
                }
                return true
            }
        }
    }
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { cornerRadius = dpi(18).toFloat(); setColor(Color.parseColor(CARD)) }
        setPadding(dpi(2), dpi(2), dpi(2), dpi(2))
    }
    val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(14), dpi(6), dpi(6), dpi(6)) }
    bar.addView(TextView(this).apply {
        text = url; setTextColor(Color.parseColor(TEXT_DIM)); textSize = 12f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    bar.addView(TextView(this).apply {
        text = "Open in tab"; setTextColor(W11.ACCENT); textSize = 13f; setPadding(dpi(10), dpi(8), dpi(10), dpi(8)); isClickable = true
        setOnClickListener { d.dismiss(); addNewTab(wv.url ?: url, switch = true) }
    })
    bar.addView(circleIcon(R.drawable.ic_lp_close, 36, 18, "#1FFFFFFF", Color.WHITE).apply {
        isClickable = true; setOnClickListener { d.dismiss() }
    })
    card.addView(bar)
    card.addView(wv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    d.setContentView(FrameLayout(this).apply { addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) })
    d.setOnDismissListener {
        try { wv.stopLoading(); (wv.parent as? ViewGroup)?.removeView(wv); wv.destroy() } catch (e: Exception) { }
    }
    d.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setDimAmount(0.45f)
        setLayout((resources.displayMetrics.widthPixels * 0.94f).toInt(), (resources.displayMetrics.heightPixels * 0.74f).toInt())
        setGravity(Gravity.CENTER)
    }
    d.show()
    wv.loadUrl(url)
}

/** "More": hold time and the list of elements that were switched off. */
internal fun MainActivity.showLinkMenuSettings() {
    val ms = LinkMenuPrefs.delay(this)
    val off = LinkMenuPrefs.offCount(this)
    val items = arrayOf(
        "Hold time: $ms ms",
        if (off > 0) "Turn all back on ($off elements are off)" else "No element is turned off"
    )
    W11Dialog.Builder(this).setTitle("Link menu").setItems(items) { _, which ->
        when (which) {
            0 -> showHoldTimeChoice()
            1 -> if (off > 0) W11Dialog.confirm(this, "Turn all back on?", "The link menu will show again for $off element(s) you turned off.", "Turn on") {
                LinkMenuPrefs.clearOff(this)
                Toast.makeText(this, "Done", Toast.LENGTH_SHORT).show()
            }
        }
    }.setNegativeButton("Close", null).show()
}

private fun MainActivity.showHoldTimeChoice() {
    val values = intArrayOf(500, 700, 1000, 1400)
    val labels = arrayOf("Fast - 500 ms", "Normal - 700 ms", "Slow - 1000 ms", "Very slow - 1400 ms")
    val current = values.indexOfFirst { it == LinkMenuPrefs.delay(this) }
    W11Dialog.Builder(this).setTitle("Hold time").setSingleChoiceItems(labels, current) { d, which ->
        LinkMenuPrefs.setDelay(this, values[which])
        Toast.makeText(this, "Hold time: ${values[which]} ms", Toast.LENGTH_SHORT).show()
        d.dismiss()
    }.setNegativeButton("Cancel", null).show()
}


// ── Save image: the normal "Download File" dialog ─────────────────────────

/**
 * "Save image" opens the same "Download File" dialog as every other download (save folder, editable name, batch numbering,
 * and the "File already exists" Rename / Overwrite step). The name suggested is the image's own name from the address, or
 * image_<time>.<ext>. data: and blob: images have no file name of their own and keep the old direct save.
 */
internal fun MainActivity.saveImageWithName(src: String, webView: WebView) {
    if (src.startsWith("data:") || src.startsWith("blob:")) { downloadImage(src, webView); return }

    val ext = src.substringBefore('#').substringBefore('?').substringAfterLast('.', "").lowercase()
        .takeIf { it.length in 2..5 && it.all { c -> c.isLetterOrDigit() } } ?: "jpg"
    val own = try { Uri.decode(Uri.parse(src).lastPathSegment.orEmpty()) } catch (e: Exception) { "" }
    val ownOk = own.isNotBlank() && own.substringAfterLast('.', "").let { it.length in 2..5 && it.all { c -> c.isLetterOrDigit() } }
    val suggested = sanitizeFileName(if (ownOk) own else "image_${System.currentTimeMillis()}.$ext")

    showDownloadDialog("Unknown size", suggested) { fileName ->
        val cookies = CookieManager.getInstance().getCookie(src) ?: ""
        val ua = try { webView.settings.userAgentString } catch (e: Exception) { "" }
        val referer = try { webView.url ?: "" } catch (e: Exception) { "" }
        enqueueDownload(src, fileName, "", cookies, ua, referer)
    }
}
