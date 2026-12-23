package com.srizwan.widget

import android.content.Context

/** x, y: position as a fraction of the free desktop space; w: width in dp. */
data class Item(var x: Float, var y: Float, var w: Int)

class WidgetStore(c: Context) {
    private val p = c.getSharedPreferences("wg_widgets", Context.MODE_PRIVATE)

    fun items(): MutableList<Item> = p.getString("items", "").orEmpty().split(";").mapNotNull {
        val a = it.split(",")
        if (a.size != 3) null else Item(a[0].toFloat(), a[1].toFloat(), a[2].toInt())
    }.toMutableList()

    fun save(l: List<Item>) = p.edit().putString("items", l.joinToString(";") { "${it.x},${it.y},${it.w}" }).apply()

    var days: Int
        get() = p.getInt("days", 30)
        set(v) = p.edit().putInt("days", v).apply()
    var h24: Boolean
        get() = p.getBoolean("h24", false)
        set(v) = p.edit().putBoolean("h24", v).apply()
    var note: String
        get() = p.getString("note", "").orEmpty()
        set(v) = p.edit().putString("note", v).apply()
    var city: Int
        get() = p.getInt("city", 0)
        set(v) = p.edit().putInt("city", v).apply()
    var start: Long
        get() = p.getLong("start", 0L).takeIf { it > 0 } ?: System.currentTimeMillis().also { start = it }
        set(v) = p.edit().putLong("start", v).apply()
}

val CITIES = listOf(
    Triple("ঢাকা", 23.81, 90.41), Triple("চট্টগ্রাম", 22.36, 91.78), Triple("রাজশাহী", 24.37, 88.60),
    Triple("সিলেট", 24.89, 91.87), Triple("খুলনা", 22.82, 89.55)
)
