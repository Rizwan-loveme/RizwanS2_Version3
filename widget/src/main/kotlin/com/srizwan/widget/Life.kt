package com.srizwan.widget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.BatteryManager
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** One shared ringtone, so several widgets never ring over each other. */
object Bell {
    private var tone: Ringtone? = null
    private var rung = -1
    fun ring(c: Context, key: Int) {
        if (rung == key) return
        rung = key
        tone = RingtoneManager.getRingtone(c.applicationContext, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
        tone?.play()
    }
    fun stop() { tone?.stop(); tone = null }
}

/** Everything that happens between two minute changes. */
class Life(private val context: Context, private val box: (Float, Float, Float, Float, Int) -> Unit) {
    private enum class Act { WAIT, SWEEP, POLISH, BRICK, TEA, READ, YAWN, EXERCISE, WATER }
    private enum class Event { NONE, CAT_NAP, CAT_PUSH, BIRD, KITE, UFO }

    private var act = Act.WAIT
    private var actStart = 0L
    private var event = Event.NONE
    private var eventStart = 0L
    private var took = false
    private var batteryAt = 0L
    private var low = false
    private var charging = false
    private var ringing = false

    /** Where the worker wants to stand; null = his usual place. */
    var spot: Float? = null
        private set

    private fun b(x: Float, y: Float, w: Float, h: Float, c: Int) = box(x, y, w, h, c)

    private fun battery(now: Long) {
        if (now - batteryAt < 10_000 && batteryAt > 0) return
        batteryAt = now
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val percent = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        low = percent <= 20 && !charging
    }

    /** Returns the bar the cat or the UFO took away just now, if any. */
    fun tick(now: Long, c: Calendar, alarm: Int, wet: Boolean, free: Boolean, shown: Set<Int>): Int? {
        battery(now)
        val minuteOfDay = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        ringing = alarm == minuteOfDay
        if (ringing) Bell.ring(context, c.get(Calendar.DAY_OF_YEAR) * 1440 + minuteOfDay) else Bell.stop()

        if (now - actStart > 9000) {
            act = Act.values().random()
            actStart = now
        }
        spot = when (if (low) Act.WAIT else act) {
            Act.SWEEP -> 70f + 45f * sin(now / 1400.0).toFloat()
            Act.POLISH -> 120f
            Act.BRICK -> 130f
            Act.TEA, Act.READ -> 40f
            Act.EXERCISE -> 70f
            Act.WATER -> 17f
            else -> null
        }

        if (now - eventStart > 20_000) {
            event = if (Random.nextInt(3) == 0) Event.NONE else Event.values().random()
            if (wet && (event == Event.KITE || event == Event.BIRD)) event = Event.NONE
            eventStart = now
            took = false
        }
        val thief = event == Event.CAT_PUSH || event == Event.UFO
        if (thief && !took && free && shown.isNotEmpty() && now - eventStart in 4000..9000) {
            took = true
            return shown.random()
        }
        return null
    }

    private fun cat(x: Float, y: Float, asleep: Boolean, now: Long) {
        val c = Color.rgb(70, 60, 60)
        b(x, y - 4, 9f, 4f, c)
        b(x + 7, y - 8, 5f, 5f, c)
        b(x + 7, y - 10, 1f, 2f, c); b(x + 11, y - 10, 1f, 2f, c)
        b(x - 3, y - 5 - if (now / 400 % 2 == 0L) 2 else 0, 3f, 1f, c)
        if (!asleep) { b(x + 8, y - 6, 1f, 1f, Color.GREEN); b(x + 10, y - 6, 1f, 1f, Color.GREEN) }
    }

    /** Background things, drawn behind the worker. */
    fun scene(now: Long, hour: Int, days: Int, wet: Boolean, ground: Float) {
        val green = Color.rgb(60, 170, 80)
        // plant grows one step every two days
        val tall = 4f + days.coerceIn(0, 30) / 2
        b(5f, ground - 4, 8f, 4f, Color.rgb(170, 90, 50))
        b(8.5f, ground - 4 - tall, 1f, tall, green)
        for (i in 1..(tall / 4).toInt()) b(if (i % 2 == 0) 5f else 9f, ground - 4 - i * 4, 4f, 2f, green)

        if (hour in 5..6) { // rooster
            val up = if (now / 700 % 3 == 0L) 2 else 0
            b(16f, ground - 6, 7f, 5f, Color.WHITE); b(21f, ground - 9f - up, 3f, 4f, Color.WHITE)
            b(21f, ground - 11f - up, 2f, 2f, Color.RED); b(24f, ground - 8f - up, 2f, 1f, Color.YELLOW)
        }
        if (hour >= 19 || hour < 5) for (i in 0..6) if ((now / 300 + i) % 4 != 0L) // fireflies
            b(20f + i * 19 + 4 * sin(now / 700.0 + i).toFloat(), 90f + 9 * sin(now / 900.0 + i * 2).toFloat(), 1f, 1f, Color.rgb(200, 255, 90))
        if (wet) { // paper boat
            val x = now / 90 % 180 - 10f
            b(x, 119f, 11f, 3f, Color.WHITE); b(x + 4, 114f, 2f, 5f, Color.WHITE); b(x + 6, 116f, 3f, 3f, Color.LTGRAY)
        }

        val t = (now - eventStart) / 1000f
        when (event) {
            Event.CAT_NAP -> cat(56f, 55f, true, now)
            Event.CAT_PUSH -> if (t < 14) cat(-12f + t * 11, 55f, false, now)
            Event.BIRD -> {
                val x = if (t < 4) 160f - t * 4 else if (t < 14) 144f else 144f - (t - 14) * 30
                val y = if (t < 4) 14f + t * 7 else if (t < 14) 42f else 42f - (t - 14) * 6
                b(x, y, 5f, 3f, Color.rgb(250, 140, 40)); b(x - 2, y, 2f, 1f, Color.YELLOW)
                b(x + 1, y - if (now / 150 % 2 == 0L) 2 else -2, 3f, 1f, Color.WHITE)
            }
            Event.KITE -> {
                val x = 50f + 14 * sin(now / 800.0).toFloat()
                val y = 24f + 5 * sin(now / 500.0).toFloat()
                for (i in 0..4) b(x - i, y + i, 1f + i * 2, 1f, Color.rgb(255, 80, 160))
                for (i in 0..3) b(x - 3 + i, y + 5 + i, 7f - i * 2, 1f, Color.rgb(80, 220, 200))
                for (i in 1..9) b(x - i * 3, y + 8 + i * 5, 1f, 2f, Color.WHITE)
            }
            Event.UFO -> if (t < 12) {
                val x = if (t < 4) -20f + t * 20 else if (t < 9) 60f else 60f + (t - 9) * 40
                b(x, 34f, 22f, 4f, Color.LTGRAY); b(x + 6, 29f, 10f, 5f, Color.CYAN)
                if (t in 4f..9f) b(x + 6, 38f, 10f, 24f, Color.argb(90, 150, 255, 200))
            }
            Event.NONE -> {}
        }
        if (ringing) { // alarm bell
            val x = 74f + if (now / 100 % 2 == 0L) 3 else -3
            b(x + 3, 22f, 6f, 3f, Color.YELLOW); b(x + 1, 25f, 10f, 8f, Color.YELLOW)
            b(x - 1, 33f, 14f, 2f, Color.YELLOW); b(x + 5, 35f, 2f, 2f, Color.WHITE)
        }
    }

    /** Draws a special pose once he has reached his spot. False = draw him standing as usual. */
    fun pose(x: Float, ground: Float, now: Long): Boolean {
        val skin = Color.rgb(255, 214, 170)
        val hat = Color.rgb(255, 204, 40)
        fun sit() {
            b(x - 2, ground - 10, 4f, 2f, hat); b(x - 2, ground - 8, 4f, 3f, skin)
            b(x - 2, ground - 5, 4f, 4f, Color.WHITE); b(x + 2, ground - 2, 5f, 2f, Color.WHITE)
        }
        if (charging && now / 250 % 2 == 0L) { b(x - 8, ground - 14, 1f, 3f, Color.CYAN); b(x + 7, ground - 9, 1f, 3f, Color.CYAN) }
        if (low) { // tired
            sit(); b(x + 4, ground - 14 - now / 500 % 3, 2f, 1f, Color.WHITE); return true
        }
        if (spot?.let { abs(it - x) > 3 } == true) return false
        val swing = if (now / 250 % 2 == 0L) 0f else 3f
        when (act) {
            Act.TEA -> { sit(); b(x + 4, ground - 6 - swing, 3f, 3f, Color.RED); b(x + 5, ground - 10 - swing - now / 300 % 3, 1f, 2f, Color.WHITE) }
            Act.READ -> { sit(); b(x + 3, ground - 8, 4f, 5f, Color.rgb(90, 200, 120)); b(x + 5, ground - 8, 1f, 5f, Color.WHITE) }
            Act.SWEEP -> { b(x + 3 + swing, ground - 9, 1f, 8f, Color.rgb(180, 130, 70)); b(x + 1 + swing, ground - 2, 6f, 2f, Color.YELLOW); return false }
            Act.POLISH -> { b(x - 8 - swing, ground - 16 + swing, 5f, 4f, Color.CYAN); b(x - 10, ground - 22 - swing * 2, 2f, 2f, Color.WHITE); return false }
            Act.BRICK -> { b(x + 3, ground - 10 - swing, 4f, 2f, Color.rgb(190, 110, 90)); return false }
            Act.YAWN -> { b(x - 6, ground - 13, 3f, 1f, Color.WHITE); b(x + 3, ground - 13, 3f, 1f, Color.WHITE); b(x - 1, ground - 9, 2f, 1f + swing / 3, Color.BLACK); return false }
            Act.EXERCISE -> { b(x - 6, ground - 8 - swing * 2, 4f, 1f, Color.WHITE); b(x + 2, ground - 8 - swing * 2, 4f, 1f, Color.WHITE); return false }
            Act.WATER -> { b(x - 7, ground - 10, 5f, 4f, Color.LTGRAY); b(x - 9, ground - 7 + swing, 1f, 2f, Color.CYAN); return false }
            Act.WAIT -> return false
        }
        return true
    }
}
