package com.srizwan.widget

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import java.util.Calendar
import kotlin.math.*

/** The tiny worker clock: a 160x128 pixel scene, scaled up with hard pixel edges. */
class TinyClockView(context: Context) : View(context) {
    private val store = WidgetStore(context)
    private val bmp = Bitmap.createBitmap(160, 128, Bitmap.Config.ARGB_8888)
    private val g = Canvas(bmp)
    private val p = Paint()
    private val text = Paint().apply { typeface = Typeface.MONOSPACE; textSize = 8f }
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dst = RectF()

    private class Job(val seg: Int, val add: Boolean)
    private class Man(var x: Float, val hat: Int) { var y = GROUND; var job: Job? = null; var carry = false }

    private val shown = HashSet<Int>()
    private val jobs = ArrayDeque<Job>()
    private val man = Man(140f, Color.rgb(255, 204, 40))
    private val helper = Man(170f, Color.rgb(230, 60, 50))
    private var last = 0L
    private var minute = -1
    private var talk = ""
    private var talkUntil = 0L
    private var wet = false
    private var cold = false
    private var hot = false
    private val life = Life(context, ::box)

    private val loop = object : Runnable {
        override fun run() { invalidate(); postDelayed(this, 66) }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        removeCallbacks(loop)
        if (isVisible) post(loop) else Bell.stop()
    }

    fun poke() {
        Bell.stop()
        talk = listOf("আসসালামু আলাইকুম!", "কাজ চলছে…", "সময়ের মূল্য দিন", "একটু পানি খান").random()
        talkUntil = SystemClock.uptimeMillis() + 2500
    }

    private fun target(c: Calendar): Set<Int> {
        var h = c.get(Calendar.HOUR_OF_DAY)
        if (!store.h24) h = (h % 12).let { if (it == 0) 12 else it }
        val m = c.get(Calendar.MINUTE)
        val d = intArrayOf(if (h < 10) -1 else h / 10, h % 10, m / 10, m % 10)
        val out = HashSet<Int>()
        for (i in 0..3) if (d[i] >= 0) for (s in 0..6) if (MASK[d[i]] shr s and 1 == 1) out.add(i * 7 + s)
        return out
    }

    private fun seg(k: Int): RectF {
        val x = XS[k / 7]
        val r = SEG[k % 7]
        return RectF(x + r[0], 56f + r[1], x + r[0] + r[2], 56f + r[1] + r[3])
    }

    private fun walk(m: Man, tx: Float, ty: Float, dt: Float): Boolean {
        val dx = tx - m.x
        val dy = ty - m.y
        val d = hypot(dx, dy)
        val step = 60f * dt
        if (d <= step) { m.x = tx; m.y = ty; return true }
        m.x += dx / d * step
        m.y += dy / d * step
        return false
    }

    private fun work(m: Man, dt: Float, restX: Float, restY: Float) {
        if (m.job == null) m.job = jobs.removeFirstOrNull()
        val j = m.job ?: run { walk(m, restX, restY, dt); return }
        val r = seg(j.seg)
        val atSeg = if (j.add) m.carry else !m.carry
        if (!walk(m, if (atSeg) r.centerX() else CRATE, if (atSeg) r.centerY() + 6 else GROUND, dt)) return
        if (j.add) {
            if (atSeg) { shown.add(j.seg); m.carry = false; m.job = null } else m.carry = true
        } else {
            if (atSeg) { shown.remove(j.seg); m.carry = true } else { m.carry = false; m.job = null }
        }
    }

    private fun box(x: Float, y: Float, w: Float, h: Float, color: Int) {
        p.color = color
        g.drawRect(x, y, x + w, y + h, p)
    }

    /** 2.5D: the side faces, pushed [d] pixels up and to the right. */
    private fun side(x: Float, y: Float, w: Float, h: Float, color: Int, d: Int) {
        val dark = mix(Color.BLACK, color, 0.55f)
        for (i in d downTo 1) box(x + i, y - i, w, h, dark)
    }

    /** 2.5D: front face with a lit top edge. */
    private fun face(x: Float, y: Float, w: Float, h: Float, color: Int) {
        box(x, y, w, h, color)
        box(x, y, w, 1f, mix(color, Color.WHITE, 0.45f))
    }

    private fun solid(x: Float, y: Float, w: Float, h: Float, color: Int, d: Int = 2) {
        side(x, y, w, h, color, d)
        face(x, y, w, h, color)
    }

    private fun mix(a: Int, b: Int, t: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
    )

    /** Real sun height in degrees for the chosen city. */
    private fun sun(c: Calendar): Double {
        val city = CITIES[store.city.coerceIn(CITIES.indices)]
        val off = (c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)) / 3600000.0
        val utc = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0 - off
        val dec = Math.toRadians(-23.44 * cos(2 * PI * (c.get(Calendar.DAY_OF_YEAR) + 10) / 365))
        val lat = Math.toRadians(city.second)
        val ha = Math.toRadians((utc + city.third / 15 - 12) * 15)
        return Math.toDegrees(asin(sin(lat) * sin(dec) + cos(lat) * cos(dec) * cos(ha)))
    }

    private fun drawMan(m: Man, t: Long, asleep: Boolean) {
        if (asleep) {
            box(m.x - 5, m.y - 3, 8f, 3f, Color.WHITE)
            box(m.x + 3, m.y - 4, 4f, 4f, m.hat)
            g.drawText("z", m.x + 6, m.y - 6 - (t / 500 % 3), text.apply { color = Color.WHITE })
            return
        }
        val leg = if (t / 160 % 2 == 0L) 1f else 0f
        box(m.x - 4, GROUND + 1, 9f, 2f, SHADOW) // shadow stays on the floor
        solid(m.x - 2, m.y - 13, 4f, 2f, m.hat)
        solid(m.x - 2, m.y - 11, 4f, 3f, Color.rgb(255, 214, 170), 1)
        solid(m.x - 2, m.y - 8, 4f, 5f, Color.WHITE)
        box(m.x - 2 - leg, m.y - 3, 1f, 3f, Color.WHITE)
        box(m.x + 1 + leg, m.y - 3, 1f, 3f, Color.WHITE)
        if (cold) box(m.x - 3, m.y - 9, 6f, 3f, Color.rgb(170, 60, 190)) // muffler
        if (hot && t / 400 % 2 == 0L) box(m.x + 4, m.y - 11, 2f, 3f, Color.rgb(120, 200, 255)) // sweat
        if (wet && !m.carry) { // umbrella
            val c = Color.rgb(240, 80, 80)
            box(m.x + 2, m.y - 17, 1f, 10f, Color.WHITE)
            box(m.x - 5, m.y - 18, 14f, 2f, c); box(m.x - 2, m.y - 20, 8f, 2f, c)
        }
        if (m.carry) solid(m.x - 6, m.y - 16, 12f, 3f, YELLOW)
    }

    override fun onDraw(canvas: Canvas) {
        val c = Calendar.getInstance()
        val now = SystemClock.uptimeMillis()
        val gap = now - last
        val dt = gap.coerceIn(0, 100) / 1000f
        last = now

        val m = c.get(Calendar.MINUTE)
        if (minute < 0 || gap > 90_000) {
            shown.clear(); shown.addAll(target(c)); jobs.clear()
            man.job = null; man.carry = false; helper.job = null; helper.carry = false
            minute = m
        } else if (m != minute && jobs.isEmpty() && man.job == null && helper.job == null) {
            val t = target(c)
            (shown - t).forEach { jobs.add(Job(it, false)) }
            (t - shown).forEach { jobs.add(Job(it, true)) }
            minute = m
        }

        // sky follows the real sun
        val el = sun(c).toFloat()
        val day = ((el + 6) / 18).coerceIn(0f, 1f)
        val dusk = (1 - abs(el) / 10).coerceIn(0f, 1f)
        val top = mix(Color.rgb(8, 12, 40), Color.rgb(50, 130, 220), day)
        val low = mix(mix(Color.rgb(20, 30, 80), Color.rgb(150, 205, 245), day), Color.rgb(240, 130, 90), dusk)
        Weather.refresh(store)
        val fresh = store.wxCity == store.city && System.currentTimeMillis() - store.wxTime < 10_800_000
        val sky = Sky.values().getOrNull(store.sky) ?: if (fresh) Weather.kind(store.wxCode) else Sky.SUN
        wet = sky == Sky.RAIN || sky == Sky.MONSOON || sky == Sky.STORM
        cold = sky == Sky.SNOW || (fresh && store.wxTemp <= 18f)
        hot = !wet && fresh && store.wxTemp >= 32f
        val grey = when (sky) { Sky.SUN -> 0f; Sky.CLOUD, Sky.SNOW -> 0.45f; Sky.FOG -> 0.6f; Sky.RAIN -> 0.65f; else -> 0.8f }
        val cloudColor = mix(Color.rgb(45, 50, 70), Color.rgb(if (wet) 120 else 215, if (wet) 130 else 220, if (wet) 150 else 230), day)
        for (i in 0 until 16) box(0f, i * 8f, 160f, 8f, mix(mix(top, low, i / 15f), mix(Color.rgb(25, 28, 40), Color.rgb(110, 120, 140), day), grey))
        if (day < 0.3f && grey == 0f) for (i in 0..24) box((i * 37 % 160).toFloat(), (i * 23 % 50 + 4).toFloat(), 1f, 1f, Color.WHITE)
        if (!wet) box(20f, 36f - el.coerceIn(0f, 90f) / 4, 6f, 6f, if (el > 0) Color.rgb(255, 230, 90) else Color.rgb(220, 225, 240))
        if (sky != Sky.SUN) for (i in 0 until if (sky == Sky.CLOUD) 3 else 5) {
            val x = (i * 47 + now / (if (sky == Sky.STORM) 30 else 120)) % 200 - 30f
            val y = 16f + i % 2 * 9
            box(x, y, 26f, 6f, cloudColor); box(x + 5, y - 4, 13f, 4f, cloudColor)
        }
        // floor in perspective: it darkens towards the front and its lines meet at the horizon
        val floor = mix(Color.rgb(30, 34, 70), Color.rgb(90, 120, 160), day)
        for (i in 0 until 5) box(0f, GROUND + i * 4, 160f, 4f, mix(floor, Color.BLACK, i / 10f))
        p.color = mix(floor, Color.WHITE, 0.2f)
        for (i in -4..4) g.drawLine(80f + i * 18, GROUND, 80f + i * 36, 128f, p)

        // tower grows brick by brick
        val progress = ((System.currentTimeMillis() - store.start) / (store.days * 86_400_000f)).coerceIn(0f, 1f)
        solid(134f, GROUND - 6, 24f, 6f, Color.rgb(150, 100, 55), 3)
        for (i in 0 until (progress * 48).toInt()) {
            solid(136f + i % 4 * 5, GROUND - 9 - i / 4 * 3, 4f, 2f, Color.rgb(190, 110, 90), 1)
        }
        if (progress >= 1f) {
            for (i in 0..6) if (i < 6) solid(134f + i * 2, 66f - i * 2, 24f - i * 4, 2f, Color.rgb(200, 60, 80), 3)
            box(146f, 45f, 1f, 9f, Color.WHITE); box(147f, 45f, 6f, 4f, Color.RED)
            box(143f, 72f, 6f, 6f, Color.WHITE); box(146f, 73f, 1f, 3f, Color.BLACK)
            box(143f, 92f, 6f, 10f, Color.rgb(60, 35, 25))
        }

        // all sides first, then all fronts, so one bar's side never covers another bar's front
        shown.forEach { val r = seg(it); side(r.left, r.top, r.width(), r.height(), YELLOW, 3) }
        shown.forEach { val r = seg(it); face(r.left, r.top, r.width(), r.height(), YELLOW) }
        solid(78f, 68f, 3f, 3f, YELLOW); solid(78f, 82f, 3f, 3f, YELLOW)

        // sand seconds
        val s = c.get(Calendar.SECOND)
        val fall = (now % 1000) / 1000f
        box(124f, 28f + fall * 16, 1f, 2f, YELLOW)
        for (i in 0..s / 6) box(124f - i / 2f, 50f - i, i + 1f, 1f, YELLOW)

        // worker: sleeps 23:00 to 07:00, wakes for every minute change
        val hour = c.get(Calendar.HOUR_OF_DAY)
        val night = hour >= 23 || hour < 7
        val bed = if (progress >= 1f) 146f else 120f
        val free = jobs.isEmpty() && man.job == null && helper.job == null
        life.tick(now, c, store.alarm, wet, free && !night, shown)?.let { shown.remove(it); jobs.add(Job(it, true)) }
        life.scene(now, hour, ((System.currentTimeMillis() - store.start) / 86_400_000L).toInt(), wet, GROUND)
        work(man, dt, if (night) bed else life.spot ?: 128f, GROUND)
        val big = jobs.size >= 4 || helper.job != null
        if (big) work(helper, dt, 170f, GROUND) else walk(helper, 170f, GROUND, dt)
        val idle = !night && man.job == null && jobs.isEmpty()
        if (!idle || !life.pose(man.x, GROUND, now)) drawMan(man, now, night && man.job == null && man.x == bed)
        if (helper.x < 162) drawMan(helper, now, false)

        if (wet || sky == Sky.SNOW) {
            val drops = if (sky == Sky.RAIN) 35 else if (sky == Sky.SNOW) 30 else 80
            val speed = if (sky == Sky.SNOW) 60 else 7
            for (i in 0 until drops) {
                val y = ((now / speed + i * 53) % 128).toFloat()
                val x = ((i * 67 + if (sky == Sky.STORM) y.toInt() / 2 else 0) % 160).toFloat()
                if (sky == Sky.SNOW) box(x, y, 2f, 2f, Color.WHITE) else box(x, y, 1f, 4f, Color.rgb(180, 210, 255))
            }
        }
        if (sky == Sky.STORM && now % 4000 < 120) box(0f, 0f, 160f, 128f, Color.argb(150, 255, 255, 255))
        if (sky == Sky.FOG) for (i in 0..3) box(0f, 40f + i * 20, 160f, 10f, Color.argb(70, 225, 230, 240))

        text.color = Color.WHITE
        if (fresh) g.drawText("${store.wxTemp.toInt()}°C", 132f, 10f, text)
        g.drawText("%tb %<td %<ta".format(c), 3f, 10f, text)
        store.alarm.let { if (it >= 0) g.drawText("ALARM %d:%02d".format(it / 60, it % 60), 3f, 20f, text) }
        if (!store.h24) g.drawText(if (hour < 12) "AM" else "PM", 112f, 120f, text)
        g.drawText("%02d".format(s), 132f, 50f, text)

        val fit = min(width / 160f, height / 128f)
        dst.set((width - 160 * fit) / 2, (height - 128 * fit) / 2, (width + 160 * fit) / 2, (height + 128 * fit) / 2)
        canvas.drawBitmap(bmp, null, dst, null) // null paint: no smoothing

        bubble.textSize = 8 * fit
        bubble.color = Color.WHITE
        val note = store.note
        if (note.isNotEmpty()) {
            canvas.save(); canvas.clipRect(dst)
            val span = dst.width() + bubble.measureText(note)
            canvas.drawText(note, dst.right - (now / 1000f * 25 * fit) % span, dst.bottom - 3 * fit, bubble)
            canvas.restore()
        }
        if (now < talkUntil) canvas.drawText(talk, dst.left + 4 * fit, dst.top + 24 * fit, bubble)
    }

    private companion object {
        const val GROUND = 108f
        const val CRATE = 140f
        val YELLOW = Color.rgb(255, 211, 61)
        val SHADOW = Color.argb(90, 0, 0, 0)
        val XS = floatArrayOf(26f, 52f, 84f, 106f)
        // bits: top, upper right, lower right, bottom, lower left, upper left, middle
        val MASK = intArrayOf(63, 6, 91, 79, 102, 109, 125, 7, 127, 111)
        val SEG = arrayOf(
            floatArrayOf(2f, 0f, 14f, 4f), floatArrayOf(14f, 2f, 4f, 18f), floatArrayOf(14f, 22f, 4f, 18f),
            floatArrayOf(2f, 38f, 14f, 4f), floatArrayOf(0f, 22f, 4f, 18f), floatArrayOf(0f, 2f, 4f, 18f),
            floatArrayOf(2f, 19f, 14f, 4f)
        )
    }
}
