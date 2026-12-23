package com.srizwan.win11

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.PathParser
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

// =====================================================================
// TABS BUTTON + GLASS DIALOG (next to the Downloads button of the browser toolbar)
//
//   tap        : the dialog opens right under the button, on the "Tabs" side
//   long-press : the dialog opens on the "Apps" side
//
//   Tabs : every open tab in one vertical list. Tap a tab = switch to it. X = close it. Swipe a tab left / right = close it.
//          "+" = new tab (home page). The last tab cannot be closed (same rule as before).
//   Apps : HTML files / folders / local websites used like apps (BrowserWebApps.kt). Tap = open in a new tab.
//          X or swipe = remove the app from the list (its files are kept). Buttons: HTML file, Folder, Local site.
//
// Glass look: translucent card + soft border, the page behind is dimmed (and blurred on Android 12+).
// Icons are drawn from path data (no drawable resources), like VectorIconView.
// =====================================================================

internal object TabIcons {
    const val TABS = "M21,3H3c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2zM21,19H3V5h10v4h8v10z"
    const val CLOSE = "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z"
    const val ADD = "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z"
    const val EXTENSION = "M20.5,11H19V7c0,-1.1 -0.9,-2 -2,-2h-4V3.5C13,2.12 11.88,1 10.5,1S8,2.12 8,3.5V5H4c-1.1,0 -1.99,0.9 -1.99,2v3.8H3.5c1.49,0 2.7,1.21 2.7,2.7s-1.21,2.7 -2.7,2.7H2V20c0,1.1 0.9,2 2,2h3.8v-1.5c0,-1.49 1.21,-2.7 2.7,-2.7 1.49,0 2.7,1.21 2.7,2.7V22H17c1.1,0 2,-0.9 2,-2v-4h1.5c1.38,0 2.5,-1.12 2.5,-2.5S21.88,11 20.5,11z"
    const val FILE = "M6,2c-1.1,0 -1.99,0.9 -1.99,2L4,20c0,1.1 0.89,2 1.99,2H18c1.1,0 2,-0.9 2,-2V8l-6,-6H6zM13,9V3.5L18.5,9H13z"
    const val FOLDER = "M10,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-8l-2,-2z"
    const val GLOBE = "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM11,19.93c-3.95,-0.49 -7,-3.85 -7,-7.93 0,-0.62 0.08,-1.21 0.21,-1.79L9,15v1c0,1.1 0.9,2 2,2v1.93zM17.9,17.39c-0.26,-0.81 -1,-1.39 -1.9,-1.39h-1v-3c0,-0.55 -0.45,-1 -1,-1H8v-2h2c0.55,0 1,-0.45 1,-1V7h2c1.1,0 2,-0.9 2,-2v-0.41c2.93,1.19 5,4.06 5,7.41 0,2.08 -0.8,3.97 -2.1,5.39z"
    const val VOLUME = "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z"
}

/** A small vector icon drawn from SVG path data (24 x 24 units). */
internal class TabIconView(ctx: Context, pathData: String, private var color: Int = Color.WHITE) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var path: Path? = null

    init { setPath(pathData) }

    fun setPath(pathData: String) {
        path = try {
            PathParser.createPathFromPathData(pathData)?.apply { fillType = Path.FillType.EVEN_ODD }
        } catch (e: Throwable) { null }
        invalidate()
    }

    fun setIconColor(c: Int) { color = c; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = path ?: return
        val s = minOf(width, height) / 24f
        canvas.save()
        canvas.translate((width - 24f * s) / 2f, (height - 24f * s) / 2f)
        canvas.scale(s, s)
        paint.color = color
        canvas.drawPath(p, paint)
        canvas.restore()
    }
}

/** The Tabs button of the toolbar (vector icon only). Called from createBrowserView (BrowserUi.kt). */
internal fun MainActivity.makeTabsButton(): FrameLayout {
    val icon = TabIconView(this, TabIcons.TABS, Color.parseColor("#B0B0B0"))
    lateinit var holder: FrameLayout
    holder = makeToolBtn(icon, "Tabs and apps") { showTabsDialog(holder) }
    holder.setOnLongClickListener { showTabsDialog(holder, openApps = true); true }
    return holder
}

private var openPanel: TabsPanel? = null

/** Opens the glass dialog under [anchor]. [openApps] = start on the Apps side. */
internal fun MainActivity.showTabsDialog(anchor: View, openApps: Boolean = false) {
    try {
        TabsPanel(this, anchor, openApps).show()
    } catch (e: Throwable) {
        AppLog.e("BrowserTabs", "cannot open the tabs dialog", e)
        Toast.makeText(this, "Cannot open the tabs list", Toast.LENGTH_SHORT).show()
    }
}

/** One line of the list (a tab or an app). */
private class Row(
    val title: String,
    val sub: String,
    /** 0 = first letter, 1 = globe, 2 = app (puzzle piece) */
    val icon: Int,
    val letter: String,
    val color: Int,
    val current: Boolean,
    val playing: Boolean,
    val onOpen: () -> Unit,
    /** true = deleted (the line goes away), false = refused (the line comes back) */
    val onDelete: () -> Boolean
)

/** Limits the height of the list (it scrolls beyond that). */
private class CapFrame(ctx: Context, private val maxPx: Int) : FrameLayout(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cap = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxPx
        else minOf(maxPx, MeasureSpec.getSize(heightMeasureSpec))
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
    }
}

private class RowAdapter(
    private val act: MainActivity,
    val rows: MutableList<Row>,
    private val afterDelete: (RowAdapter) -> Unit
) : RecyclerView.Adapter<RowAdapter.VH>() {

    class VH(
        val root: LinearLayout, val iconBox: FrameLayout, val letter: TextView, val glyph: TabIconView,
        val title: TextView, val sub: TextView, val playing: TabIconView, val close: FrameLayout
    ) : RecyclerView.ViewHolder(root)

    private fun dp(v: Int) = act.dp(v)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(7), dp(4), dp(7))
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(3); bottomMargin = dp(3)
            }
            isClickable = true
        }
        val iconBox = FrameLayout(act)
        val letter = TextView(act).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val glyph = TabIconView(act, TabIcons.GLOBE)
        iconBox.addView(letter, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        iconBox.addView(glyph, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        root.addView(iconBox, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(10) })

        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(act).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        }
        val sub = TextView(act).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#B8B8B8"))
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        }
        col.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(sub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val playing = TabIconView(act, TabIcons.VOLUME, Color.parseColor("#4CC2FF"))
        root.addView(playing, LinearLayout.LayoutParams(dp(16), dp(16)).apply { leftMargin = dp(6); rightMargin = dp(2) })

        val close = FrameLayout(act).apply {
            background = act.rippleBg(18)
            isClickable = true
            contentDescription = "Close"
            addView(
                TabIconView(act, TabIcons.CLOSE, Color.parseColor("#D0D0D0")),
                FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER)
            )
        }
        root.addView(close, LinearLayout.LayoutParams(dp(36), dp(36)))
        return VH(root, iconBox, letter, glyph, title, sub, playing, close)
    }

    override fun getItemCount(): Int = rows.size

    @Suppress("DEPRECATION")
    override fun onBindViewHolder(h: VH, position: Int) {
        val r = rows[position]
        h.root.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Color.parseColor(if (r.current) "#33FFFFFF" else "#1AFFFFFF"))
            if (r.current) setStroke(dp(1), Color.parseColor("#804CC2FF"))
        }
        h.iconBox.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor("#26FFFFFF"))
        }
        if (r.icon == 0) {
            h.letter.visibility = View.VISIBLE
            h.glyph.visibility = View.GONE
            h.letter.text = r.letter
            h.letter.setTextColor(r.color)
        } else {
            h.letter.visibility = View.GONE
            h.glyph.visibility = View.VISIBLE
            h.glyph.setPath(if (r.icon == 2) TabIcons.EXTENSION else TabIcons.GLOBE)
            h.glyph.setIconColor(r.color)
        }
        h.title.text = r.title
        h.title.typeface = if (r.current) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        h.sub.text = r.sub
        h.sub.visibility = if (r.sub.isEmpty()) View.GONE else View.VISIBLE
        h.playing.visibility = if (r.playing) View.VISIBLE else View.GONE
        h.root.setOnClickListener {
            val p = h.adapterPosition
            if (p != RecyclerView.NO_POSITION) rows[p].onOpen()
        }
        h.close.setOnClickListener {
            val p = h.adapterPosition
            if (p != RecyclerView.NO_POSITION) delete(p)
        }
    }

    fun delete(pos: Int) {
        if (pos < 0 || pos >= rows.size) return
        val ok = try { rows[pos].onDelete() } catch (e: Throwable) {
            AppLog.e("BrowserTabs", "delete failed", e); false
        }
        if (ok) {
            rows.removeAt(pos)
            notifyItemRemoved(pos)
            afterDelete(this)
        } else {
            notifyItemChanged(pos) // swipe refused (last tab): the line slides back
        }
    }
}

private class TabsPanel(private val act: MainActivity, private val anchor: View, private var apps: Boolean) {
    private val accent = Color.parseColor("#4CC2FF")
    private var popup: PopupWindow? = null
    private lateinit var tabsLabel: TextView
    private lateinit var appsLabel: TextView
    private lateinit var newTabBtn: View
    private lateinit var body: FrameLayout
    private var maxList = 0
    private val letterColors = intArrayOf(
        Color.parseColor("#4CC2FF"), Color.parseColor("#FF8A65"), Color.parseColor("#81C784"),
        Color.parseColor("#BA68C8"), Color.parseColor("#FFD54F"), Color.parseColor("#F06292")
    )

    private fun dp(v: Int) = act.dp(v)

    fun dismiss() {
        try { popup?.dismiss() } catch (e: Throwable) { }
        if (openPanel === this) openPanel = null
    }

    fun show() {
        openPanel?.dismiss()
        openPanel = this
        val dm = act.resources.displayMetrics
        val width = minOf(dm.widthPixels - dp(16), dp(380))
        maxList = (dm.heightPixels * 0.55f).toInt()

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#8F1B2030")) // translucent glass
                setStroke(dp(1), Color.parseColor("#40FFFFFF"))
            }
        }
        card.addView(buildHeader(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        body = FrameLayout(act)
        card.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })
        showPane()

        val pw = PopupWindow(card, width, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        pw.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        pw.isOutsideTouchable = true
        pw.elevation = dp(12).toFloat()
        pw.setOnDismissListener { if (openPanel === this) openPanel = null }
        popup = pw
        pw.showAsDropDown(anchor, 0, dp(4), Gravity.END)
        dimAndBlurBehind(pw)
    }

    /** The page behind the dialog is dimmed, and blurred on Android 12+ (when the device allows it). */
    private fun dimAndBlurBehind(pw: PopupWindow) {
        try {
            val root = pw.contentView.rootView
            val lp = root.layoutParams as WindowManager.LayoutParams
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            lp.dimAmount = 0.22f
            if (Build.VERSION.SDK_INT >= 31) {
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                lp.blurBehindRadius = dp(16)
            }
            (act.getSystemService(Context.WINDOW_SERVICE) as WindowManager).updateViewLayout(root, lp)
        } catch (e: Throwable) { }
    }

    // ── header ───────────────────────────────────────────────

    private fun buildHeader(): View {
        val header = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tabsLabel = segment { switchPane(false) }
        appsLabel = segment { switchPane(true) }
        header.addView(tabsLabel)
        header.addView(appsLabel)
        header.addView(View(act), LinearLayout.LayoutParams(0, 1, 1f))
        newTabBtn = iconButton(TabIcons.ADD, "New tab") {
            act.addNewTab(HOME_URL, switch = true)
            dismiss()
        }
        header.addView(newTabBtn)
        return header
    }

    private fun segment(onClick: () -> Unit): TextView = TextView(act).apply {
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(7), dp(12), dp(7))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(4)
        }
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun iconButton(path: String, desc: String, onClick: () -> Unit): FrameLayout = FrameLayout(act).apply {
        layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
        background = act.rippleBg(19)
        isClickable = true
        contentDescription = desc
        setOnClickListener { onClick() }
        addView(TabIconView(act, path, Color.WHITE), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
    }

    private fun updateHeader() {
        tabsLabel.text = "Tabs · ${act.webTabs.size}"
        appsLabel.text = "Apps · ${WebAppStore.load(act).size}"
        fun style(tv: TextView, on: Boolean) {
            tv.setTextColor(if (on) accent else Color.parseColor("#D0D0D0"))
            tv.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            tv.background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(if (on) Color.parseColor("#334CC2FF") else Color.TRANSPARENT)
            }
        }
        style(tabsLabel, !apps)
        style(appsLabel, apps)
        newTabBtn.visibility = if (apps) View.GONE else View.VISIBLE
    }

    private fun switchPane(toApps: Boolean) {
        if (apps == toApps) return
        apps = toApps
        showPane()
    }

    private fun showPane() {
        body.removeAllViews()
        body.addView(if (apps) buildAppsPane() else buildTabsPane())
        updateHeader()
    }

    // ── lists ────────────────────────────────────────────────

    private fun makeList(adapter: RowAdapter, onReorder: ((Int, Int) -> Unit)? = null): View {
        val rv = RecyclerView(act).apply {
            layoutManager = LinearLayoutManager(act)
            this.adapter = adapter
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            clipToPadding = false
        }
        // swipe a line to the left or the right = delete it
        val callback = object : ItemTouchHelper.SimpleCallback(
            if (onReorder != null) ItemTouchHelper.UP or ItemTouchHelper.DOWN else 0, // long press + drag (tabs only)
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun onMove(
                recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder
            ): Boolean {
                val move = onReorder ?: return false
                @Suppress("DEPRECATION") val from = viewHolder.adapterPosition
                @Suppress("DEPRECATION") val to = target.adapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                move(from, to)
                adapter.rows.add(to, adapter.rows.removeAt(from))
                adapter.notifyItemMoved(from, to)
                return true
            }

            @Suppress("DEPRECATION")
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val p = viewHolder.adapterPosition
                if (p != RecyclerView.NO_POSITION) adapter.delete(p)
            }

            override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder): Float = 0.4f

            override fun onChildDraw(
                c: Canvas, recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder,
                dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean
            ) {
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
                    val w = viewHolder.itemView.width.coerceAtLeast(1)
                    viewHolder.itemView.alpha = (1f - abs(dX) / w).coerceIn(0.15f, 1f)
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.alpha = 1f
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(rv)
        return CapFrame(act, maxList).apply {
            addView(rv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun letterOf(text: String): String =
        text.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"

    private fun colorOf(text: String): Int = letterColors[Math.abs(text.hashCode()) % letterColors.size]

    private fun buildTabRows(): MutableList<Row> {
        val out = ArrayList<Row>()
        act.webTabs.forEach { t ->
            val host = (try { Uri.parse(t.url).host } catch (e: Exception) { null }).orEmpty().lowercase()
            val appHost = host.endsWith(WEBAPP_HOST_SUFFIX)
            val appName = if (appHost) WebAppStore.byId(act, host.removeSuffix(WEBAPP_HOST_SUFFIX))?.name else null
            val title = t.title.ifBlank { "New Tab" }
            val sub = when {
                t.isHome -> "Home page"
                appHost -> "App · " + (appName ?: host)
                host.isNotEmpty() -> host.removePrefix("www.")
                else -> t.url
            }
            val icon = when {
                t.isHome -> 1
                appHost -> 2
                else -> 0
            }
            val key = host.ifEmpty { title }
            out.add(
                Row(
                    title = title,
                    sub = sub,
                    icon = icon,
                    letter = letterOf(key),
                    color = if (icon == 0) colorOf(key) else accent,
                    current = act.webTabs.getOrNull(act.currentTabIndex) === t,
                    playing = mediaPlayingViews.contains(t.webView),
                    onOpen = {
                        val i = act.webTabs.indexOf(t)
                        if (i >= 0) act.switchTab(i)
                        dismiss()
                    },
                    onDelete = {
                        val i = act.webTabs.indexOf(t)
                        if (i >= 0) act.closeTab(i) else false // false for the last tab: "Cannot close last tab"
                    }
                )
            )
        }
        return out
    }

    private fun buildTabsPane(): View {
        val adapter = RowAdapter(act, buildTabRows()) { ad ->
            // the tab list changed (and the open tab may have changed): refresh the lines and the counter
            val fresh = buildTabRows()
            ad.rows.clear()
            ad.rows.addAll(fresh)
            ad.notifyItemRangeChanged(0, ad.rows.size)
            updateHeader()
        }
        return makeList(adapter) { from, to -> moveTab(from, to) }
    }

    /** Same result as dragging a chip of the top tab strip: the tab, its chip and the open-tab index move together. */
    private fun moveTab(from: Int, to: Int) {
        val open = act.webTabs.getOrNull(act.currentTabIndex)
        act.webTabs.add(to, act.webTabs.removeAt(from))
        val chip = act.tabContainer.getChildAt(from)
        act.tabContainer.removeViewAt(from)
        act.tabContainer.addView(chip, to)
        if (open != null) act.currentTabIndex = act.webTabs.indexOf(open)
    }

    private fun buildAppsPane(): View {
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val reopen = { act.showTabsDialog(anchor, openApps = true) }

        val chips = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        chips.addView(chip(TabIcons.FILE, "HTML file") { dismiss(); act.addWebAppFromFile(reopen) })
        chips.addView(chip(TabIcons.FOLDER, "Folder") { dismiss(); act.addWebAppFromFolder(reopen) })
        chips.addView(chip(TabIcons.GLOBE, "Local site") { dismiss(); act.addWebAppFromSite(reopen) })
        col.addView(chips, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })

        val hint = TextView(act).apply {
            text = "Add an HTML file, a folder or a local website. It opens in its own tab and works like an app."
            textSize = 12.5f
            setTextColor(Color.parseColor("#B8B8B8"))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(14), dp(8), dp(10))
        }

        val rows = ArrayList<Row>()
        WebAppStore.load(act).forEach { app ->
            val isSite = app.kind == WebApp.KIND_URL
            rows.add(
                Row(
                    title = app.name.ifBlank { "App" },
                    sub = when (app.kind) {
                        WebApp.KIND_URL -> app.url
                        WebApp.KIND_FILE -> "HTML · " + app.root + "/" + app.entry
                        else -> "Folder · " + app.root
                    },
                    icon = if (isSite) 1 else 2,
                    letter = "",
                    color = accent,
                    current = false,
                    playing = false,
                    onOpen = { act.openWebApp(app); dismiss() },
                    onDelete = {
                        act.removeWebApp(app)
                        Toast.makeText(act, "Removed \"${app.name}\" (files kept)", Toast.LENGTH_SHORT).show()
                        true
                    }
                )
            )
        }
        val adapter = RowAdapter(act, rows) { ad ->
            hint.visibility = if (ad.rows.isEmpty()) View.VISIBLE else View.GONE
            updateHeader()
        }
        hint.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        col.addView(hint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(makeList(adapter), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return col
    }

    private fun chip(path: String, label: String, onClick: () -> Unit): View = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(9), dp(6), dp(9))
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(2); rightMargin = dp(2)
        }
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#26FFFFFF"))
        }
        isClickable = true
        setOnClickListener { onClick() }
        addView(TabIconView(act, path, accent), LinearLayout.LayoutParams(dp(18), dp(18)).apply { rightMargin = dp(6) })
        addView(TextView(act).apply {
            text = label
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setSingleLine(true)
        })
    }
}
