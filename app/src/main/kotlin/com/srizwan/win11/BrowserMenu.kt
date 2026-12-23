package com.srizwan.win11

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Collections

// Browser option menu (glass popup), reader mode (+ save as .txt) and long-press tab dragging.

private const val ICON_MORE = "M12,3a2,2 0,1 0,0.01 0zM12,10a2,2 0,1 0,0.01 0zM12,17a2,2 0,1 0,0.01 0z"
private const val ICON_READER = "M3,5h8v14H3zM13,5h8v14h-8zM5,8v1.5h4V8zM5,11v1.5h4V11zM15,8v1.5h4V8zM15,11v1.5h4V11z"

private var readerView: View? = null

/** Downloads button of the toolbar; it carries the active-download badge. */
internal fun MainActivity.makeDownloadsButton(): FrameLayout {
    val holder = makeToolBtn(VectorIconView(this, VectorIconView.DOWNLOAD), "Downloads") { showDownloads() }
    dlBadge = TextView(this).apply {
        textSize = 9f
        setTextColor(Color.BLACK)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#4CC2FF"))
        }
        visibility = View.GONE
    }
    holder.addView(dlBadge, FrameLayout.LayoutParams(dp(15), dp(15), Gravity.TOP or Gravity.END))
    updateDownloadBadge()
    return holder
}

/** ⋮ button of the toolbar; its blue dot means the open page has media to grab. */
internal fun MainActivity.makeMenuButton(): FrameLayout {
    lateinit var holder: FrameLayout
    holder = makeToolBtn(TabIconView(this, ICON_MORE, Color.WHITE), "Options") { showBrowserMenu(holder) }
    attachMediaGrabberDot(holder)
    return holder
}

private fun MainActivity.showBrowserMenu(anchor: View) {
    val tab = webTabs.getOrNull(currentTabIndex) ?: return
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(6), dp(6), dp(6))
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(Color.parseColor("#8F1B2030"))
            setStroke(dp(1), Color.parseColor("#40FFFFFF"))
        }
    }
    val pw = PopupWindow(card, dp(264), ViewGroup.LayoutParams.WRAP_CONTENT, true)

    // Grid menu: 3 tiles per line, icon above its label
    val columns = 3
    var line: LinearLayout? = null
    var count = 0
    fun row(icon: View, label: String, onClick: () -> Unit) {
        if (count++ % columns == 0) {
            line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            card.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            minimumHeight = dp(84)
            setPadding(dp(4), dp(12), dp(4), dp(8))
            background = rippleBg(12)
            setOnClickListener { pw.dismiss(); onClick() }
        }
        tile.addView(icon, LinearLayout.LayoutParams(dp(26), dp(26)))
        tile.addView(TextView(this).apply {
            text = label
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, dp(6), 0, 0)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        line?.addView(tile, LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.MATCH_PARENT))
    }

    row(TabIconView(this, ICON_READER, Color.WHITE),
        if (readerView == null) "রিডার মোড" else "রিডার মোড বন্ধ করুন") {
        if (!closeReader()) openReader()
    }
    row(VectorIconView(this, VectorIconView.PC).apply {
        setIconColor(Color.parseColor(if (tab.isDesktopMode) "#4CC2FF" else "#FFFFFF"))
    }, "ডেস্কটপ সাইট: " + if (tab.isDesktopMode) "চালু" else "বন্ধ") {
        closeReader()
        tab.isDesktopMode = !tab.isDesktopMode
        updateDesktopModeForTab(tab)
        tab.webView.reload()
    }
    row(VectorIconView(this, VectorIconView.VIDEO), "মিডিয়া গ্র্যাবার") { showMediaGrabber() }

    pw.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    pw.isOutsideTouchable = true
    pw.showAsDropDown(anchor, 0, dp(4), Gravity.END)
    try { // dim the page behind; blur it on Android 12+
        val root = pw.contentView.rootView
        val lp = root.layoutParams as WindowManager.LayoutParams
        lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
        lp.dimAmount = 0.22f
        if (Build.VERSION.SDK_INT >= 31) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            lp.blurBehindRadius = dp(16)
        }
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).updateViewLayout(root, lp)
    } catch (e: Throwable) { }
}

// ── Reader mode ──────────────────────────────────────────────

private const val READER_JS = """(function(){
 var root=document.body; if(!root) return null; var best=0;
 document.querySelectorAll('article,main,[role=main]').forEach(function(e){
  var n=(e.innerText||'').length; if(n>500&&n>best){best=n;root=e;}});
 var hidden=[];
 root.querySelectorAll('nav,header,footer,aside,form,iframe,[aria-hidden=true]').forEach(function(e){
  hidden.push([e,e.style.display]); e.style.display='none';});
 var text=root.innerText;
 hidden.forEach(function(h){h[0].style.display=h[1];});
 return {title:document.title,url:location.href,text:text};
})()"""

private fun MainActivity.openReader() {
    val tab = webTabs.getOrNull(currentTabIndex) ?: return
    if (tab.isHome) {
        Toast.makeText(this, "আগে একটি পেইজ খুলুন", Toast.LENGTH_SHORT).show()
        return
    }
    tab.webView.evaluateJavascript(READER_JS) { raw ->
        if (webTabs.getOrNull(currentTabIndex) !== tab) return@evaluateJavascript
        val page = try { JSONTokener(raw).nextValue() as? JSONObject } catch (e: Exception) { null }
        val text = page?.optString("text").orEmpty().replace(Regex("\n{3,}"), "\n\n").trim()
        if (page == null || text.isEmpty()) {
            Toast.makeText(this, "এই পেইজে পড়ার মতো টেক্সট পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
        } else showReader(page.optString("title"), page.optString("url"), text)
    }
}

private fun MainActivity.showReader(title: String, url: String, text: String) {
    closeReader()
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.parseColor("#16181D"))
        isClickable = true
    }
    val body = TextView(this).apply {
        this.text = if (title.isBlank()) text else "$title\n\n$text"
        textSize = 17f
        setTextColor(Color.parseColor("#E6E3DC"))
        setLineSpacing(0f, 1.45f)
        setTextIsSelectable(true)
        setPadding(dp(20), dp(16), dp(20), dp(40))
    }
    val bar = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL or Gravity.END
        setPadding(dp(8), dp(4), dp(8), dp(4))
        setBackgroundColor(Color.parseColor("#22FFFFFF"))
    }
    fun button(label: String, onClick: () -> Unit) = bar.addView(TextView(this).apply {
        this.text = label
        textSize = 14f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(14), 0, dp(14), 0)
        background = rippleBg(10)
        setOnClickListener { onClick() }
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
    var size = 17f
    button("A−") { size = (size - 2f).coerceAtLeast(13f); body.textSize = size }
    button("A+") { size = (size + 2f).coerceAtMost(31f); body.textSize = size }
    button("টেক্সট সেইভ") { saveReaderText(title, url, text) }
    button("বন্ধ") { closeReader() }
    box.addView(bar)
    box.addView(ScrollView(this).apply { addView(body) },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    webContainer.addView(box, FrameLayout.LayoutParams(-1, -1))
    readerView = box
}

/** Returns true when a reader was open. */
internal fun MainActivity.closeReader(): Boolean {
    val v = readerView ?: return false
    readerView = null
    (v.parent as? ViewGroup)?.removeView(v)
    return true
}

// Same "Download File" dialog as every download (folder, editable name, rename / overwrite); the file
// is saved by DlEngine, so it also shows up in the Downloads list. The default name is the page title.
private fun MainActivity.saveReaderText(title: String, url: String, text: String) {
    var base = DlEngine.cleanFileName(title).ifBlank { "page" }
    // file systems limit a name to 255 bytes, and one Bengali letter takes 3
    while (base.toByteArray(Charsets.UTF_8).size > 200) base = base.dropLast(1)
    val data = "$title\n$url\n\n$text\n".toByteArray(Charsets.UTF_8)
    showDownloadDialog(dlFmtSize(data.size.toLong()), "${base.trim()}.txt", allowBatch = false) { name ->
        DlEngine.saveBytes(name, "text/plain", data)
        ensureNotifPermission()
        Toast.makeText(this, "Saving: $name", Toast.LENGTH_SHORT).show()
        updateDownloadBadge()
    }
}

// ── Tab strip: keep the active tab visible, long-press to move ─

private fun MainActivity.tabSlot() = dp(180) // chip width 178 + margin 2 (TabChip)

internal fun MainActivity.revealTab(index: Int) {
    tabScroll.postDelayed({
        val left = index * tabSlot()
        if (left < tabScroll.scrollX) tabScroll.smoothScrollTo(left, 0)
        else if (left + tabSlot() > tabScroll.scrollX + tabScroll.width)
            tabScroll.smoothScrollTo(left + tabSlot() - tabScroll.width, 0)
    }, 60)
}

internal fun MainActivity.enableTabDrag(chip: TabChip) {
    var dragging = false
    var lastX = 0f
    var grab = 0f
    chip.setOnLongClickListener { v ->
        dragging = true
        v.parent.requestDisallowInterceptTouchEvent(true)
        v.translationZ = dp(8).toFloat()
        v.alpha = 0.85f
        true
    }
    chip.setOnTouchListener { v, e ->
        val xy = IntArray(2)
        lastX = e.rawX
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { v.getLocationOnScreen(xy); grab = lastX - xy[0]; false }
            MotionEvent.ACTION_MOVE -> if (!dragging) false else {
                tabScroll.getLocationOnScreen(xy)
                if (lastX < xy[0] + dp(36)) tabScroll.scrollBy(-dp(10), 0)
                else if (lastX > xy[0] + tabScroll.width - dp(36)) tabScroll.scrollBy(dp(10), 0)
                tabContainer.getLocationOnScreen(xy)
                val left = lastX - xy[0] - grab
                var i = tabContainer.indexOfChild(v)
                val target = ((left + tabSlot() / 2) / tabSlot()).toInt()
                    .coerceIn(0, tabContainer.childCount - 1)
                while (i != target) {
                    val j = if (target > i) i + 1 else i - 1
                    // move the neighbour, not the dragged chip: detaching that would cancel the touch
                    val other = tabContainer.getChildAt(j)
                    tabContainer.removeViewAt(j)
                    tabContainer.addView(other, i)
                    Collections.swap(webTabs, i, j)
                    if (currentTabIndex == i) currentTabIndex = j
                    else if (currentTabIndex == j) currentTabIndex = i
                    i = j
                }
                v.translationX = left - i * tabSlot()
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!dragging) false else {
                dragging = false
                v.isPressed = false
                v.translationX = 0f
                v.translationZ = 0f
                v.alpha = 1f
                true
            }
            else -> dragging
        }
    }
}
