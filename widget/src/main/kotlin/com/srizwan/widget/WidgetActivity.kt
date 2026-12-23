package com.srizwan.widget

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.widget.*

/** Built-in Widget app: preview, add to desktop, settings. */
class WidgetActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = WidgetStore(this)
        val dp = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * dp).toInt()
            setPadding(p, p, p, p)
        }
        fun title(t: String) = col.addView(TextView(this).apply { text = t; textSize = 16f; setTextColor(Color.WHITE) })
        fun button(t: String, run: Button.() -> Unit) = col.addView(Button(this).apply {
            text = t
            isAllCaps = false
            setOnClickListener { run() }
        })

        title("Tiny Clock")
        val clock = TinyClockView(this)
        clock.setOnClickListener { clock.poke() }
        col.addView(clock, LinearLayout.LayoutParams(-1, (240 * dp).toInt()))

        button("ডেস্কটপে যোগ করুন") {
            val l = store.items()
            val n = l.size % 5
            l.add(Item(0.1f + n * 0.15f, 0.05f + n * 0.18f, 220))
            store.save(l)
            Toast.makeText(context, "ডেস্কটপে যোগ হয়েছে", Toast.LENGTH_SHORT).show()
        }
        button("সব উইজেট সরান") { store.save(emptyList()) }
        button("সময়: " + if (store.h24) "২৪ ঘণ্টা" else "১২ ঘণ্টা") {
            store.h24 = !store.h24
            text = "সময়: " + if (store.h24) "২৪ ঘণ্টা" else "১২ ঘণ্টা"
        }
        val days = listOf(1, 7, 30, 60)
        button("টাওয়ার শেষ হবে: ${store.days} দিনে") {
            store.days = days[(days.indexOf(store.days) + 1) % days.size]
            text = "টাওয়ার শেষ হবে: ${store.days} দিনে"
        }
        button("টাওয়ার নতুন করে শুরু") { store.start = System.currentTimeMillis() }
        button("শহর: " + CITIES[store.city].first) {
            store.city = (store.city + 1) % CITIES.size
            text = "শহর: " + CITIES[store.city].first
        }
        title("ঘড়ির নিচে চলমান লেখা")
        val note = EditText(this).apply { setText(store.note); setSingleLine() }
        col.addView(note)
        button("লেখা সংরক্ষণ") { store.note = note.text.toString().trim() }
        title("ডেস্কটপে: টেনে সরান। চেপে ধরলে ছোট-বড় (⤡) ও রিমুভ (✕)।")

        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#1E2230")); addView(col) })
    }
}
