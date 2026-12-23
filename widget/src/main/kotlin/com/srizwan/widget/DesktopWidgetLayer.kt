package com.srizwan.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs

/** Put on the desktop. Drag = move, long press = edit (resize handle and remove), tap = talk / close edit. */
class DesktopWidgetLayer(context: Context) : FrameLayout(context) {
    private val store = WidgetStore(context)
    private var items = mutableListOf<Item>()
    private val dp = resources.displayMetrics.density

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) post { reload() }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        post { reload() }
    }

    private fun reload() {
        if (width == 0) return
        removeAllViews()
        items = store.items()
        items.forEach { add(it) }
    }

    private fun size(v: View, item: Item) {
        val w = (item.w * dp).toInt().coerceAtMost(minOf(width, height * 5 / 4))
        val h = w * 4 / 5
        v.layoutParams = LayoutParams(w, h)
        v.x = item.x * (width - w)
        v.y = item.y * (height - h)
    }

    private fun handle(label: String, g: Int) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#E6C42B1C")) }
        layoutParams = LayoutParams((32 * dp).toInt(), (32 * dp).toInt(), g)
        visibility = View.GONE
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun add(item: Item) {
        val box = FrameLayout(context)
        val clock = TinyClockView(context)
        val close = handle("✕", Gravity.TOP or Gravity.END)
        val grip = handle("⤡", Gravity.BOTTOM or Gravity.END)
        box.addView(clock)
        box.addView(close)
        box.addView(grip)
        fun edit(on: Boolean) {
            val v = if (on) View.VISIBLE else View.GONE
            close.visibility = v
            grip.visibility = v
        }
        close.setOnClickListener { items.remove(item); store.save(items); removeView(box) }

        var sx = 0f; var sy = 0f; var bx = 0f; var by = 0f; var moved = false
        val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onLongPress(e: MotionEvent) { edit(true); box.bringToFront() }
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (close.visibility == View.VISIBLE) edit(false) else clock.poke()
                return true
            }
        })
        clock.setOnTouchListener { _, e ->
            detector.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; bx = box.x; by = box.y; moved = false
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx
                    val dy = e.rawY - sy
                    if (moved || abs(dx) > 8 * dp || abs(dy) > 8 * dp) {
                        moved = true
                        box.x = (bx + dx).coerceIn(0f, maxOf(0f, (width - box.width).toFloat()))
                        box.y = (by + dy).coerceIn(0f, maxOf(0f, (height - box.height).toFloat()))
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (moved) {
                    item.x = box.x / maxOf(1, width - box.width)
                    item.y = box.y / maxOf(1, height - box.height)
                    store.save(items)
                }
            }
            true
        }
        var startW = 0
        var downX = 0f
        grip.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startW = box.width; downX = e.rawX; parent.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> {
                    item.w = ((startW + e.rawX - downX) / dp).toInt().coerceIn(120, (width / dp).toInt().coerceAtLeast(120))
                    size(box, item)
                }
                MotionEvent.ACTION_UP -> store.save(items)
            }
            true
        }
        addView(box)
        size(box, item)
    }
}
