package com.srizwan.chooser.picker

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import com.srizwan.chooser.R
import com.srizwan.chooser.ui.GlassDrawable
import com.srizwan.chooser.ui.VectorLabelDrawable
import java.io.File

/**
 * The drawer of the file picker dialog: a glass panel that slides in from the left over the dialog card.
 * Recent / Image / Video / Documents, then every storage (internal storage, SD card, USB drive ...).
 * Like the rest of the Chooser it uses no TextView: labels are [VectorLabelDrawable]s.
 */
internal class PickerDrawer(
    context: Context,
    private val onCategory: (PickerCategory) -> Unit,
    private val onStorage: (File) -> Unit
) : FrameLayout(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float) = (v * density + 0.5f).toInt()

    private val scrim = View(context).apply {
        setBackgroundColor(0x66000000)
        alpha = 0f
        setOnClickListener { close() }
    }
    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(8f), dp(10f), dp(8f), dp(10f))
    }
    private val scroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(list)
    }
    private val panel = FrameLayout(context).apply {
        background = GlassDrawable(context, 24f, strong = true)
        isClickable = true // taps on the panel do not reach the scrim
        addView(scroll, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    var isOpen = false
        private set

    init {
        visibility = View.GONE
        addView(scrim, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(panel, LayoutParams(dp(280f), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START).apply {
            setMargins(dp(8f), dp(8f), 0, dp(8f))
        })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.getSize(widthMeasureSpec)
        val pw = minOf(dp(280f), (size * 0.84f).toInt())
        if (panel.layoutParams.width != pw) panel.layoutParams.width = pw
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** Builds the rows: the one of [selectedCategory] (or the storage of [selectedRootPath]) is highlighted. */
    fun setContent(selectedCategory: PickerCategory?, selectedRootPath: String?, roots: List<PickerEntry>, showCategories: Boolean) {
        list.removeAllViews()
        if (showCategories) {
            PickerCategory.values().forEach { cat ->
                list.addView(row(cat.icon, context.getString(cat.label), null, selectedCategory == cat) { onCategory(cat) })
            }
            list.addView(divider())
        }
        list.addView(header(context.getString(R.string.ch_picker_home)))
        roots.forEach { e ->
            val free = if (e.size >= 0) context.getString(R.string.ch_picker_free, Formatter.formatShortFileSize(context, e.size)) else null
            list.addView(
                row(R.drawable.ch_ic_storage, e.name, free, selectedCategory == null && selectedRootPath == e.path) { onStorage(e.file) }
            )
        }
    }

    fun open() {
        if (isOpen) return
        isOpen = true
        visibility = View.VISIBLE
        scrim.animate().alpha(1f).setDuration(180L).start()
        panel.translationX = -dp(300f).toFloat()
        panel.animate().translationX(0f).setDuration(220L).start()
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        scrim.animate().alpha(0f).setDuration(160L).start()
        panel.animate().translationX(-dp(300f).toFloat()).setDuration(180L).withEndAction {
            if (!isOpen) visibility = View.GONE
        }.start()
    }

    private fun row(icon: Int, label: String, sub: String?, selected: Boolean, onClick: () -> Unit): View {
        val tint = if (selected) ContextCompat.getColor(context, R.color.ch_accent) else 0xFFFFFFFF.toInt()
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52f)
            setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
            background = if (selected) {
                GradientDrawable().apply {
                    cornerRadius = dp(16f).toFloat()
                    setColor(0x33FFFFFF)
                }
            } else {
                selectable()
            }
            isClickable = true
            isFocusable = true
            contentDescription = label
            setOnClickListener {
                close()
                onClick()
            }
        }
        box.addView(ImageView(context).apply {
            setImageDrawable(VectorLabelDrawable(context, label, icon, textSizeDp = 16f, iconSizeDp = 22f, tint = tint))
        })
        if (sub != null) {
            box.addView(ImageView(context).apply {
                setImageDrawable(VectorLabelDrawable(context, sub, 0, textSizeDp = 12f, tint = 0xB3FFFFFF.toInt()))
                setPadding(dp(28f), dp(2f), 0, 0)
            })
        }
        return box
    }

    private fun header(text: String): View = ImageView(context).apply {
        setImageDrawable(VectorLabelDrawable(context, text, 0, textSizeDp = 12f, tint = 0x99FFFFFF.toInt()))
        setPadding(dp(16f), dp(12f), dp(16f), dp(4f))
    }

    private fun divider(): View = View(context).apply {
        setBackgroundColor(0x22FFFFFF)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f)).apply {
            setMargins(dp(8f), dp(6f), dp(8f), dp(6f))
        }
    }

    private fun selectable(): Drawable? = TypedValue().let { tv ->
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
            ContextCompat.getDrawable(context, tv.resourceId)
        } else null
    }
}
